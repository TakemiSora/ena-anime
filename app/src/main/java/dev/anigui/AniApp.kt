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

import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val suggestions = listOf("Mushishi", "Mob Psycho 100", "Samurai Champloo", "Violet Evergarden")
private val Show.artIndex get() = key.hashCode() and Int.MAX_VALUE

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AniApp(dark: Boolean = isSystemInDarkTheme(), model: SearchModel) {
    val preferences by model.preferences.collectAsStateWithLifecycle()
    val dynamic = preferences.dynamic
    val storageError by model.storageError.collectAsStateWithLifecycle()
    var expandedHistory by rememberSaveable { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(false) }
    var clearHistory by rememberSaveable { mutableStateOf(false) }
    var savedTab by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val state by model.state.collectAsStateWithLifecycle()
    val query = state.query
    val chosen by model.selected.collectAsStateWithLifecycle()
    val saved = preferences.shows
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val savedList = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun search(text: String) {
        focus.clearFocus()
        model.submit(text)
        scope.launch { list.scrollToItem(0) }
    }
    AniTheme(dynamic, dark) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding()) {
            val wide = maxWidth >= 840.dp && LocalDensity.current.fontScale < 1.6f
            val destination = if (wide) null else chosen
            val navigation = remember { SeekableTransitionState(destination) }
            val transition = rememberTransition(navigation, label = "Series navigation")
            LaunchedEffect(destination) { navigation.animateTo(destination) }
            PredictiveBackHandler(chosen != null || savedTab || query.isNotEmpty()) { events ->
                try {
                    events.collect { event ->
                        if (!wide && chosen != null && navigation.currentState == chosen &&
                            scope.coroutineContext[MotionDurationScale]?.scaleFactor != 0f
                        ) navigation.seekTo(event.progress, null)
                    }
                    when {
                        chosen != null -> model.select(null)
                        savedTab -> savedTab = false
                        else -> model.edit("")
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
                    val direction = if (targetState == null) -1 else 1
                    (fadeIn(effects) + slideInHorizontally(spatial) { it * direction / 8 }) togetherWith
                        (fadeOut(effects) + slideOutHorizontally(spatial) { -it * direction / 8 })
                }) { screen ->
                    val visibility = this
                    @Composable fun art(id: String): Modifier = if (wide) Modifier else
                        Modifier.sharedElement(rememberSharedContentState("art-$id"), visibility)
                    Row {
                        if (screen == null) {
                            Column(Modifier.weight(1f)) {
                                val results = if (savedTab) Results.Ready(saved) else state.results
                                LazyColumn(Modifier.weight(1f), if (savedTab) savedList else list, contentPadding = PaddingValues(18.dp, 10.dp)) {
                                    item {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Surface(shape = RoundedCornerShape(13.dp), color = MaterialTheme.colorScheme.primary) {
                                                Icon(Icons.Default.PlayArrow, null, Modifier.size(36.dp).padding(4.dp))
                                            }
                                            Text("ani-gui", Modifier.padding(start = 10.dp).weight(1f),
                                                style = MaterialTheme.typography.headlineSmall, fontWeight = Bold)
                                            TextButton({ focus.clearFocus(); history = true }) { Text("History") }
                                            IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Settings") }
                                        }
                                        Spacer(Modifier.height(16.dp))
                                        if (!savedTab) {
                                            var searching by remember { mutableStateOf(false) }
                                            val inset by animateDpAsState(if (searching) 0.dp else 5.dp,
                                                MaterialTheme.motionScheme.fastSpatialSpec(), label = "Search width")
                                            TextField(query, model::edit,
                                                Modifier.fillMaxWidth().padding(horizontal = inset.coerceAtLeast(0.dp)).onFocusChanged { searching = it.isFocused }, singleLine = true, shape = CircleShape,
                                                placeholder = { Text("Search anime", maxLines = 1) },
                                                leadingIcon = {
                                                    IconButton({ search(query) }, enabled = query.isNotBlank()) {
                                                        Icon(Icons.Default.Search, "Search catalog")
                                                    }
                                                },
                                                trailingIcon = if (query.isEmpty()) null else ({
                                                    IconButton({ model.edit("") }) { Icon(Icons.Default.Close, "Clear search") }
                                                }),
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                                keyboardActions = KeyboardActions(onSearch = { search(query) }),
                                                colors = TextFieldDefaults.colors(
                                                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
                                        }
                                    }
                                    when (results) {
                                        Results.Idle -> {
                                            if (query.isBlank()) {
                                                val recent = preferences.recent
                                                if (recent.isNotEmpty()) {
                                                    item {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Text("Recent searches", Modifier.weight(1f), fontWeight = Bold)
                                                            if (recent.size > 3) TextButton({ expandedHistory = !expandedHistory }) {
                                                                Text(if (expandedHistory) "Show less" else "Show all")
                                                            }
                                                        }
                                                    }
                                                    items(if (expandedHistory) recent else recent.take(3), key = { "recent-$it" }) { term ->
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable { search(term) },
                                                                verticalAlignment = Alignment.CenterVertically) {
                                                                Icon(Icons.Default.Search, null)
                                                                Text(term, Modifier.padding(horizontal = 12.dp), maxLines = 2)
                                                            }
                                                            IconButton({ model.update { it.copy(recent = it.recent - term) } }) {
                                                                Icon(Icons.Default.Close, "Remove $term from history")
                                                            }
                                                        }
                                                    }
                                                }
                                                item("featured") {
                                                    Spacer(Modifier.height(20.dp))
                                                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp))
                                                        .clickable { search("Frieren") }) {
                                                        Landscape(0, Modifier.matchParentSize(), true)
                                                        Column(Modifier.padding(22.dp).widthIn(max = 260.dp)) {
                                                            Text("FEATURED SEARCH", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                                            Spacer(Modifier.height(38.dp))
                                                            Text("Frieren", color = Color.White, style = MaterialTheme.typography.displaySmall, fontWeight = Bold)
                                                            Text("Beyond Journey’s End", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                                        }
                                                    }
                                                }
                                                item { SectionTitle("Suggested searches") }
                                                itemsIndexed(suggestions) { i, title ->
                                                    CatalogRow(title, "", i + 1, Modifier, false, groupShape(i, suggestions.size)) {
                                                        search(title)
                                                    }
                                                }
                                            } else item {
                                                TextButton({ search(query) }) { Text("Search for “$query”") }
                                            }
                                        }
                                        Results.Loading -> item {
                                            Row(Modifier.padding(vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                                                CatalogLoading()
                                                Text("Searching Miruro…", Modifier.padding(start = 12.dp))
                                            }
                                        }
                                        is Results.Failed -> item {
                                            Text(results.message, Modifier.padding(top = 22.dp).semantics { liveRegion = LiveRegionMode.Polite })
                                            Button({ search(query) }) { Text("Retry") }
                                        }
                                        is Results.Ready -> {
                                            val rows = results.shows
                                            item { SectionTitle(if (savedTab) "Saved" else "Results (${rows.size})") }
                                            if (rows.isEmpty()) item {
                                                Text(if (savedTab) "Save a series to find it here." else "No matches. Try a different title.")
                                                TextButton({ savedTab = false; model.edit("") }) { Text("Browse all") }
                                            }
                                            itemsIndexed(rows, key = { _, show -> show.key }) { i, show ->
                                                CatalogRow(show.title, show.metadata, show.artIndex, art(show.key),
                                                    chosen?.key == show.key, groupShape(i, rows.size),
                                                    Modifier.animateItem(fadeInSpec = effects, placementSpec = spatial, fadeOutSpec = effects)) {
                                                    focus.clearFocus()
                                                    if (savedTab) model.select(show) else model.openResult(show)
                                                }
                                            }
                                        }
                                    }
                                }
                                NavigationBar(windowInsets = WindowInsets(0)) {
                                    NavigationBarItem(!savedTab, { savedTab = false; model.select(null) },
                                        { Icon(Icons.Default.Search, null) }, label = { Text("Discover") })
                                    NavigationBarItem(savedTab, { savedTab = true; model.select(null) },
                                        { Icon(Icons.Default.Favorite, null) }, label = { Text("Saved") })
                                }
                            }
                        }
                        val show = if (wide) chosen else screen
                        if (show != null) {
                            Box(Modifier.weight(1f)) {
                                key(show.key) {
                                    Details(show, model.episodes, art(show.key), saved.any { it.key == show.key },
                                        { model.select(null) }, { model.toggle(show) })
                                }
                            }
                        }
                    }
                }
            }
            if (storageError) AlertDialog(onDismissRequest = { model.storageError.value = false },
                title = { Text("Storage unavailable") },
                text = { Text("Your changes may not be saved. Check device storage and reopen ani-gui.") },
                confirmButton = { TextButton({ model.storageError.value = false }) { Text("OK") } })
            if (history && !clearHistory) AlertDialog(onDismissRequest = { history = false },
                title = { Text("Search history") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (!preferences.record) Text("Saving is paused in Settings.")
                        if (preferences.recent.isEmpty()) {
                            Text("No saved searches yet.")
                            if (preferences.record && !preferences.automatic) {
                                Text("Press Search or open a result to save a search.")
                            }
                        }
                        preferences.recent.forEach { term ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(term, Modifier.weight(1f).clickable {
                                    history = false
                                    savedTab = false
                                    model.select(null)
                                    search(term)
                                }.heightIn(min = 48.dp).padding(vertical = 12.dp))
                                IconButton({ model.update { it.copy(recent = it.recent - term) } }) {
                                    Icon(Icons.Default.Close, "Delete $term")
                                }
                            }
                        }
                    }
                },
                dismissButton = {
                    if (preferences.recent.isNotEmpty()) TextButton({ clearHistory = true }) { Text("Clear history") }
                },
                confirmButton = { TextButton({ history = false }) { Text("Done") } })
            if (clearHistory) AlertDialog(onDismissRequest = { clearHistory = false },
                title = { Text("Clear all recent searches?") },
                text = { Text("Your saved series will stay in Saved.") },
                confirmButton = { TextButton({
                    model.update { it.copy(recent = emptyList()) }
                    clearHistory = false
                }) { Text("Clear all") } },
                dismissButton = { TextButton({ clearHistory = false }) { Text("Cancel") } })
            if (settings && !clearHistory) AlertDialog(onDismissRequest = { settings = false },
                title = { Text("Settings") }, text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (Build.VERSION.SDK_INT >= 31) Row(Modifier.fillMaxWidth()
                            .toggleable(dynamic, role = Role.Switch) { value -> model.update { it.copy(dynamic = value) } },
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("Dynamic color", Modifier.weight(1f))
                            Switch(dynamic, null)
                        }
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(preferences.record, role = Role.Switch) { value ->
                                model.update { it.copy(record = value) }
                            }, verticalAlignment = Alignment.CenterVertically) {
                            Text("Save searches", Modifier.weight(1f))
                            Switch(preferences.record, null)
                        }
                        if (preferences.record) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(preferences.automatic, role = Role.Switch) { value ->
                                model.update { it.copy(automatic = value) }
                            }, verticalAlignment = Alignment.CenterVertically) {
                            Text("Save automatic searches", Modifier.weight(1f))
                            Switch(preferences.automatic, null)
                        }
                        TextButton({ clearHistory = true }, enabled = preferences.recent.isNotEmpty()) {
                            Text("Clear search history")
                        }
                        Text("Preferred audio", fontWeight = Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(null, AudioMode.SUB, AudioMode.DUB).forEach { mode ->
                                FilterChip(preferences.audio == mode,
                                    { model.update { it.copy(audio = mode) } },
                                    label = { Text(mode?.label ?: "Auto") })
                            }
                        }
                        var loading by remember { mutableStateOf(false) }
                        TextButton({ loading = !loading }) {
                            Text(if (loading) "Stop preview" else "Preview loading animation")
                            if (loading) CatalogLoading()
                        }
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

@Composable
private fun SectionTitle(title: String) {
    Text(title, Modifier.padding(top = 22.dp, bottom = 12.dp).semantics { heading() },
        style = MaterialTheme.typography.headlineSmall, fontWeight = Bold)
}

@Composable
private fun CatalogRow(title: String, metadata: String, index: Int, art: Modifier,
                       selected: Boolean, shape: RoundedCornerShape, modifier: Modifier = Modifier, open: () -> Unit) {
    Surface(onClick = open, modifier = modifier, shape = shape,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Landscape(index, Modifier.size(58.dp).then(art).clip(RoundedCornerShape(15.dp)))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = Bold)
                if (metadata.isNotEmpty()) Text(metadata, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (art == Modifier && metadata.isEmpty()) Icons.Default.Search else Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    }
    Spacer(Modifier.height(3.dp))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Details(show: Show, episodes: Episodes, artwork: Modifier, saved: Boolean, back: () -> Unit, toggle: () -> Unit) {
    val live by episodes.state.collectAsStateWithLifecycle()
    val state = live?.takeIf { it.show.key == show.key }
    val numbers = state?.numbers.orEmpty()
    val pin = LocalConfiguration.current.screenHeightDp > 500 && LocalDensity.current.fontScale < 1.5f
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
            Landscape(show.artIndex, Modifier.fillMaxWidth().height(158.dp).then(artwork).clip(RoundedCornerShape(32.dp)))
            Text(show.title, Modifier.padding(vertical = 14.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineMedium, fontWeight = Bold)
            if (show.metadata.isNotBlank()) Text(show.metadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
        }
        if (state != null) {
            if (pin) stickyHeader { EpisodeOptions(state, episodes) }
            else item { EpisodeOptions(state, episodes) }
        }
        itemsIndexed(numbers, key = { _, number -> number }) { i, number ->
            val active = number == state?.number
            val round by animateDpAsState(if (active) 28.dp else 5.dp,
                MaterialTheme.motionScheme.fastSpatialSpec(), label = "Episode corners")
            val fill by animateColorAsState(if (active) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "Episode selection")
            Surface(selected = active, onClick = { episodes.choose(number) }, shape = groupShape(i, numbers.size, round.coerceAtLeast(0.dp)),
                color = fill) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Episode $number", Modifier.weight(1f))
                    if (active) Icon(Icons.Default.Check, null)
                }
            }
            Spacer(Modifier.height(3.dp))
        }
    }
}

private val AudioMode.label get() = if (this == AudioMode.DUB) "Dub" else "Sub"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EpisodeOptions(state: EpisodeState, episodes: Episodes) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(vertical = 10.dp)) {
        Text(state.number?.let { "Episode $it audio" } ?: "Episodes",
            style = MaterialTheme.typography.titleLarge, fontWeight = Bold,
            modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(10.dp))
        when {
            state.loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CatalogLoading()
                Text(if (state.number == null) "Loading episodes…" else "Checking languages…",
                    Modifier.padding(start = 12.dp))
            }
            state.error != null -> {
                Text(state.error, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                TextButton(episodes::retry) { Text("Retry") }
            }
            else -> {
                if (state.selectedMode == null) {
                    Text("${state.preferred?.label} unavailable for this episode. Choose another language.",
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(bottom = 8.dp))
                }
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AudioMode.entries.filter { it in state.modes }.forEach { mode ->
                        val selected = state.selectedMode == mode
                        val radius by animateDpAsState(if (selected) 32.dp else 14.dp,
                            MaterialTheme.motionScheme.fastSpatialSpec(), label = "Language corners")
                        val tone by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            MaterialTheme.motionScheme.fastEffectsSpec(), label = "Language tone")
                        Surface(selected = selected, onClick = { episodes.language(mode) }, Modifier.weight(1f),
                            shape = RoundedCornerShape(radius.coerceAtLeast(0.dp)),
                            color = tone, contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) {
                            Row(Modifier.heightIn(min = 52.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                if (selected) Icon(Icons.Default.Check, null)
                                Text(mode.label, Modifier.padding(6.dp))
                            }
                        }
                    }
                }
                Text("Episodes (${state.numbers.size})", Modifier.padding(top = 16.dp),
                    style = MaterialTheme.typography.titleMedium, fontWeight = Bold)
            }
        }
    }
}
