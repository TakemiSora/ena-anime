package dev.anigui

import android.view.SurfaceView
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToLong
import androidx.media3.datasource.cache.*
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.ui.SubtitleView
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.*
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
internal fun PlayerScreen(
    selection: Selection, mode: AudioMode, episodes: Episodes, muted: Boolean, episode: EpisodeState,
    initialStyle: CaptionStyle, saveStyle: (CaptionStyle) -> Unit,
    resume: Long, save: (Long, Long, Boolean) -> Unit, previous: String?, next: String?, close: () -> Unit, offline: OfflineEpisode? = null, chooseEpisode: (String) -> Unit = episodes::choose
) {
    var style by remember { mutableStateOf(initialStyle) }
    val choices = remember(selection.show.key) { PlaybackChoices() }
    val context = LocalContext.current
    var options by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = { if (options != null) options = null else close() }, properties = DialogProperties(
        dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false
    )) {
        val window = (LocalView.current.parent as DialogWindowProvider).window
        DisposableEffect(window) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            val bars = WindowInsetsCompat.Type.systemBars()
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(bars)
            onDispose { controller.show(bars) }
        }
        var volume by rememberSaveable { mutableFloatStateOf(if (muted) 0f else 1f) }
        var sources by remember(selection, mode, offline?.dir) { mutableStateOf(emptyList<Source>()) }
        var attempt by remember(selection, mode, offline?.dir) { mutableIntStateOf(0) }
        var retry by remember { mutableIntStateOf(0) }
        var error by remember(selection, mode, offline?.dir) { mutableStateOf<String?>(null) }
        var position by rememberSaveable(selection) { mutableLongStateOf(resume) }
        var play by rememberSaveable(selection) { mutableStateOf(true) }
        LaunchedEffect(selection, retry, mode, episode.loading, offline?.dir) {
            if (offline != null) {
                sources = listOfNotNull(offline.source)
                return@LaunchedEffect
            }
            if (episode.loading) return@LaunchedEffect
            val availableMode = episode.selectedMode ?: episode.modes.firstOrNull()
            if (availableMode == null) {
                error = episode.error ?: "No ${mode.label} stream is available for this episode."
                return@LaunchedEffect
            }
            try {
                if (availableMode != mode) android.widget.Toast.makeText(context,
                    "${mode.label} unavailable. Using ${availableMode.label} for this episode.",
                    android.widget.Toast.LENGTH_SHORT).show()
                sources = episodes.resolve(selection, availableMode)
                if (sources.isEmpty()) error = "No ${availableMode.label} stream is available for this episode."
            } catch (_: IOException) {
                error = "Couldn’t load the stream. Check your connection."
            }
        }
        Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Box(Modifier.fillMaxSize()) {
                if (sources.isEmpty() || error != null) IconButton(close, Modifier.safeDrawingPadding()) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to episodes")
                }
                val source = sources.getOrNull(attempt)
                when {
                    error != null -> Column(Modifier.fillMaxSize().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(error.orEmpty())
                        if (episode.modes.isNotEmpty() || episode.error != null) Button({
                            error = null
                            sources = emptyList()
                            attempt = 0
                            if (episode.modes.isEmpty()) episodes.retry() else retry++
                        }) { Text("Retry playback") }
                        if (episode.selectedMode == null) TextButton(close) { Text("Choose another episode or language") }
                    }
                    source == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White)
                    }
                    else -> key(source) {
                        Stream(source, offline, choices, style, { style = it }, { saveStyle(style) }, selection, close, muted, position, play, save, previous, next, chooseEpisode, options, { options = it },
                            volume, { volume = it }, episode.modes, episodes::language,
                            { offset, playing ->
                            position = offset
                            play = playing
                        }) {
                            if (attempt + 1 < sources.size) attempt++
                            else error = "Couldn’t play episode ${selection.number} in ${source.mode.label}."
                        }
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Stream(
    source: Source, offline: OfflineEpisode?, choices: PlaybackChoices, style: CaptionStyle, preview: (CaptionStyle) -> Unit,
    saveStyle: () -> Unit, selection: Selection, close: () -> Unit, muted: Boolean, start: Long, autoplay: Boolean,
    save: (Long, Long, Boolean) -> Unit, previous: String?, next: String?, choose: (String) -> Unit,
    options: String?, showOptions: (String?) -> Unit, volume: Float, setVolume: (Float) -> Unit,
    modes: Set<AudioMode>, changeMode: (AudioMode) -> Unit,
    progress: (Long, Boolean) -> Unit, failed: () -> Unit
) {
    val context = LocalContext.current
    val view = remember { SurfaceView(context) }
    val subtitles = remember { SubtitleView(context) }
    var tracks by remember { mutableStateOf(Tracks.EMPTY) }
    var controls by remember { mutableStateOf(true) }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var ratio by remember { mutableFloatStateOf(16f / 9f) }
    var firstFrame by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var ended by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(autoplay) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var duration by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(start) }
    var drag by remember { mutableStateOf<Float?>(null) }
    var cues by remember { mutableStateOf(emptyList<Cue>()) }
    val captionsVisible = cues.any { !it.text.isNullOrBlank() }
    val displayCues = remember(cues, style.bottom, options == "Subtitles") {
        when {
            cues.isEmpty() && options == "Subtitles" -> listOf(Cue.Builder().setText("Subtitle preview").build())
            style.bottom == 8 -> cues
            else -> cues.map { cue ->
                if (cue.text == null || cue.line == Cue.DIMEN_UNSET) cue
                else cue.buildUpon().setLine(1f - style.bottom / 100f, Cue.LINE_TYPE_FRACTION)
                    .setLineAnchor(Cue.ANCHOR_TYPE_END).build()
            }
        }
    }

    LifecycleStartEffect(source) {
        firstFrame = false
        buffering = true
        val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(source.headers)
        @Suppress("DEPRECATION")
        val local = offline?.let { SimpleCache(it.media, NoOpCacheEvictor()) }
        val data: androidx.media3.datasource.DataSource.Factory = if (local == null) http
            else CacheDataSource.Factory().setCache(local).setCacheWriteDataSinkFactory(null)
        val engine = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(data))
            .setAudioAttributes(AudioAttributes.DEFAULT, !muted)
            .setHandleAudioBecomingNoisy(true)
            .build()
        engine.volume = volume
        engine.trackSelectionParameters = engine.trackSelectionParameters.buildUpon()
            .setPreferredTextLanguage("en")
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, when (offline?.pick?.subtitle) {
                "Off" -> true
                null, "" -> source.mode == AudioMode.DUB
                else -> false
            })
            .build()
        var restored = false
        var rendered = false
        fun checkpoint() {
            if (rendered) save(engine.currentPosition.coerceAtLeast(0L), engine.duration, engine.playbackState == Player.STATE_ENDED)
        }
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                videoHeight = size.height
                if (size.height > 0 && size.width > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height
            }
            override fun onTracksChanged(current: Tracks) {
                tracks = current
                if (!restored && current.groups.isNotEmpty()) {
                    restored = true
                    val label = offline?.pick?.subtitle
                    if (!label.isNullOrEmpty() && label != "Off" && !choices.captionsOff &&
                        C.TRACK_TYPE_TEXT !in choices.selected) {
                        val group = current.groups.firstOrNull { it.type == C.TRACK_TYPE_TEXT }
                        if (group != null) engine.trackSelectionParameters = engine.trackSelectionParameters.buildUpon()
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0)).build()
                    }
                    val missing = choices.restore(engine, current)
                    if (missing.isNotEmpty()) android.widget.Toast.makeText(context,
                        "Unavailable this episode: ${missing.joinToString()}. Using defaults.",
                        android.widget.Toast.LENGTH_LONG).show()
                }
                engine.preferFullEnglish(current)
            }
            override fun onCues(group: CueGroup) {
                cues = group.cues
            }
            override fun onRenderedFirstFrame() { rendered = true; firstFrame = true }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) checkpoint()
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) checkpoint()
            }
            override fun onEvents(player: Player, events: Player.Events) {
                buffering = player.playbackState == Player.STATE_BUFFERING
                ended = player.playbackState == Player.STATE_ENDED
                playing = player.playWhenReady
                duration = player.duration.coerceAtLeast(0L)
                view.keepScreenOn = player.isPlaying || (playing && buffering)
            }
            override fun onPlayerError(error: PlaybackException) { failed() }
        }
        engine.addListener(listener)
        engine.setVideoSurfaceView(view)
        engine.setMediaItem(source.mediaItem().buildUpon().setStreamKeys(offline?.keys.orEmpty()).build(), position)
        engine.playWhenReady = playing
        engine.prepare()
        player = engine
        onStopOrDispose {
            checkpoint()
            position = engine.currentPosition.coerceAtLeast(0L)
            player = null
            cues = emptyList()
            engine.removeListener(listener)
            view.keepScreenOn = false
            engine.clearVideoSurfaceView(view)
            engine.release()
            local?.release()
        }
    }
    LaunchedEffect(player) {
        val engine = player ?: return@LaunchedEffect
        var lastSave = position
        while (player === engine) {
            position = engine.currentPosition.coerceAtLeast(0L)
            progress(position, engine.playWhenReady)
            if (firstFrame && engine.isPlaying && kotlin.math.abs(position - lastSave) >= 5000) {
                save(position, engine.duration, false)
                lastSave = position
            }
            delay(300)
        }
    }
    var swipeStart by remember { mutableStateOf<Long?>(null) }
    var action by remember { mutableIntStateOf(0) }
    LaunchedEffect(controls, playing, options, drag, ended, firstFrame, action) {
        if (firstFrame && controls && playing && options == null && drag == null && !ended) {
            delay(5000)
            controls = false
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < 520.dp
        val seekInset = if (!compact && maxHeight < 430.dp) 48.dp else 0.dp
        val horizontalTools = compact && maxHeight < 640.dp
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(ratio)) {
                AndroidView({ view }, Modifier.matchParentSize().testTag(if (firstFrame) "video-frame" else "video"))
                AndroidView({ subtitles }, Modifier.matchParentSize()
                    .testTag(if (captionsVisible) "captions-visible" else "captions-hidden")
                    .semantics { contentDescription = if (captionsVisible) "Caption visible" else "Captions" }) { overlay ->
                    overlay.setApplyEmbeddedFontSizes(style.size == 100)
                    overlay.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * style.size / 100f)
                    overlay.setBottomPaddingFraction(style.bottom / 100f)
                    overlay.setCues(displayCues)
                }
            }
            // Keep the video gesture below the buttons, timeline and open tools.
            Box(Modifier.matchParentSize()
                .pointerInput(player, options, duration) {
                    val engine = player ?: return@pointerInput
                    if (options != null || duration <= 0) return@pointerInput
                    var travel = 0f
                    try {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                travel = 0f
                                swipeStart = engine.currentPosition.coerceIn(0L, duration)
                            },
                            onDragEnd = {
                                drag?.let { engine.seekTo(it.toLong().coerceIn(0L, duration)) }
                                swipeStart = null
                                drag = null
                                action++
                            },
                            onDragCancel = { swipeStart = null; drag = null }
                        ) { change, dx ->
                            change.consume()
                            travel += dx
                            drag = swipeTarget(swipeStart ?: 0L, travel / size.width, duration).toFloat()
                        }
                    } finally {
                        if (swipeStart != null) { swipeStart = null; drag = null }
                    }
                }
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Toggle controls") {
                    if (options != null) showOptions(null) else controls = !controls
                })
            var waiting by remember { mutableStateOf(false) }
            LaunchedEffect(buffering) {
                if (buffering) delay(300)
                waiting = buffering
            }
            if (waiting && buffering) CircularProgressIndicator(color = Color.White)
        }
        androidx.compose.animation.AnimatedVisibility(controls && options != "Subtitles", Modifier.fillMaxSize(),
            enter = fadeIn(tween(150)), exit = if (options == "Subtitles")
                fadeOut(tween(160)) + slideOutHorizontally(tween(160)) { -it / 12 }
            else fadeOut(tween(120))) {
                Box(Modifier.fillMaxSize().testTag("player-controls")
                    .background(Brush.verticalGradient(listOf(Color(0x99000000), Color(0x33000000), Color(0xBC000000))))) {
                    Row(Modifier.align(Alignment.TopStart).fillMaxWidth().safeDrawingPadding()
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to episodes") }
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(selection.show.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Text("Episode ${selection.number} · ${source.mode.label}",
                                style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .78f))
                        }
                    }
                    val side = if (compact) 48.dp else 60.dp
                    val playPress = remember { MutableInteractionSource() }
                    val pressed by playPress.collectIsPressedAsState()
                    val stretch by animateFloatAsState(if (pressed) 1f else 0f,
                        tween(if (pressed) 110 else 210), label = "Transport stretch")
                    fun seek(seconds: Int) {
                        action++
                        player?.let { it.seekTo((it.currentPosition + seconds * 1000L).coerceIn(0L, duration)) }
                    }
                    Row(Modifier.align(Alignment.Center).widthIn(max = if (compact) 262.dp else 320.dp)
                        .fillMaxWidth().padding(horizontal = 16.dp - 12.dp * stretch),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        JumpButton(false, duration > 0) { seek(-10) }
                        val label = when { ended -> "Replay"; playing -> "Pause"; else -> "Play" }
                        FilledIconButton(onClick = {
                            player?.let { if (ended) { it.seekTo(0); it.play() } else if (playing) it.pause() else it.play() }
                        }, interactionSource = playPress, shape = RoundedCornerShape(32.dp - 12.dp * stretch),
                            modifier = Modifier.size(side + 12.dp + 24.dp * stretch, side + 12.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0x66000000),
                                contentColor = Color.White.copy(alpha = .86f))) {
                            if (!playing || ended) Icon(Icons.Default.PlayArrow, label, Modifier.size(42.dp))
                            else Icon(androidx.compose.ui.res.painterResource(R.drawable.pause), label, Modifier.size(38.dp))
                        }
                        JumpButton(true, duration > 0) { seek(10) }
                    }
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().safeDrawingPadding()
                        .padding(horizontal = 18.dp, vertical = 4.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = seekInset), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            EpisodeSkip(previous, true, Modifier.size(48.dp), choose)
                            EpisodeSkip(next, false, Modifier.size(48.dp), choose)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(clockTime(drag?.toLong() ?: position), Modifier.testTag("elapsed"),
                                style = MaterialTheme.typography.labelLarge, color = Color.White)
                            Slider(value = drag ?: position.toFloat(), onValueChange = { drag = it },
                                modifier = Modifier.weight(1f).padding(horizontal = 12.dp).semantics { contentDescription = "Seek" },
                                enabled = duration > 0, valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                                onValueChangeFinished = { drag?.let { player?.seekTo(it.toLong()) }; drag = null })
                            Text(if (duration > 0) clockTime(duration) else "--:--", style = MaterialTheme.typography.labelLarge, color = Color.White)
                        }
                    }
                    if (options != null) Box(Modifier.matchParentSize().clickable(
                        remember { MutableInteractionSource() }, indication = null) { showOptions(null) })
                    val tools: @Composable () -> Unit = {
                        for ((name, icon) in playerTools) {
                            val active = options == name
                            val radius by androidx.compose.animation.core.animateDpAsState(
                                if (active) 14.dp else 24.dp, MaterialTheme.motionScheme.fastSpatialSpec())
                            val size by animateFloatAsState(if (active) 1.14f else 1f,
                                MaterialTheme.motionScheme.fastSpatialSpec())
                            Surface(onClick = { showOptions(if (active) null else name) },
                                modifier = Modifier.size(48.dp), shape = RoundedCornerShape(radius),
                                color = if (active) MaterialTheme.colorScheme.primaryContainer else Color(0x99000000),
                                contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else Color.White) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(androidx.compose.ui.res.painterResource(icon), name,
                                        Modifier.size(24.dp).graphicsLayer { scaleX = size; scaleY = size })
                                }
                            }
                        }
                    }
                    if (horizontalTools) {
                        Row(Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 62.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)) { tools() }
                    } else {
                        Column(Modifier.align(if (compact) Alignment.TopEnd else Alignment.CenterEnd)
                            .safeDrawingPadding().padding(end = 8.dp, top = if (compact) 62.dp else 0.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)) { tools() }
                    }
                }
        }
        swipeStart?.let { start ->
            val target = drag?.toLong() ?: start
            val delta = target - start
            Surface(Modifier.align(Alignment.Center).testTag("swipe-preview"),
                shape = RoundedCornerShape(20.dp), color = Color(0xE6101016), contentColor = Color.White) {
                Column(Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(clockTime(target), style = MaterialTheme.typography.headlineMedium)
                    Text((if (delta < 0) "−" else "+") + clockTime(kotlin.math.abs(delta)),
                        style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        player?.let { engine ->
            for ((name, _) in playerTools) {
                val isVolume = name == "Volume"
                val panel = when {
                    name == "Subtitles" -> Modifier.align(Alignment.TopEnd).safeDrawingPadding()
                        .padding(10.dp).heightIn(max = (maxHeight * .68f).coerceAtLeast(120.dp))
                    horizontalTools -> Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 116.dp)
                    compact -> Modifier.align(Alignment.TopEnd).safeDrawingPadding()
                        .padding(top = if (isVolume) 211.dp else 62.dp, end = 64.dp)
                    else -> Modifier.align(Alignment.CenterEnd).safeDrawingPadding()
                        .padding(end = 64.dp, top = if (isVolume) 153.dp else 0.dp)
                }
                androidx.compose.animation.AnimatedVisibility(options == name, panel,
                    enter = fadeIn(tween(140)) + if (isVolume)
                        expandHorizontally(tween(180), expandFrom = Alignment.End)
                    else slideInHorizontally(tween(180)) { it / 3 },
                    exit = fadeOut(tween(120)) + if (isVolume)
                        shrinkHorizontally(tween(140), shrinkTowards = Alignment.End)
                    else slideOutHorizontally(tween(140)) { it / 3 }) {
                    TrackOptions(name, choices, style, preview, saveStyle, engine, tracks, videoHeight, source.mode, modes, { selected ->
                        progress(engine.currentPosition.coerceAtLeast(0L), engine.playWhenReady)
                        changeMode(selected)
                    }, { showOptions(null) }, setVolume)
                }
            }
        }
    }
}

private val playerTools = listOf("Quality" to R.drawable.quality, "Audio track" to R.drawable.waveform,
    "Subtitles" to R.drawable.captions, "Volume" to R.drawable.speaker)

@Composable
private fun JumpButton(forward: Boolean, enabled: Boolean, seek: () -> Unit) {
    FilledIconButton(seek, Modifier.size(54.dp), enabled = enabled,
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0x55000000), contentColor = Color.White)) {
        Icon(androidx.compose.ui.res.painterResource(R.drawable.seek_ten),
            if (forward) "Forward 10 seconds" else "Back 10 seconds",
            Modifier.size(36.dp).graphicsLayer { scaleX = if (forward) 1f else -1f })
        Icon(androidx.compose.ui.res.painterResource(R.drawable.ten), null, Modifier.size(36.dp))
    }
}

@Composable
private fun EpisodeSkip(number: String?, previous: Boolean, modifier: Modifier, choose: (String) -> Unit) {
    if (number == null) {
        Spacer(modifier)
        return
    }
    FilledIconButton({ choose(number) }, modifier, shape = RoundedCornerShape(16.dp), colors = IconButtonDefaults.filledIconButtonColors(
        containerColor = Color(0x66000000), contentColor = Color.White)) {
        Icon(androidx.compose.ui.res.painterResource(R.drawable.skip_next),
            if (previous) "Previous episode $number" else "Next episode $number",
            Modifier.size(30.dp).graphicsLayer { scaleX = if (previous) -1f else 1f })
    }
}

internal fun swipeTarget(start: Long, widthFraction: Float, duration: Long): Long {
    val range = duration.coerceAtMost(120_000L)
    return (start + (widthFraction * range).roundToLong()).coerceIn(0L, duration)
}

internal fun clockTime(ms: Long): String {
    val seconds = ms / 1000
    return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
