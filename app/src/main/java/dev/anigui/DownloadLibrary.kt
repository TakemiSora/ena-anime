package dev.anigui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout

import android.text.format.Formatter
import androidx.compose.foundation.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
private fun downloads() = (LocalContext.current.applicationContext as AniApplication).downloads

@Composable
internal fun DownloadButton(state: EpisodeState, episodes: Episodes, open: () -> Unit) {
    val library = downloads()
    val rows by library.items.collectAsStateWithLifecycle()
    val mode = state.selectedMode
    val selection = state.number?.let { Selection(state.show, it) }
    val item = if (mode == null || selection == null) null else rows.find { it.matches(selection, mode) }
    var picker by remember(selection, mode) { mutableStateOf(false) }
    val request = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    if (picker && mode != null && selection != null) {
        DownloadPicker(selection, mode, state.modes, episodes, { picker = false }) { selected, pick ->
            if (android.os.Build.VERSION.SDK_INT >= 33) request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            library.enqueue(selection, selected, episodes, pick)
            picker = false
            open()
        }
    }
    FilledTonalIconButton({
        if (item == null) picker = true else open()
    }, Modifier.size(56.dp), enabled = mode != null && selection != null) {
        when {
            item?.source != null -> Icon(Icons.Default.Check, "Open downloaded episode")
            item?.active == true -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
            else -> Icon(painterResource(R.drawable.download), if (item == null) "Download episode" else "Manage download")
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun DownloadLibrary(episodes: Episodes, history: LibraryState, close: () -> Unit, play: (OfflineEpisode) -> Unit) {
    val library = downloads()
    val rows by library.items.collectAsStateWithLifecycle()
    val free by library.free.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    var remove by remember { mutableStateOf(emptyList<OfflineEpisode>()) }
    LaunchedEffect(Unit) { library.refresh() }
    var series by rememberSaveable { mutableStateOf<String?>(null) }
    val groups = rows.groupBy { it.selection.show.key }
    val hasSeries = series in groups
    val back: () -> Unit = { if (!hasSeries) close() else series = null }
    LaunchedEffect(hasSeries) { if (!hasSeries) series = null }
    Dialog(back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.safeDrawingPadding()) {
            val split = maxWidth >= 840.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.6f
            val available = maxWidth
            val listWidth = (maxWidth * .4f).coerceIn(340.dp, 480.dp)
            val listState = rememberLazyListState()
            SharedTransitionLayout {
            AnimatedContent(if (split) null else series, label = "Offline series") { screen ->
            val visibility = this
            val displayed = if (split) series else screen
            @Composable fun art(id: String) = if (split) Modifier else
                Modifier.sharedElement(rememberSharedContentState("offline-$id"), visibility)
    val current = groups[displayed].orEmpty().sortedBy { it.selection.number.toDoubleOrNull() ?: Double.MAX_VALUE }
    val ready = current.filter { it.source != null }
    val transfers = current.filter { it.source == null }
    val numbers = ready.map { it.selection.number }.distinct()
    var number by rememberSaveable(displayed) { mutableStateOf<String?>(null) }
    val savedNumber = displayed?.let(history::lastEpisode)
    var audio by rememberSaveable(displayed) { mutableStateOf(history.audio) }
    val selected = number?.takeIf { it in numbers } ?: savedNumber?.takeIf { it in numbers } ?: numbers.firstOrNull()
            Row {
            @Composable fun LibraryPane(details: Boolean, modifier: Modifier) {
            LazyColumn(modifier, state = if (details) rememberLazyListState() else listState,
                contentPadding = PaddingValues(pageGutter(if (!split || current.isEmpty()) available else if (details) available - listWidth else listWidth), 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(if (split && !details) close else back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                        Text(if (!details) "Downloads" else "Offline episodes", style = MaterialTheme.typography.headlineMedium)
                    }
                }
                if (!details) item {
                    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Column(Modifier.padding(20.dp)) {
                            Text("${size(rows.sumOf { it.bytes })} used", style = MaterialTheme.typography.headlineSmall)
                            Text("${size(free)} available on device")
                            if (rows.any { it.source != null }) TextButton({ remove = rows.filter { it.source != null } }) {
                                Text("Delete all completed downloads")
                            }
                        }
                    }
                }
                if (rows.isEmpty()) item {
                    Text("Tap the download arrow next to Play on an episode to watch it offline.",
                        Modifier.padding(16.dp))
                }
                if (!details) items(groups.values.toList(), key = { it.first().selection.show.key }) { group ->
                    val first = group.first()
                    val show = first.selection.show
                    Card(onClick = { series = show.key }, modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = if (series == show.key)
                            MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface),
                        shape = MaterialTheme.shapes.medium) {
                        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OfflineArt(first, false, Modifier.size(68.dp, 102.dp).then(art(show.key)).clip(MaterialTheme.shapes.small))
                            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                Text(show.title, style = MaterialTheme.typography.titleMedium)
                                Text("${group.count { it.source != null }} ready · ${size(group.sumOf { it.bytes })}")
                                group.firstOrNull { it.active || it.source == null }?.let {
                                    Text(it.status + (it.percent?.let { p -> " · $p%" } ?: ""))
                                }
                            }
                            IconButton({ remove = group }) {
                                Icon(Icons.Default.Delete, "Delete all downloads for ${show.title}")
                            }
                        }
                    }
                }
                if (details) item {
                    val show = current.first().selection.show
                    SeriesBanner {
                        OfflineArt(current.first(), true, Modifier.matchParentSize()
                            .then(art(show.key)).clip(MaterialTheme.shapes.extraLarge))
                    }
                    Text(show.title, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.headlineMedium)
                    if (show.metadata.isNotBlank()) Text(show.metadata)
                    if (selected != null) {
                        val copies = ready.filter { it.selection.number == selected }
                        val episode = copies.firstOrNull { it.mode == audio } ?: copies.first()
                        val ms = history.positions["${show.key}/$selected"] ?: 0L
                        Text("Series audio", Modifier.padding(top = 16.dp, bottom = 10.dp),
                            style = MaterialTheme.typography.titleMedium)
                        SeriesAudio(copies.map { it.mode }.toSet(), episode.mode) { audio = it }
                        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ play(episode) }, Modifier.weight(1f).heightIn(min = 56.dp), shape = MaterialTheme.shapes.medium) {
                                Icon(Icons.Default.PlayArrow, null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (ms > 0) "Resume episode $selected · ${clockTime(ms)}" else "Play episode $selected")
                            }
                            FilledTonalIconButton({ remove = listOf(episode) }, Modifier.size(56.dp)) {
                                Icon(Icons.Default.Delete, "Delete episode $selected · ${episode.mode.label}")
                            }
                        }
                        Text(episode.trackSummary(), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
                        Text("Downloaded episodes (${numbers.size})", Modifier.padding(vertical = 16.dp),
                            style = MaterialTheme.typography.titleMedium)
                        EpisodeCalendar(EpisodeState(show, numbers, selected, loading = false), history) { number = it }
                    }
                    if (transfers.isNotEmpty()) Text("Downloads in progress", Modifier.padding(top = 16.dp),
                        style = MaterialTheme.typography.titleMedium)
                }
                items(if (details) transfers else emptyList(), key = { it.dir.name }) { item ->
                    Card(Modifier.fillMaxWidth().animateItem(), shape = MaterialTheme.shapes.large) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.trackSummary(), style = MaterialTheme.typography.bodyMedium)
                            Text("Episode ${item.selection.number} · ${item.mode.label} · ${size(item.bytes)}")
                            if (item.active) {
                                val pct = item.percent
                                if (pct == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                                else LinearProgressIndicator({ pct / 100f }, Modifier.fillMaxWidth())
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(item.status + (item.percent?.let { " $it%" } ?: ""), Modifier.weight(1f))
                                if (item.active) {
                                    TextButton({ library.pause(item) }) { Text("Pause") }
                                } else {
                                    TextButton({ library.resume(item, episodes) }) {
                                        Text(if (item.status in listOf("Paused", "Interrupted")) "Resume" else "Retry")
                                    }
                                }
                                IconButton({ remove = listOf(item) }) {
                                    Icon(Icons.Default.Delete, "Delete episode ${item.selection.number}")
                                }
                            }
                        }
                    }
                }
            }
            }
            if (current.isEmpty() || split) LibraryPane(false,
                if (split && current.isNotEmpty()) Modifier.width(listWidth) else Modifier.weight(1f))
            if (current.isNotEmpty()) key(displayed) { LibraryPane(true, Modifier.weight(1f)) }
            }
            }
            }
            }
        }
        if (remove.isNotEmpty()) AlertDialog({ remove = emptyList() },
            title = { Text("Delete ${remove.size} download${if (remove.size == 1) "" else "s"}?") },
            text = {
                val title = remove.map { it.selection.show.title }.distinct().singleOrNull()
                Text(listOfNotNull(title, "This frees ${size(remove.sumOf { it.bytes })}. Watch progress will be kept.").joinToString("\n"))
            },
            confirmButton = { TextButton({
                remove.forEach { library.remove(it) }
                remove = emptyList()
            }) { Text("Delete") } },
            dismissButton = { TextButton({ remove = emptyList() }) { Text("Keep") } })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadPicker(selection: Selection, initial: AudioMode, modes: Set<AudioMode>,
    episodes: Episodes, close: () -> Unit, start: (AudioMode, DownloadPick) -> Unit) {
    var mode by remember { mutableStateOf(initial) }
    var retry by remember { mutableIntStateOf(0) }
    var tracks by remember(mode, retry) { mutableStateOf<MenuTracks?>(null) }
    var error by remember(mode, retry) { mutableStateOf(false) }
    var pick by remember(mode, retry) { mutableStateOf(DownloadPick()) }
    LaunchedEffect(mode, retry) {
        try { tracks = inspectTracks(episodes, selection, mode) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { error = true }
    }
    AlertDialog(close, title = { Text("Download episode ${selection.number}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    modes.forEach { m -> FilterChip(mode == m, { mode = m }, { Text(m.label) }) }
                }
                if (error) TextButton({ retry++ }) { Text("Couldn't load tracks. Retry") }
                else if (tracks == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                tracks?.let { menu ->
                    @Composable fun options(title: String, labels: List<String>, value: String, select: (String) -> Unit) {
                        Text(title, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            labels.distinct().forEach { label ->
                                FilterChip(value == label, { select(label) },
                                    { Text(label.ifBlank { if (title == "Quality") "Auto" else "All available" }) })
                            }
                        }
                    }
                    options("Quality", listOf("") + menu.quality.keys, pick.quality) { pick = pick.copy(quality = it) }
                    if (menu.audio.isNotEmpty()) options("Audio track", listOf("") + menu.audio.keys, pick.audio) {
                        pick = pick.copy(audio = it)
                    }
                    options("Subtitles", listOf("", "Off") + menu.subtitles.keys + menu.captions.keys,
                        pick.subtitle) { pick = pick.copy(subtitle = it) }
                }
            }
        },
        confirmButton = { Button({ start(mode, pick) }, enabled = tracks != null) { Text("Download") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
private fun OfflineArt(item: OfflineEpisode, wide: Boolean, modifier: Modifier) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, item.dir, wide, item.status) {
        value = withContext(Dispatchers.IO) {
            val files = if (wide) listOf("banner", "cover") else listOf("cover", "banner")
            files.map { java.io.File(item.dir, it) }.firstNotNullOfOrNull {
                if (it.isFile) android.graphics.BitmapFactory.decodeFile(it.path) else null
            }
        }
    }
    val art = bitmap
    if (art == null) Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center) { Icon(Icons.Default.PlayArrow, null) }
    else Image(art.asImageBitmap(), null, modifier, contentScale = androidx.compose.ui.layout.ContentScale.Crop)
}

internal fun OfflineEpisode.trackSummary(): String {
    val quality = pick.quality.ifBlank { "Auto" }
    val audio = pick.audio.ifBlank { "All available" }
    val subtitles = pick.subtitle.ifBlank { "All available" }
    return "Quality: $quality  ·  Audio: $audio  ·  Subtitles: $subtitles"
}
