package dev.anigui

import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.text.CueGroup
import androidx.media3.ui.SubtitleView
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.onSizeChanged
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
    resume: Long, save: (Long) -> Unit, previous: String?, next: String?, close: () -> Unit
) {
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    Dialog(onDismissRequest = { if (fullscreen) fullscreen = false else close() }, properties = DialogProperties(
        dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false
    )) {
        val window = (LocalView.current.parent as DialogWindowProvider).window
        DisposableEffect(window, fullscreen) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            val bars = WindowInsetsCompat.Type.systemBars()
            if (fullscreen) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(bars)
            }
            onDispose { if (fullscreen) controller.show(bars) }
        }
        var volume by rememberSaveable { mutableFloatStateOf(if (muted) 0f else 1f) }
        var sources by remember(selection, mode) { mutableStateOf(emptyList<Source>()) }
        var attempt by remember(selection, mode) { mutableIntStateOf(0) }
        var retry by remember { mutableIntStateOf(0) }
        var error by remember(selection, mode) { mutableStateOf<String?>(null) }
        var position by rememberSaveable(selection) { mutableLongStateOf(resume) }
        var play by rememberSaveable(selection) { mutableStateOf(true) }
        LaunchedEffect(selection, retry, mode, episode.loading) {
            if (episode.loading) return@LaunchedEffect
            if (episode.selectedMode == null) {
                error = episode.error ?: "No ${mode.label} stream is available for this episode."
                return@LaunchedEffect
            }
            try {
                sources = episodes.resolve(selection, mode)
                if (sources.isEmpty()) error = "No ${mode.label} stream is available for this episode."
            } catch (_: IOException) {
                error = "Couldn’t load the stream. Check your connection."
            }
        }
        Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Column(if (fullscreen) Modifier else Modifier.safeDrawingPadding()) {
                if (!fullscreen) Row(Modifier.fillMaxWidth().padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to episodes") }
                    Text(selection.show.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Ep. ${selection.number}  ·  ${mode.label}", style = MaterialTheme.typography.labelLarge)
                }
                val source = sources.getOrNull(attempt)
                when {
                    error != null -> Column(Modifier.fillMaxSize().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(error.orEmpty())
                        if (episode.selectedMode != null || episode.error != null) Button({
                            error = null
                            sources = emptyList()
                            attempt = 0
                            if (episode.selectedMode == null) episodes.retry() else retry++
                        }) { Text("Retry playback") }
                        if (episode.selectedMode == null) TextButton(close) { Text("Choose another episode or language") }
                    }
                    source == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White)
                    }
                    else -> key(source) {
                        Stream(source, selection, close, muted, position, play, save, previous, next, episodes::choose, fullscreen, { fullscreen = !fullscreen },
                            volume, { volume = it }, episodes.state.value?.modes.orEmpty(), episodes::language,
                            { offset, playing ->
                            position = offset
                            play = playing
                        }) {
                            if (attempt + 1 < sources.size) attempt++
                            else error = "Couldn’t play episode ${selection.number} in ${mode.label}."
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
    source: Source, selection: Selection, close: () -> Unit, muted: Boolean, start: Long, autoplay: Boolean,
    save: (Long) -> Unit, previous: String?, next: String?, choose: (String) -> Unit,
    fullscreen: Boolean, toggleFullscreen: () -> Unit, volume: Float, setVolume: (Float) -> Unit,
    modes: Set<AudioMode>, changeMode: (AudioMode) -> Unit,
    progress: (Long, Boolean) -> Unit, failed: () -> Unit
) {
    val context = LocalContext.current
    val view = remember { SurfaceView(context) }
    val subtitles = remember { SubtitleView(context) }
    var tracks by remember { mutableStateOf(Tracks.EMPTY) }
    var options by remember { mutableStateOf(false) }
    var controls by remember(fullscreen) { mutableStateOf(!fullscreen) }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var ratio by remember { mutableFloatStateOf(16f / 9f) }
    var firstFrame by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var ended by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(autoplay) }
    var duration by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(start) }
    var drag by remember { mutableStateOf<Float?>(null) }
    var captionsVisible by remember { mutableStateOf(false) }

    LifecycleStartEffect(source) {
        firstFrame = false
        buffering = true
        val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(source.headers)
        val engine = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setAudioAttributes(AudioAttributes.DEFAULT, !muted)
            .setHandleAudioBecomingNoisy(true)
            .build()
        engine.volume = volume
        engine.trackSelectionParameters = engine.trackSelectionParameters.buildUpon()
            .setPreferredTextLanguage("en")
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, source.mode == AudioMode.DUB)
            .build()
        var rendered = false
        fun checkpoint() {
            if (rendered) save(if (engine.playbackState == Player.STATE_ENDED) 0L else engine.currentPosition.coerceAtLeast(0L))
        }
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.height > 0 && size.width > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height
            }
            override fun onTracksChanged(current: Tracks) { tracks = current }
            override fun onCues(group: CueGroup) {
                captionsVisible = group.cues.any { !it.text.isNullOrBlank() }
                subtitles.setCues(group.cues)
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
        engine.setMediaItem(source.mediaItem(), position)
        engine.playWhenReady = playing
        engine.prepare()
        player = engine
        onStopOrDispose {
            checkpoint()
            position = engine.currentPosition.coerceAtLeast(0L)
            player = null
            subtitles.setCues(emptyList())
            engine.removeListener(listener)
            view.keepScreenOn = false
            engine.clearVideoSurfaceView(view)
            engine.release()
        }
    }
    LaunchedEffect(player) {
        val engine = player ?: return@LaunchedEffect
        var lastSave = position
        while (player === engine) {
            position = engine.currentPosition.coerceAtLeast(0L)
            progress(position, engine.playWhenReady)
            if (firstFrame && engine.isPlaying && kotlin.math.abs(position - lastSave) >= 5000) {
                save(position)
                lastSave = position
            }
            delay(300)
        }
    }
    if (options) player?.let { engine ->
        TrackOptions(engine, tracks, source.mode, modes, { selected ->
            progress(engine.currentPosition.coerceAtLeast(0L), engine.playWhenReady)
            changeMode(selected)
        }, { options = false }, setVolume)
    }
    LaunchedEffect(fullscreen, controls, playing, options, drag, ended) {
        if (fullscreen && controls && playing && !options && drag == null && !ended) {
            delay(4000)
            controls = false
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val overlay = fullscreen || maxHeight < 320.dp
        val panel = remember { mutableStateOf(0.dp) }
        val density = androidx.compose.ui.platform.LocalDensity.current
        Box(Modifier.fillMaxSize().padding(bottom = if (overlay) 0.dp else panel.value)
            .clickable(enabled = fullscreen, onClickLabel = "Toggle controls") { controls = !controls },
            contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(ratio)) {
                AndroidView({ view }, Modifier.matchParentSize().testTag(if (firstFrame) "video-frame" else "video"))
                AndroidView({ subtitles }, Modifier.matchParentSize()
                    .testTag(if (captionsVisible) "captions-visible" else "captions-hidden")
                    .semantics { contentDescription = if (captionsVisible) "Caption visible" else "Captions" })
            }
            if (buffering) CircularProgressIndicator(color = Color.White)
        }
        if (fullscreen) {
            AnimatedVisibility(controls || ended || !playing, Modifier.fillMaxSize(),
                enter = fadeIn() + slideInVertically { -it / 24 },
                exit = fadeOut() + slideOutVertically { -it / 24 }) {
                Box(Modifier.fillMaxSize().testTag("player-controls")) {
                    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(190.dp)
                        .background(Brush.verticalGradient(listOf(Color(0xD9000000), Color.Transparent))))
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
                        IconButton({ options = true }) { Icon(Icons.Default.Settings, "Playback settings", tint = Color.White) }
                    }
                    Row(Modifier.align(Alignment.Center).padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (previous != null) FilledIconButton(onClick = { choose(previous) },
                            modifier = Modifier.size(64.dp), colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color(0x8A211A29), contentColor = Color.White)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Previous episode $previous", Modifier.size(36.dp))
                        }
                        val playPress = remember { MutableInteractionSource() }
                        val pressed by playPress.collectIsPressedAsState()
                        val scale by animateFloatAsState(if (pressed) .91f else 1f,
                            MaterialTheme.motionScheme.fastSpatialSpec(), label = "Player button press")
                        Button(onClick = {
                            player?.let { if (ended) { it.seekTo(0); it.play() } else if (playing) it.pause() else it.play() }
                        }, interactionSource = playPress,
                            modifier = Modifier.height(84.dp).widthIn(min = 180.dp, max = 260.dp)
                                .graphicsLayer { scaleX = scale; scaleY = scale },
                            shape = MaterialTheme.shapes.extraLarge,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
                            if (!playing || ended) Icon(Icons.Default.PlayArrow, null, Modifier.size(38.dp))
                            else Icon(androidx.compose.ui.res.painterResource(R.drawable.pause), null, Modifier.size(38.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(when { ended -> "Replay"; playing -> "Pause"; else -> "Play" },
                                style = MaterialTheme.typography.headlineSmall)
                        }
                        if (next != null) FilledIconButton(onClick = { choose(next) },
                            modifier = Modifier.size(64.dp), colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color(0x8A211A29), contentColor = Color.White)) {
                            Icon(androidx.compose.ui.res.painterResource(R.drawable.skip_next), "Next episode $next", Modifier.size(32.dp))
                        }
                    }
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(250.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))))
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().safeDrawingPadding()
                        .padding(horizontal = 26.dp, vertical = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(clockTime(drag?.toLong() ?: position), Modifier.testTag("elapsed"),
                                style = MaterialTheme.typography.labelLarge, color = Color.White)
                            Slider(value = drag ?: position.toFloat(), onValueChange = { drag = it },
                                modifier = Modifier.weight(1f).padding(horizontal = 12.dp).semantics { contentDescription = "Seek" },
                                enabled = duration > 0, valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                                onValueChangeFinished = { drag?.let { player?.seekTo(it.toLong()) }; drag = null })
                            Text(if (duration > 0) clockTime(duration) else "--:--", style = MaterialTheme.typography.labelLarge, color = Color.White)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ player?.seekTo((position - 10000).coerceAtLeast(0)) }) {
                            TextButton({ player?.seekTo((position - 10000).coerceAtLeast(0)) }) {
                                Text("−10s", color = Color.White)
                            }
                            }
                            IconButton(toggleFullscreen) { Icon(androidx.compose.ui.res.painterResource(R.drawable.exit_fullscreen),
                                "Exit fullscreen", tint = Color.White) }
                            IconButton({ player?.seekTo((position + 10000).coerceAtMost(duration)) }) {
                            TextButton({ player?.seekTo((position + 10000).coerceAtMost(duration)) }) {
                                Text("+10s", color = Color.White)
                            }
                            }
                        }
                    }
                }
            }
        } else if (!fullscreen || controls || ended || !playing) Surface(
            modifier = Modifier.align(Alignment.BottomCenter)
                .onSizeChanged { size -> panel.value = with(density) { size.height.toDp() } },
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(clockTime(drag?.toLong() ?: position), style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.testTag("elapsed"))
                    Slider(value = drag ?: position.toFloat(), onValueChange = { drag = it },
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp).semantics { contentDescription = "Seek" },
                        enabled = duration > 0, valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                        onValueChangeFinished = { drag?.let { player?.seekTo(it.toLong()) }; drag = null })
                    Text(if (duration > 0) clockTime(duration) else "--:--", style = MaterialTheme.typography.labelMedium)
                    IconButton(toggleFullscreen) { Icon(androidx.compose.ui.res.painterResource(R.drawable.fullscreen), "Fullscreen") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ options = true }) { Icon(Icons.Default.Settings, "Playback settings") }
                    TextButton({ player?.seekTo((position - 10000).coerceAtLeast(0)) }, enabled = duration > 0) { Text("−10 s") }
                    Button({ player?.let { if (ended) { it.seekTo(0); it.play() } else if (playing) it.pause() else it.play() } },
                        modifier = Modifier.heightIn(min = 48.dp)) {
                        if (!playing || ended) Icon(Icons.Default.PlayArrow, null)
                        else Icon(androidx.compose.ui.res.painterResource(R.drawable.pause), null)
                        Text(when { ended -> "Replay"; playing -> "Pause"; else -> "Play" })
                    }
                    TextButton({ player?.seekTo((position + 10000).coerceAtMost(duration)) }, enabled = duration > 0) { Text("+10 s") }
                    if (next == null) Spacer(Modifier.width(48.dp)) else IconButton({ choose(next) }) {
                        Icon(androidx.compose.ui.res.painterResource(R.drawable.skip_next), "Next episode $next")
                    }
                }
            }
        }
    }
}

internal fun clockTime(ms: Long): String {
    val seconds = ms / 1000
    return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
