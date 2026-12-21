package dev.anigui

import android.text.format.Formatter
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
    FilledTonalIconButton({
        if (item == null && mode != null && selection != null) library.enqueue(selection, mode, episodes)
        open()
    }, Modifier.size(56.dp), enabled = mode != null && selection != null) {
        when {
            item?.source != null -> Icon(Icons.Default.Check, "Open downloaded episode")
            item?.active == true -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
            else -> Icon(painterResource(R.drawable.download), if (item == null) "Download episode" else "Manage download")
        }
    }
}

@Composable
internal fun DownloadLibrary(episodes: Episodes, close: () -> Unit, play: (OfflineEpisode) -> Unit) {
    val library = downloads()
    val rows by library.items.collectAsStateWithLifecycle()
    val free by library.free.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    var remove by remember { mutableStateOf(emptyList<OfflineEpisode>()) }
    LaunchedEffect(Unit) { library.refresh() }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.safeDrawingPadding().widthIn(max = 680.dp),
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                        Text("Downloads", style = MaterialTheme.typography.headlineMedium)
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.padding(20.dp)) {
                            Text("${size(rows.sumOf { it.bytes })} used", style = MaterialTheme.typography.headlineSmall)
                            Text("${size(free)} available on device")
                            Text("Saved in ani-gui · HLS prefers 720p", style = MaterialTheme.typography.bodySmall)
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
                items(rows, key = { it.dir.name }) { item ->
                    Card(Modifier.fillMaxWidth().animateItem(), shape = MaterialTheme.shapes.large) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.selection.show.title, style = MaterialTheme.typography.titleMedium)
                            Text("Episode ${item.selection.number} · ${item.mode.label} · ${size(item.bytes)}")
                            if (item.active) {
                                val pct = item.percent
                                if (pct == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                                else LinearProgressIndicator({ pct / 100f }, Modifier.fillMaxWidth())
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(item.status + (item.percent?.let { " $it%" } ?: ""), Modifier.weight(1f))
                                if (item.source != null) FilledTonalButton({ play(item) }) { Text("Play") }
                                else if (!item.active) TextButton({ library.remove(item, episodes) }) { Text("Retry") }
                                if (item.active) TextButton({ library.remove(item) }) { Text("Cancel") }
                                else IconButton({ remove = listOf(item) }) {
                                    Icon(Icons.Default.Delete, "Delete episode ${item.selection.number}")
                                }
                            }
                        }
                    }
                }
            }
        }
        if (remove.isNotEmpty()) AlertDialog({ remove = emptyList() },
            title = { Text("Delete ${remove.size} download${if (remove.size == 1) "" else "s"}?") },
            text = { Text("This frees ${size(remove.sumOf { it.bytes })}. Watch progress will be kept.") },
            confirmButton = { TextButton({
                remove.forEach { library.remove(it) }
                remove = emptyList()
            }) { Text("Delete") } },
            dismissButton = { TextButton({ remove = emptyList() }) { Text("Keep") } })
    }
}
