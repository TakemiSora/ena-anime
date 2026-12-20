package dev.anigui

import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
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

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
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
    val savedList = rememberLazyListState()
    val scope = rememberCoroutineScope()
    AniTheme(dynamic, dark) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding()) {
            val wide = maxWidth >= 840.dp && LocalDensity.current.fontScale < 1.6f
            val destination = if (wide) -1 else chosen
            val navigation = remember { SeekableTransitionState(destination) }
            val transition = rememberTransition(navigation, label = "Series navigation")
            LaunchedEffect(destination) { navigation.animateTo(destination) }
            PredictiveBackHandler(chosen >= 0 || savedTab || query.isNotEmpty()) { events ->
                try {
                    events.collect { event ->
                        if (!wide && chosen >= 0 && navigation.currentState == chosen &&
                            scope.coroutineContext[MotionDurationScale]?.scaleFactor != 0f
                        ) navigation.seekTo(event.progress, -1)
                    }
                    when {
                        chosen >= 0 -> chosen = -1
                        savedTab -> savedTab = false
                        else -> query = ""
                    }
                } catch (cancel: CancellationException) {
                    scope.launch { navigation.animateTo(destination) }
                    throw cancel
                }
            }
            val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
            val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            SharedTransitionLayout {
                transition.AnimatedContent(transitionSpec = {
                    val direction = if (targetState == -1) -1 else 1
                    (fadeIn(effects) + slideInHorizontally(spatial) { it * direction / 8 }) togetherWith
                        (fadeOut(effects) + slideOutHorizontally(spatial) { -it * direction / 8 })
                }) { screen ->
                    val visibility = this
                    @Composable fun art(id: Int): Modifier = if (wide) Modifier else
                        Modifier.sharedElement(rememberSharedContentState("art-$id"), visibility)
                    Row {
                        if (screen < 0) {
                            Column(Modifier.weight(1f)) {
                                val current = if (savedTab) "" else query
                                val matches = samples.indices.filter {
                                    (!savedTab || it in saved) && samples[it].name.contains(current.trim(), true)
                                }
                                LazyColumn(Modifier.weight(1f), if (savedTab) savedList else list, contentPadding = PaddingValues(18.dp, 10.dp)) {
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
                                            var searching by remember { mutableStateOf(false) }
                                            val inset by animateDpAsState(if (searching) 0.dp else 5.dp,
                                                MaterialTheme.motionScheme.fastSpatialSpec(), label = "Search width")
                                            TextField(query, { query = it; chosen = -1 },
                                                Modifier.fillMaxWidth().padding(horizontal = inset.coerceAtLeast(0.dp)).onFocusChanged { searching = it.isFocused }, singleLine = true, shape = CircleShape,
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
                                    if (featured) item(key = "feature") {
                                        Spacer(Modifier.height(20.dp))
                                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp))
                                            .clickable { focus.clearFocus(); chosen = 0 }) {
                                            Landscape(0, Modifier.matchParentSize().then(art(0)), true)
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
                                    itemsIndexed(rows, key = { _, id -> "$savedTab-$id" }) { i, id ->
                                        val sample = samples[id]
                                        Surface(onClick = { focus.clearFocus(); chosen = id },
                                            modifier = Modifier.animateItem(fadeInSpec = effects, placementSpec = spatial, fadeOutSpec = effects),
                                            color = if (chosen == id) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                            shape = groupShape(i, rows.size)) {
                                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Landscape(id, Modifier.size(58.dp).then(art(id)).clip(RoundedCornerShape(15.dp)))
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
                        val id = if (wide) chosen else screen
                        if (id >= 0) {
                            Box(Modifier.weight(1f)) {
                                key(id) {
                                    Details(id, art(id), id in saved, { chosen = -1 }) {
                                        saved = if (id in saved) saved.filterNot { it == id }.toIntArray() else saved + id
                                    }
                                }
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
                        var loading by remember { mutableStateOf(false) }
                        TextButton({ loading = !loading }) {
                            Text(if (loading) "Stop preview" else "Preview loading animation")
                            if (loading) CatalogLoading()
                        }
                        Text("Preview mode", Modifier.padding(top = 16.dp), fontWeight = Bold)
                        Text("Search uses sample titles. Saved items last for this session. Playback is off.")
                    }
                }, confirmButton = { TextButton({ settings = false }) { Text("Done") } })
        }
    }
}

private fun groupShape(i: Int, count: Int, inner: androidx.compose.ui.unit.Dp = 5.dp): RoundedCornerShape {
    val top = if (i == 0) 24.dp else inner
    val bottom = if (i == count - 1) 24.dp else inner
    return RoundedCornerShape(top, top, bottom, bottom)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CatalogLoading() {
    val modifier = Modifier.size(36.dp).semantics { contentDescription = "Loading" }
    if (rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
        CircularProgressIndicator(progress = { .75f }, modifier = modifier)
    } else LoadingIndicator(modifier)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Details(id: Int, artwork: Modifier, saved: Boolean, back: () -> Unit, toggle: () -> Unit) {
    val show = samples[id]
    var episode by rememberSaveable { mutableIntStateOf(1) }
    var dub by rememberSaveable { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(18.dp, 10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                val presses = remember { MutableInteractionSource() }
                val pressed by presses.collectIsPressedAsState()
                val scale by animateFloatAsState(if (pressed) .82f else 1f,
                    MaterialTheme.motionScheme.fastSpatialSpec(), label = "Save press")
                IconToggleButton(saved, { toggle() }, interactionSource = presses) {
                    Icon(if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        if (saved) "Remove from saved" else "Save series",
                        Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
                }
            }
            Landscape(id, Modifier.fillMaxWidth().height(158.dp).then(artwork).clip(RoundedCornerShape(32.dp)))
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
                    val radius by animateDpAsState(if (selected) 32.dp else 14.dp,
                        MaterialTheme.motionScheme.fastSpatialSpec(), label = "Language corners")
                    val tone by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.motionScheme.fastEffectsSpec(), label = "Language tone")
                    Surface(selected = selected, onClick = { dub = i == 1 }, Modifier.weight(1f),
                        shape = RoundedCornerShape(radius.coerceAtLeast(0.dp)),
                        color = tone, contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) {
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
            val round by animateDpAsState(if (active) 28.dp else 5.dp,
                MaterialTheme.motionScheme.fastSpatialSpec(), label = "Episode corners")
            val fill by animateColorAsState(if (active) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "Episode selection")
            Surface(selected = active, onClick = { episode = i + 1 }, shape = groupShape(i, show.count, round.coerceAtLeast(0.dp)),
                color = fill) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Episode ${i + 1}", Modifier.weight(1f))
                    if (active) Icon(Icons.Default.Check, null)
                }
            }
            Spacer(Modifier.height(3.dp))
        }
    }
}
