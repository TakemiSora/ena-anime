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

internal val LocalReduceMotion = compositionLocalOf { false }

@Composable
private fun reduceMotion() = LocalReduceMotion.current ||
    rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f

private enum class Tab { DISCOVER, SAVED, HISTORY }

private val suggestions = listOf(
    "Mushishi" to "Mystery · Supernatural",
    "Mob Psycho 100" to "Action · Comedy",
    "Samurai Champloo" to "Adventure · Samurai",
    "Violet Evergarden" to "Drama · Fantasy"
)
private val Show.artIndex get() = key.hashCode() and Int.MAX_VALUE

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AniApp(dark: Boolean = isSystemInDarkTheme(), model: SearchModel, muted: Boolean = false) {
    val preferences by model.preferences.collectAsStateWithLifecycle()
    val dynamic = preferences.dynamic
    val storageError by model.storageError.collectAsStateWithLifecycle()
    var clearHistory by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(Tab.DISCOVER) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var playerShowKey by remember { mutableStateOf<String?>(null) }
    val state by model.state.collectAsStateWithLifecycle()
    val query = state.query
    val chosen by model.selected.collectAsStateWithLifecycle()
    val saved = preferences.shows
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val savedList = rememberLazyListState()
    val historyList = rememberLazyListState()
    fun navigate(next: Tab) {
        focus.clearFocus()
        model.select(null)
        tab = next
        if (next == Tab.HISTORY) historyList.requestScrollToItem(0)
    }
    val scope = rememberCoroutineScope()
    fun search(text: String) {
        focus.clearFocus()
        model.submit(text)
        scope.launch { list.scrollToItem(0) }
    }
    AniTheme(dynamic, dark) {
        // Keep one player outside the animated compact and wide destinations.
        if (playerShowKey != null) {
            val episode by model.episodes.state.collectAsStateWithLifecycle()
            val current = episode
            val number = current?.number
            val mode = current?.selectedMode
            if (current == null || current.show.key != playerShowKey || current.show.key != chosen?.key) {
                LaunchedEffect(Unit) { playerShowKey = null }
            } else if (current.loading) {
                AlertDialog(onDismissRequest = { playerShowKey = null },
                    title = { Text("Loading episode $number…") },
                    confirmButton = { TextButton({ playerShowKey = null }) { Text("Cancel") } })
            } else if (number == null || mode == null) {
                LaunchedEffect(Unit) { playerShowKey = null }
            } else key(current.show.key, number) {
                val selection = Selection(current.show, number)
                PlayerScreen(selection, mode, model.episodes, muted,
                    preferences.positions["${current.show.key}/$number"] ?: 0L,
                    { ms -> model.update { it.checkpoint(selection, ms) } },
                    current.nextNumber, { playerShowKey = null })
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding()) {
            val wide = maxWidth >= 840.dp && LocalDensity.current.fontScale < 1.6f
            val destination = if (wide) null else chosen
            val reduced = reduceMotion()
            val navigation = remember(reduced, if (reduced) destination else null) {
                SeekableTransitionState(destination)
            }
            val transition = rememberTransition(navigation, label = "Series navigation")
            LaunchedEffect(destination, navigation) {
                if (!reduced) navigation.animateTo(destination)
            }
            PredictiveBackHandler(chosen != null || tab != Tab.DISCOVER || query.isNotEmpty()) { events ->
                try {
                    events.collect { event ->
                        if (!wide && chosen != null && navigation.currentState == chosen &&
                            !reduced
                        ) navigation.seekTo(event.progress, null)
                    }
                    when {
                        chosen != null -> model.select(null)
                        tab != Tab.DISCOVER -> navigate(Tab.DISCOVER)
                        else -> model.edit("")
                    }
                } catch (cancel: CancellationException) {
                    if (!reduced) scope.launch { navigation.animateTo(destination) }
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
                                val results = when (tab) {
                                    Tab.DISCOVER -> state.results
                                    Tab.SAVED -> Results.Ready(saved)
                                    Tab.HISTORY -> Results.Ready(preferences.recent)
                                }
                                val scroll = when (tab) {
                                    Tab.DISCOVER -> list
                                    Tab.SAVED -> savedList
                                    Tab.HISTORY -> historyList
                                }
                                LazyColumn(Modifier.weight(1f), scroll, contentPadding = PaddingValues(18.dp, 10.dp)) {
                                    item {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Surface(shape = RoundedCornerShape(13.dp), color = MaterialTheme.colorScheme.primary) {
                                                Icon(Icons.Default.PlayArrow, null, Modifier.size(36.dp).padding(4.dp))
                                            }
                                            Text("ani-gui", Modifier.padding(start = 10.dp).weight(1f),
                                                style = MaterialTheme.typography.headlineSmall, fontWeight = Bold)
                                            FilledTonalIconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Settings") }
                                        }
                                        Spacer(Modifier.height(16.dp))
                                        if (tab == Tab.DISCOVER) {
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
                                                item("featured") {
                                                    Spacer(Modifier.height(20.dp))
                                                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp))
                                                        .clickable { search("Frieren") }) {
                                                        Landscape(0, Modifier.matchParentSize(), true)
                                                        Column(Modifier.padding(22.dp).widthIn(max = 260.dp)) {
                                                            Surface(color = Color(0xAA211833), shape = CircleShape) {
                                                                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                                    verticalAlignment = Alignment.CenterVertically) {
                                                                    Icon(Icons.Default.Search, null, Modifier.size(16.dp), tint = Color.White)
                                                                    Spacer(Modifier.width(6.dp))
                                                                    Text("FEATURED SEARCH", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                                                }
                                                            }
                                                            Spacer(Modifier.height(40.dp))
                                                            Text("Frieren", color = Color.White, style = MaterialTheme.typography.displaySmall, fontWeight = Bold)
                                                            Text("Beyond Journey’s End", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                                        }
                                                    }
                                                }
                                                item { SectionTitle("Suggested searches") }
                                                itemsIndexed(suggestions) { i, (title, genre) ->
                                                    CatalogRow(title, genre, i + 1, Modifier, false, groupShape(i, suggestions.size), suggestion = true) {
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
                                            item {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Box(Modifier.weight(1f)) {
                                                        SectionTitle(when (tab) {
                                                            Tab.DISCOVER -> "Results (${rows.size})"
                                                            Tab.SAVED -> "Saved"
                                                            Tab.HISTORY -> "Recently opened"
                                                        })
                                                    }
                                                    if (tab == Tab.HISTORY && rows.isNotEmpty()) {
                                                        TextButton({ clearHistory = true }) { Text("Clear history") }
                                                    }
                                                }
                                                if (tab == Tab.HISTORY && !preferences.record) {
                                                    Text("History is paused in Settings.", Modifier.padding(bottom = 12.dp))
                                                }
                                            }
                                            if (rows.isEmpty()) item {
                                                Text(when (tab) {
                                                    Tab.DISCOVER -> "No matches. Try a different title."
                                                    Tab.SAVED -> "Save a series to find it here."
                                                    Tab.HISTORY -> "Open a series to see it here."
                                                })
                                                TextButton({ navigate(Tab.DISCOVER); model.edit("") }) { Text("Browse all") }
                                            }
                                            itemsIndexed(rows, key = { _, show -> show.key }) { i, show ->
                                                CatalogRow(show.title, show.metadata, show.artIndex, art(show.key),
                                                    chosen?.key == show.key, groupShape(i, rows.size),
                                                    Modifier.animateItem(fadeInSpec = effects, placementSpec = spatial, fadeOutSpec = effects),
                                                    remove = if (tab != Tab.HISTORY) null else ({
                                                        model.update { library ->
                                                            library.copy(recent = library.recent.filterNot { it.key == show.key },
                                                                positions = library.positions.filterKeys { !it.startsWith("${show.key}/") })
                                                        }
                                                    })) {
                                                    focus.clearFocus()
                                                    model.select(show)
                                                }
                                            }
                                        }
                                    }
                                }
                                val tabStyle = if (LocalDensity.current.fontScale >= 1.6f)
                                    MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
                                NavigationBar(windowInsets = WindowInsets(0)) {
                                    NavigationBarItem(tab == Tab.DISCOVER, { navigate(Tab.DISCOVER) },
                                        { Icon(Icons.Default.Search, null) }, label = { Text("Discover", style = tabStyle, maxLines = 1) })
                                    NavigationBarItem(tab == Tab.SAVED, { navigate(Tab.SAVED) },
                                        { Icon(Icons.Default.Favorite, null) }, label = { Text("Saved", style = tabStyle, maxLines = 1) })
                                    NavigationBarItem(tab == Tab.HISTORY, { navigate(Tab.HISTORY) },
                                        { Icon(androidx.compose.ui.res.painterResource(R.drawable.history), null) },
                                        label = { Text("History", style = tabStyle, maxLines = 1) })
                                }
                            }
                        }
                        val show = if (wide) chosen else screen
                        if (show != null) {
                            Box(Modifier.weight(1f)) {
                                key(show.key) {
                                    Details(show, model.episodes, preferences.positions, art(show.key), saved.any { it.key == show.key },
                                        { playerShowKey = show.key },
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
            if (clearHistory) AlertDialog(onDismissRequest = { clearHistory = false },
                title = { Text("Clear series history?") },
                text = { Text("This also clears playback progress. Your saved series will stay in Saved.") },
                confirmButton = { TextButton({
                    model.update { it.copy(recent = emptyList(), positions = emptyMap()) }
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
                            Text("Save series history", Modifier.weight(1f))
                            Switch(preferences.record, null)
                        }
                        Text("Also saves your place in each episode.", style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider(Modifier.padding(vertical = 16.dp))
                        Text("Preferred audio", fontWeight = Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(null, AudioMode.SUB, AudioMode.DUB).forEach { mode ->
                                FilterChip(preferences.audio == mode,
                                    { model.update { it.copy(audio = mode) } },
                                    label = { Text(mode?.label ?: "Auto") })
                            }
                        }
                        if (BuildConfig.DEBUG) {
                            var loading by remember { mutableStateOf(false) }
                            TextButton({ loading = !loading }) {
                                Text(if (loading) "Stop preview" else "Preview loading animation")
                                if (loading) CatalogLoading()
                            }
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
    if (reduceMotion()) {
        CircularProgressIndicator(progress = { .75f }, modifier = modifier.clearAndSetSemantics {
            contentDescription = "Loading"
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        })
    } else LoadingIndicator(modifier)
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, Modifier.padding(top = 22.dp, bottom = 12.dp).semantics { heading() },
        style = MaterialTheme.typography.headlineSmall, fontWeight = Bold)
}

@Composable
private fun CatalogRow(title: String, metadata: String, index: Int, art: Modifier,
                       selected: Boolean, shape: RoundedCornerShape, modifier: Modifier = Modifier,
                       remove: (() -> Unit)? = null, suggestion: Boolean = false, open: () -> Unit) {
    Surface(onClick = open, modifier = modifier, shape = shape,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (suggestion) 9.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Landscape(index, Modifier.size(58.dp).then(art).clip(RoundedCornerShape(15.dp)))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = Bold)
                if (metadata.isNotEmpty()) Text(metadata, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (remove != null) {
                IconButton(remove) { Icon(Icons.Default.Close, "Remove $title from history") }
            } else Icon(if (suggestion) Icons.Default.Search else Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    }
    Spacer(Modifier.height(3.dp))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Details(show: Show, episodes: Episodes, positions: Map<String, Long>, artwork: Modifier, saved: Boolean,
                    openPlayer: () -> Unit,
                    back: () -> Unit, toggle: () -> Unit) {
    val live by episodes.state.collectAsStateWithLifecycle()
    val state = live?.takeIf { it.show.key == show.key }
    val numbers = state?.numbers.orEmpty()
    val resume = positions["${show.key}/${state?.number}"] ?: 0L
    val pin = LocalConfiguration.current.screenHeightDp > 500 && LocalDensity.current.fontScale < 1.5f
    LazyColumn(contentPadding = PaddingValues(18.dp, 10.dp)) {
        item {
            Box(Modifier.fillMaxWidth().height(178.dp)) {
                Landscape(show.artIndex, Modifier.matchParentSize().then(artwork).clip(RoundedCornerShape(32.dp)))
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    FilledIconButton(back, Modifier.size(48.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xCC181524), contentColor = Color.White)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    val presses = remember { MutableInteractionSource() }
                    val pressed by presses.collectIsPressedAsState()
                    val scale by animateFloatAsState(if (pressed) .82f else 1f,
                        MaterialTheme.motionScheme.fastSpatialSpec(), label = "Save press")
                    FilledIconToggleButton(saved, { toggle() }, Modifier.size(48.dp), interactionSource = presses,
                        colors = IconButtonDefaults.filledIconToggleButtonColors(
                            containerColor = Color(0xCC181524), contentColor = Color.White,
                            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
                        Icon(if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            if (saved) "Remove from saved" else "Save series",
                            Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
                    }
                }
            }
            Text(show.title, Modifier.padding(top = 16.dp, bottom = 6.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineMedium, fontWeight = Bold)
            if (show.metadata.isNotBlank()) Text(show.metadata, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
        }
        if (state != null) {
            if (pin) stickyHeader { EpisodeOptions(state, episodes, resume, openPlayer) }
            else item { EpisodeOptions(state, episodes, resume, openPlayer) }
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
                    Text("Episode $number", Modifier.weight(1f), fontWeight = if (active) Bold else null)
                    positions["${show.key}/$number"]?.let { ms ->
                        Text(clockTime(ms), Modifier.padding(end = 10.dp).semantics {
                            contentDescription = "Resume at ${clockTime(ms)}"
                        }, style = MaterialTheme.typography.labelLarge)
                    }
                    if (active) Icon(Icons.Default.Check, null)
                }
            }
            Spacer(Modifier.height(3.dp))
        }
    }
}

internal val AudioMode.label get() = if (this == AudioMode.DUB) "Dub" else "Sub"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EpisodeOptions(state: EpisodeState, episodes: Episodes, resume: Long, play: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(vertical = 10.dp)) {
        Text(state.number?.let { "Episode $it audio" } ?: "Episodes",
            style = MaterialTheme.typography.titleMedium, fontWeight = Bold,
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
                        val tone by animateColorAsState(if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            MaterialTheme.motionScheme.fastEffectsSpec(), label = "Language tone")
                        Surface(selected = selected, onClick = { episodes.language(mode) }, Modifier.weight(1f),
                            shape = RoundedCornerShape(radius.coerceAtLeast(0.dp)),
                            color = tone, contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface) {
                            Row(Modifier.heightIn(min = 52.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                if (selected) Icon(Icons.Default.Check, null)
                                Text(mode.label, Modifier.padding(6.dp))
                            }
                        }
                    }
                }
                Button(play, enabled = state.selectedMode != null,
                    modifier = Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(min = 56.dp)) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (resume > 0) "Resume episode ${state.number} · ${clockTime(resume)}" else "Play episode ${state.number}")
                }
                Text("Episodes (${state.numbers.size})", Modifier.padding(top = 16.dp),
                    style = MaterialTheme.typography.titleMedium, fontWeight = Bold)
            }
        }
    }
}
