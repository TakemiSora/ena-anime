package dev.anigui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

private data class Sample(val name: String, val genre: String, val count: Int)
private val samples = listOf(
    Sample("Frieren: Beyond Journey’s End", "Fantasy", 28),
    Sample("Mushishi", "Mystery", 26),
    Sample("Mob Psycho 100", "Supernatural", 12),
    Sample("Samurai Champloo", "Adventure", 26),
    Sample("Violet Evergarden", "Drama", 13)
)

@Composable
internal fun AniApp(dark: Boolean = isSystemInDarkTheme()) {
    var dynamic by rememberSaveable { mutableStateOf(false) }
    var savedTab by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableIntStateOf(-1) }
    var saved by rememberSaveable { mutableStateOf(intArrayOf()) }
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    BackHandler(chosen >= 0 || savedTab || query.isNotEmpty()) {
        when {
            chosen >= 0 -> chosen = -1
            savedTab -> savedTab = false
            else -> query = ""
        }
    }
    AniTheme(dynamic, dark) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding()) {
            val wide = maxWidth >= 840.dp && LocalDensity.current.fontScale < 1.6f
            Row {
                if (chosen < 0 || wide) {
                    Column(Modifier.weight(1f)) {
                        val current = if (savedTab) "" else query
                        val matches = samples.indices.filter {
                            (!savedTab || it in saved) && samples[it].name.contains(current.trim(), true)
                        }
                        LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(18.dp, 10.dp)) {
                            item {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(shape = RoundedCornerShape(13.dp), color = MaterialTheme.colorScheme.primary) {
                                        Icon(Icons.Default.PlayArrow, null, Modifier.size(36.dp).padding(4.dp))
                                    }
                                    Text("ani-gui", Modifier.padding(start = 10.dp).weight(1f),
                                        style = MaterialTheme.typography.headlineSmall, fontWeight = Bold)
                                    IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Settings") }
                                }
                                Spacer(Modifier.height(16.dp))
                                if (!savedTab) {
                                    TextField(query, { query = it; chosen = -1 },
                                        Modifier.fillMaxWidth(), singleLine = true, shape = CircleShape,
                                        placeholder = { Text("Search anime", maxLines = 1) },
                                        leadingIcon = { Icon(Icons.Default.Search, null) },
                                        trailingIcon = if (query.isEmpty()) null else ({
                                            IconButton({ query = "" }) { Icon(Icons.Default.Close, "Clear search") }
                                        }),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                                        colors = TextFieldDefaults.colors(
                                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
                                }
                            }
                            val featured = !savedTab && current.isBlank()
                            if (featured) item {
                                Spacer(Modifier.height(20.dp))
                                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp))
                                    .clickable { focus.clearFocus(); chosen = 0 }) {
                                    Landscape(0, Modifier.matchParentSize(), true)
                                    Column(Modifier.padding(22.dp).widthIn(max = 260.dp)) {
                                        Text("FEATURED", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                        Spacer(Modifier.height(38.dp))
                                        Text("Frieren", color = Color.White, style = MaterialTheme.typography.displaySmall, fontWeight = Bold)
                                        Text("Beyond Journey’s End", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }
                            item {
                                Text(when { savedTab -> "Saved"; featured -> "Explore"; else -> "Results" },
                                    Modifier.padding(top = 22.dp, bottom = 12.dp).semantics { heading() },
                                    style = MaterialTheme.typography.headlineSmall, fontWeight = Bold)
                            }
                            if (matches.isEmpty()) item {
                                Text(if (savedTab) "Save a series to find it here." else "No matching titles in this preview.")
                                TextButton({ savedTab = false; query = "" }) { Text("Browse all") }
                            }
                            val rows = matches.drop(if (featured) 1 else 0)
                            itemsIndexed(rows, key = { _, id -> id }) { i, id ->
                                val sample = samples[id]
                                Surface(onClick = { focus.clearFocus(); chosen = id },
                                    color = if (chosen == id) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                    shape = groupShape(i, rows.size)) {
                                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Landscape(id, Modifier.size(58.dp).clip(RoundedCornerShape(15.dp)))
                                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                            Text(sample.name, style = MaterialTheme.typography.titleMedium, fontWeight = Bold)
                                            Text("${sample.genre}  ·  ${sample.count} episodes", style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                            }
                            item { Text("Sample catalog", Modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.labelMedium) }
                        }
                        NavigationBar(windowInsets = WindowInsets(0)) {
                            NavigationBarItem(!savedTab, { savedTab = false; chosen = -1 },
                                { Icon(Icons.Default.Search, null) }, label = { Text("Discover") })
                            NavigationBarItem(savedTab, { savedTab = true; chosen = -1 },
                                { Icon(Icons.Default.Favorite, null) }, label = { Text("Saved") })
                        }
                    }
                }
                if (chosen >= 0) {
                    val id = chosen
                    Box(Modifier.weight(1f)) {
                        key(id) {
                            Details(id, id in saved, { chosen = -1 }) {
                                saved = if (id in saved) saved.filterNot { it == id }.toIntArray() else saved + id
                            }
                        }
                    }
                }
            }
            if (settings) AlertDialog(onDismissRequest = { settings = false },
                title = { Text("Settings") }, text = {
                    Column {
                        if (Build.VERSION.SDK_INT >= 31) Row(Modifier.fillMaxWidth()
                            .toggleable(dynamic, role = Role.Switch) { dynamic = it },
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("Dynamic color", Modifier.weight(1f))
                            Switch(dynamic, null)
                        }
                        Text("Preview mode", Modifier.padding(top = 16.dp), fontWeight = Bold)
                        Text("Search uses sample titles. Saved items last for this session. Playback is off.")
                    }
                }, confirmButton = { TextButton({ settings = false }) { Text("Done") } })
        }
    }
}

private fun groupShape(i: Int, count: Int): RoundedCornerShape {
    val top = if (i == 0) 24.dp else 5.dp
    val bottom = if (i == count - 1) 24.dp else 5.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
private fun Details(id: Int, saved: Boolean, back: () -> Unit, toggle: () -> Unit) {
    val show = samples[id]
    var episode by rememberSaveable { mutableIntStateOf(1) }
    var dub by rememberSaveable { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(18.dp, 10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                IconToggleButton(saved, { toggle() }) {
                    Icon(if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        if (saved) "Remove from saved" else "Save series")
                }
            }
            Landscape(id, Modifier.fillMaxWidth().height(158.dp).clip(RoundedCornerShape(32.dp)))
            Text(show.name, Modifier.padding(vertical = 14.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineMedium, fontWeight = Bold)
            Text("${show.genre}  ·  ${show.count} episodes", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({}, enabled = false, modifier = Modifier.padding(top = 18.dp).fillMaxWidth().heightIn(min = 58.dp)) {
                Icon(Icons.Default.PlayArrow, null)
                Text("Play episode $episode", Modifier.padding(start = 8.dp))
            }
            Text("Playback is off in this preview.", Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.bodySmall)
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Sub", "Dub").forEachIndexed { i, name ->
                    val selected = dub == (i == 1)
                    Surface(selected = selected, onClick = { dub = i == 1 }, Modifier.weight(1f),
                        shape = if (selected) CircleShape else RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(Modifier.heightIn(min = 52.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            if (selected) Icon(Icons.Default.Check, null)
                            Text(name, Modifier.padding(6.dp))
                        }
                    }
                }
            }
            Text("Episodes", Modifier.padding(vertical = 16.dp), style = MaterialTheme.typography.titleLarge, fontWeight = Bold)
        }
        items(show.count) { i ->
            val active = i + 1 == episode
            Surface(selected = active, onClick = { episode = i + 1 }, shape = groupShape(i, show.count),
                color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Episode ${i + 1}", Modifier.weight(1f))
                    if (active) Icon(Icons.Default.Check, null)
                }
            }
            Spacer(Modifier.height(3.dp))
        }
    }
}
