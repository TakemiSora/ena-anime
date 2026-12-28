package dev.anigui

import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.foundation.*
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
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

internal fun pageGutter(width: androidx.compose.ui.unit.Dp) = if (width >= 600.dp) 32.dp else 20.dp

private enum class Tab { DISCOVER, SAVED, HISTORY }

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AniApp(dark: Boolean = isSystemInDarkTheme(), model: SearchModel, muted: Boolean = false) {
    val transfers = (LocalContext.current.applicationContext as AniApplication).downloads
    val downloads by transfers.items.collectAsStateWithLifecycle()
    val preferences by model.preferences.collectAsStateWithLifecycle()
    LaunchedEffect(preferences.downloadLimit) { transfers.setLimit(preferences.downloadLimit) }
    val dynamic = preferences.dynamic
    val launchDownloads = (LocalContext.current as? MainActivity)?.intent?.getBooleanExtra("downloads", false) == true
    var downloadsOpen by rememberSaveable { mutableStateOf(launchDownloads) }
    var offline by remember { mutableStateOf<OfflineEpisode?>(null) }
    val storageError by model.storageError.collectAsStateWithLifecycle()
    var clearHistory by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(Tab.DISCOVER) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var playerShowKey by remember { mutableStateOf<String?>(null) }
    val state by model.state.collectAsStateWithLifecycle()
    val featured by model.featured.collectAsStateWithLifecycle()
    val query = state.query
    val chosen by model.selected.collectAsStateWithLifecycle()
    val saved = preferences.shows
    var pending by remember { mutableStateOf<Selection?>(null) }
    val liveEpisode by model.episodes.state.collectAsStateWithLifecycle()
    LaunchedEffect(pending, liveEpisode, chosen) {
        val target = pending ?: return@LaunchedEffect
        val current = liveEpisode
        if (chosen?.key != target.show.key) pending = null
        else if (current?.show?.key == target.show.key && !current.loading) {
            if (current.number == target.number && current.selectedMode != null) playerShowKey = target.show.key
            pending = null
        }
    }
    val last = preferences.lastPlayed
    val resumeShow = preferences.recent.firstOrNull { it.key == last?.substringBeforeLast('/') && last in preferences.positions }
    var searchFocused by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    var savedQuery by rememberSaveable { mutableStateOf("") }
    var historyQuery by rememberSaveable { mutableStateOf("") }
    val localQuery = if (tab == Tab.HISTORY) historyQuery else savedQuery
    fun filterLibrary(text: String) {
        if (tab == Tab.HISTORY) historyQuery = text else savedQuery = text
    }
    LaunchedEffect(preferences.recent.isEmpty(), saved.isEmpty()) {
        if (preferences.recent.isEmpty()) historyQuery = ""
        if (saved.isEmpty()) savedQuery = ""
    }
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
        if (downloadsOpen) DownloadLibrary(model.episodes, preferences, { downloadsOpen = false }) { offline = it }
        offline?.let { item ->
            val selection = item.selection
            val adjacent = downloads.filter { it.source != null && it.selection.show.key == selection.show.key }
                .sortedBy { it.selection.number.toDoubleOrNull() ?: Double.MAX_VALUE }
            val numbers = adjacent.map { it.selection.number }.distinct()
            val index = numbers.indexOf(selection.number)
            PlayerScreen(selection, item.mode, model.episodes, muted,
                EpisodeState(selection.show, number = selection.number, modes = setOf(item.mode),
                    preferred = item.mode, loading = false), preferences.captionStyle,
                { style -> model.update { it.copy(captionStyle = style) } },
                preferences.positions["${selection.show.key}/${selection.number}"] ?: 0L,
                { ms, duration, ended -> model.update { it.checkpoint(selection, ms, duration, ended) } },
                numbers.getOrNull(index - 1), numbers.getOrNull(index + 1), { offline = null }, item) { number ->
                    offline = adjacent.filter { it.selection.number == number }.maxByOrNull { it.mode == item.mode }
                }
        }
        // Keep one player outside the animated compact and wide destinations.
        if (playerShowKey != null) {
            val episode by model.episodes.state.collectAsStateWithLifecycle()
            val current = episode
            val number = current?.number
            val mode = current?.preferred
            if (current == null || current.show.key != playerShowKey || current.show.key != chosen?.key) {
                LaunchedEffect(Unit) { playerShowKey = null }
            } else if (number == null || mode == null) {
                LaunchedEffect(Unit) { playerShowKey = null }
            } else {
                val selection = Selection(current.show, number)
                // Keep the active player on its original source if a download finishes mid-play.
                val copy = remember(selection, mode, current.loading) { transfers.items.value.localCopy(selection, mode) }
                PlayerScreen(selection, mode, model.episodes, muted, current,
                    preferences.captionStyle, { style -> model.update { it.copy(captionStyle = style) } },
                    preferences.positions["${current.show.key}/$number"] ?: 0L,
                    { ms, duration, ended -> model.update { it.checkpoint(selection, ms, duration, ended) } },
                    current.previousNumber, current.nextNumber, { playerShowKey = null }, copy)
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding()) {
            val wide = maxWidth >= 840.dp && LocalDensity.current.fontScale < 1.6f
            val pane = if (wide && chosen != null) (maxWidth * .4f).coerceIn(340.dp, 480.dp) else maxWidth
            val posterWidth = if (pane >= 600.dp) 144 else 110
            val posterColumns = ((pane.value - (if (pane >= 600.dp) 52 else 28)) / (posterWidth * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceIn(2, 9)
            val destination = remember(wide, chosen?.key) { if (wide) null else chosen }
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
                        if (!wide && chosen != null && navigation.currentState?.key == chosen?.key &&
                            !reduced
                        ) navigation.seekTo(event.progress, null)
                    }
                    when {
                        chosen != null -> model.select(null)
                        tab != Tab.DISCOVER && localQuery.isNotEmpty() -> filterLibrary("")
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
                            Column(if (wide && chosen != null) Modifier.width(pane) else Modifier.weight(1f)) {
                                val results = when (tab) {
                                    Tab.DISCOVER -> state.results
                                    Tab.SAVED, Tab.HISTORY -> {
                                        val library = if (tab == Tab.SAVED) saved else preferences.recent
                                        Results.Ready(remember(library, localQuery) {
                                            val term = localQuery.trim()
                                            library.filter { it.title.contains(term, ignoreCase = true) }
                                        })
                                    }
                                }
                                val scroll = when (tab) {
                                    Tab.DISCOVER -> list
                                    Tab.SAVED -> savedList
                                    Tab.HISTORY -> historyList
                                }
                                val home = tab == Tab.DISCOVER && query.isBlank()
                                val gutter = pageGutter(pane)
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                val emptyHistory = tab == Tab.HISTORY && preferences.recent.isEmpty()
                                val emptyLibrary = emptyHistory || (tab == Tab.SAVED && saved.isEmpty())
                                LazyColumn(Modifier.fillMaxSize(), scroll, contentPadding = PaddingValues(if (home) 0.dp else gutter, 10.dp)) {
                                    item {
                                        Column(Modifier.padding(horizontal = if (home) gutter else 0.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Image(
                                                androidx.compose.ui.res.painterResource(R.drawable.mark), null,
                                                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                                                    .background(androidx.compose.ui.res.colorResource(R.color.launcher_background))
                                                    .graphicsLayer { scaleX = 1.5f; scaleY = 1.5f }
                                            )
                                            Text("Ena", Modifier.padding(start = 10.dp).weight(1f),
                                                style = MaterialTheme.typography.headlineSmall, fontWeight = Bold)
                                            IconButton({ downloadsOpen = true }) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(androidx.compose.ui.res.painterResource(R.drawable.download), "Downloads")
                                                    downloads.firstOrNull { it.active }?.let { transfer ->
                                                        val pct = transfer.percent
                                                        if (pct == null) CircularProgressIndicator(Modifier.size(36.dp), strokeWidth = 2.dp)
                                                        else CircularProgressIndicator({ pct / 100f }, Modifier.size(36.dp), strokeWidth = 2.dp)
                                                    }
                                                }
                                            }
                                            IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Settings") }
                                        }
                                        Spacer(Modifier.height(16.dp))
                                        if (!emptyLibrary) {
                                            val discover = tab == Tab.DISCOVER
                                            val text = if (discover) query else localQuery
                                            val hint = when (tab) {
                                                Tab.DISCOVER -> "Search anime"
                                                Tab.SAVED -> "Search saved"
                                                Tab.HISTORY -> "Search history"
                                            }
                                            fun edit(value: String) {
                                                if (discover) model.edit(value) else filterLibrary(value)
                                            }
                                            var searching by remember { mutableStateOf(false) }
                                            val inset by animateDpAsState(if (searching) 1.dp else 0.dp,
                                                MaterialTheme.motionScheme.fastSpatialSpec(), label = "Search width")
                                            TextField(text, ::edit,
                                                Modifier.fillMaxWidth().border(inset.coerceAtLeast(0.dp), if (searching) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(14.dp)).onFocusChanged { searching = it.isFocused; searchFocused = discover && searching }, singleLine = true, shape = RoundedCornerShape(14.dp),
                                                placeholder = { Text(hint, maxLines = 1) },
                                                leadingIcon = {
                                                    if (!discover) Icon(Icons.Default.Search, null)
                                                    else IconButton({ search(query) }, enabled = query.isNotBlank()) {
                                                        Icon(Icons.Default.Search, "Search catalog")
                                                    }
                                                },
                                                trailingIcon = if (text.isEmpty()) null else ({
                                                    IconButton({ edit("") }) { Icon(Icons.Default.Close, "Clear search") }
                                                }),
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                                keyboardActions = KeyboardActions(onSearch = { if (discover) search(query) else focus.clearFocus() }),
                                                colors = TextFieldDefaults.colors(
                                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
                                        }
                                        }
                                    }
                                    when (results) {
                                        Results.Idle -> {
                                            if (query.isBlank()) {
                                                if (searchFocused && preferences.recent.isNotEmpty()) {
                                                    item { Box(Modifier.padding(horizontal = gutter)) { SectionTitle("Recently opened") } }
                                                    items(preferences.recent, key = { "recent-${it.key}" }) { show ->
                                                        CatalogRow(show, art(show.key), false, RoundedCornerShape(8.dp), Modifier.padding(horizontal = gutter), history = preferences) {
                                                            focus.clearFocus()
                                                            model.select(show)
                                                        }
                                                    }
                                                } else {
                                                if (resumeShow != null && last != null) item("resume") {
                                                    val selection = Selection(resumeShow, last.substringAfterLast('/'))
                                                    ProgrammeHero(resumeShow, selection.number, preferences.positions[last] ?: 0L,
                                                        { model.resume(selection) }, artwork = art(resumeShow.key)) {
                                                        pending = selection
                                                        model.resume(selection)
                                                    }
                                                }
                                                when (val feed = featured) {
                                                    Results.Idle -> Unit
                                                    Results.Loading -> item {
                                                        Box(Modifier.fillMaxWidth().height(212.dp), contentAlignment = Alignment.Center) {
                                                            CatalogLoading()
                                                        }
                                                    }
                                                    is Results.Failed -> item {
                                                        Text(feed.message, Modifier.padding(horizontal = gutter).padding(top = 20.dp))
                                                        TextButton(model::refresh, Modifier.padding(horizontal = gutter)) { Text("Retry") }
                                                    }
                                                    is Results.Ready -> {
                                                        val hero = feed.shows.firstOrNull().takeIf { resumeShow == null }
                                                        val rows = feed.shows.filterNot { it.key == (hero ?: resumeShow)?.key }
                                                        if (hero != null) item("featured") {
                                                            ProgrammeHero(hero, null, 0L, { model.select(hero) }, art(hero.key), {})
                                                        }
                                                        item {
                                                            Row(Modifier.fillMaxWidth().padding(horizontal = gutter), verticalAlignment = Alignment.CenterVertically) {
                                                                Box(Modifier.weight(1f)) { SectionTitle("Airing now") }
                                                                IconButton(model::refresh) { Icon(Icons.Default.Refresh, "Refresh recommendations") }
                                                            }
                                                        }
                                                        items(rows.chunked(posterColumns)) { row ->
                                                            PosterRow(row, posterColumns, gutter, { art(it) }, model::select)
                                                        }
                                                    }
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
                                            if (!emptyLibrary) item {
                                                Row(Modifier.padding(top = 12.dp, bottom = 4.dp).heightIn(min = 48.dp),
                                                    verticalAlignment = Alignment.CenterVertically) {
                                                    Box(Modifier.weight(1f)) {
                                                        SectionTitle(when (tab) {
                                                            Tab.DISCOVER -> "Results (${rows.size})"
                                                            Tab.SAVED -> "Saved"
                                                            Tab.HISTORY -> "Recently opened"
                                                        }, inset = false)
                                                    }
                                                    if (tab == Tab.HISTORY && localQuery.isBlank()) {
                                                        TextButton({ clearHistory = true }) { Text("Clear history") }
                                                    }
                                                }
                                                if (tab == Tab.HISTORY && !preferences.record) {
                                                    Text("History is paused in Settings.", Modifier.padding(bottom = 12.dp))
                                                }
                                            }
                                            if (rows.isEmpty() && !emptyLibrary) item {
                                                Text("No matches. Try a different title.")
                                                if (tab == Tab.DISCOVER) {
                                                    TextButton({ navigate(Tab.DISCOVER); model.edit("") }) { Text("Browse all") }
                                                } else TextButton({ filterLibrary("") }) { Text("Show all") }
                                            }
                                            itemsIndexed(rows, key = { _, show -> show.key }) { i, show ->
                                                CatalogRow(show, art(show.key),
                                                    chosen?.key == show.key, groupShape(i, rows.size),
                                                    Modifier.animateItem(fadeInSpec = effects, placementSpec = spatial, fadeOutSpec = effects),
                                                    history = preferences.takeIf { tab == Tab.HISTORY },
                                                    remove = if (tab != Tab.HISTORY) null else ({
                                                        model.update { library ->
                                                            library.copy(recent = library.recent.filterNot { it.key == show.key },
                                                                lastEpisodes = library.lastEpisodes - show.key,
                                                                watched = library.watched.filterNot { it.startsWith("${show.key}/") }.toSet(),
                                                                durations = library.durations.filterKeys { !it.startsWith("${show.key}/") },
                                                                lastPlayed = library.lastPlayed?.takeUnless { it.startsWith("${show.key}/") },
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
                                if (emptyLibrary) {
                                    Column(Modifier.align(Alignment.Center).padding(horizontal = gutter, vertical = 72.dp)
                                        .verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                                        val icon = Modifier.size(40.dp)
                                        val tint = MaterialTheme.colorScheme.primary
                                        if (emptyHistory) {
                                            Icon(androidx.compose.ui.res.painterResource(R.drawable.history), null, icon, tint)
                                            if (!preferences.record) Text("History is paused in Settings.", Modifier.padding(top = 12.dp))
                                        } else Icon(Icons.Default.FavoriteBorder, null, icon, tint)
                                        Text(if (emptyHistory) "Open a series to see it here." else "Tap the heart on a series to save it here.",
                                            Modifier.padding(vertical = 16.dp),
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                        Button({ navigate(Tab.DISCOVER); model.edit("") }, shape = MaterialTheme.shapes.medium) {
                                            Text("Browse all")
                                        }
                                    }
                                }
                                }
                                val tabStyle = if (LocalDensity.current.fontScale >= 1.6f)
                                    MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
                                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .1f))
                                Row(Modifier.fillMaxWidth().selectableGroup()) {
                                    Tab.entries.forEach { entry ->
                                        val active = tab == entry
                                        val label = entry.name.lowercase().replaceFirstChar { it.uppercase() }
                                        val line by animateFloatAsState(if (active) 1f else 0f, label = "Destination")
                                        Column(Modifier.weight(1f).selectable(active, role = Role.Tab) { navigate(entry) }
                                            .heightIn(min = 60.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center) {
                                            Text(label, style = tabStyle, fontWeight = if (active) Bold else null,
                                                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(Modifier.padding(top = 5.dp).width(24.dp * line.coerceIn(0f, 1f))
                                                .height(2.dp).background(MaterialTheme.colorScheme.primary))
                                        }
                                    }
                                }
                            }
                        }
                        val show = if (wide || (screen != null && screen.key == chosen?.key)) chosen else screen
                        if (show != null) {
                            if (wide) VerticalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .1f))
                            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                key(show.key) {
                                    val reveal = remember { androidx.compose.animation.core.Animatable(
                                        if (wide && !reduced) 0f else 1f) }
                                    LaunchedEffect(show.key) { reveal.animateTo(1f, effects) }
                                    Box(Modifier.widthIn(max = 860.dp).graphicsLayer {
                                        alpha = reveal.value
                                        translationX = 24.dp.toPx() * (1f - reveal.value)
                                    }) {
                                    Details(show, model.episodes, preferences, art(show.key), saved.any { it.key == show.key },
                                        { playerShowKey = show.key }, { downloadsOpen = true },
                                        { model.select(null) }, { model.toggle(show) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (storageError) AlertDialog(onDismissRequest = { model.storageError.value = false },
                title = { Text("Storage unavailable") },
                text = { Text("Your changes may not be saved. Check device storage and reopen Ena.") },
                confirmButton = { TextButton({ model.storageError.value = false }) { Text("OK") } })
            if (clearHistory) AlertDialog(onDismissRequest = { clearHistory = false },
                title = { Text("Clear series history?") },
                text = { Text("This also clears playback progress. Your saved series will stay in Saved.") },
                confirmButton = { TextButton({
                    model.update { it.copy(recent = emptyList(), positions = emptyMap(), durations = emptyMap(), watched = emptySet(), lastEpisodes = emptyMap(), lastPlayed = null) }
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
                        HorizontalDivider(Modifier.padding(vertical = 16.dp))
                        var limit by remember(preferences.downloadLimit) { mutableIntStateOf(preferences.downloadLimit) }
                        Text("Simultaneous downloads · $limit", fontWeight = Bold)
                        Slider(limit.toFloat(), { limit = kotlin.math.round(it).toInt() },
                            Modifier.semantics { contentDescription = "Simultaneous downloads" },
                            valueRange = 1f..10f, steps = 8,
                            onValueChangeFinished = { val count = limit; model.update { it.copy(downloadLimit = count) } })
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
private fun SectionTitle(title: String, inset: Boolean = true) {
    val modifier = if (inset) Modifier.padding(top = 22.dp, bottom = 12.dp) else Modifier
    Text(title, modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineSmall, fontWeight = Bold)
}

@Composable
private fun CatalogRow(show: Show, art: Modifier,
                       selected: Boolean, shape: RoundedCornerShape, modifier: Modifier = Modifier,
                       history: LibraryState? = null, remove: (() -> Unit)? = null, open: () -> Unit) {
    val title = show.title
    val metadata = show.metadata
    Surface(onClick = open, modifier = modifier, shape = shape,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent) {
        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(show, Modifier.size(60.dp, 90.dp).then(art).clip(RoundedCornerShape(8.dp)))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = Bold)
                if (metadata.isNotEmpty()) Text(metadata, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                history?.lastEpisode(show.key)?.let { number ->
                    val id = "${show.key}/$number"
                    val position = history.positions[id]
                    val duration = history.durations[id]
                    val detail = when {
                        id in history.watched -> "Watched · 100%"
                        position == null -> null
                        duration != null && duration > 0 -> {
                            val percent = (100L * position / duration).coerceIn(0, 99)
                            "${clockTime(position)} / ${clockTime(duration)} · $percent%"
                        }
                        else -> clockTime(position)
                    }
                    Text(listOfNotNull("Episode $number", detail).joinToString(" · "),
                        Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (remove != null) {
                IconButton(remove) { Icon(Icons.Default.Close, "Remove $title from history") }
            } else Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    }
    Spacer(Modifier.height(3.dp))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Details(show: Show, episodes: Episodes, history: LibraryState, artwork: Modifier, saved: Boolean,
                    openPlayer: () -> Unit, openDownloads: () -> Unit,
                    back: () -> Unit, toggle: () -> Unit) {
    val live by episodes.state.collectAsStateWithLifecycle()
    val state = live?.takeIf { it.show.key == show.key }
    val numbers = state?.numbers.orEmpty()
    val resume = history.positions["${show.key}/${state?.number}"] ?: 0L
    val pin = LocalConfiguration.current.screenHeightDp > 500 && LocalDensity.current.fontScale < 1.5f
    BoxWithConstraints {
    LazyColumn(contentPadding = PaddingValues(pageGutter(maxWidth), 10.dp)) {
        item {
            SeriesBanner {
                Artwork(show, Modifier.matchParentSize().then(artwork).clip(RoundedCornerShape(20.dp)), wide = true)
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    FilledIconButton(back, Modifier.size(48.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xCC181524), contentColor = Color.White)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    val fill by animateFloatAsState(if (saved) 1f else 0f, tween(160), label = "Save fill")
                    FilledIconToggleButton(saved, { toggle() }, Modifier.size(48.dp),
                        colors = IconButtonDefaults.filledIconToggleButtonColors(
                            containerColor = Color(0xCC181524), contentColor = Color.White,
                            checkedContainerColor = Color(0xCC181524), checkedContentColor = Color.White)) {
                        Box {
                            Icon(Icons.Default.FavoriteBorder, if (saved) "Remove from saved" else "Save series")
                            Icon(Icons.Default.Favorite, null, Modifier.drawWithContent {
                                clipRect(top = size.height * (1f - fill)) { this@drawWithContent.drawContent() }
                            })
                        }
                    }
                }
            }
            Text(show.title, Modifier.padding(top = 16.dp, bottom = 6.dp).testTag("series-title").semantics { heading() },
                style = MaterialTheme.typography.headlineMedium, fontWeight = Bold)
            if (show.metadata.isNotBlank()) Text(show.metadata, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
        }
        if (state != null) {
            if (pin) stickyHeader { EpisodeOptions(state, episodes, resume, openPlayer, openDownloads) }
            else item { EpisodeOptions(state, episodes, resume, openPlayer, openDownloads) }
        }
        if (state != null && numbers.isNotEmpty()) item {
            EpisodeCalendar(state, history, episodes::choose)
        }
    }
    }
}

private const val PAGE_SIZE = 24

@Composable
internal fun EpisodeCalendar(state: EpisodeState, history: LibraryState, choose: (String) -> Unit) {
    val files by (LocalContext.current.applicationContext as AniApplication).downloads.items.collectAsStateWithLifecycle()
    val downloaded = remember(files, state.show.key) {
        files.filter { it.source != null && it.selection.show.key == state.show.key }.map { it.selection.number }.toSet()
    }
    val pages = remember(state.numbers) { state.numbers.chunked(PAGE_SIZE) }
    val selectedPage = state.numbers.indexOf(state.number).coerceAtLeast(0) / PAGE_SIZE
    var page by rememberSaveable(state.show.key, selectedPage) { mutableIntStateOf(selectedPage) }
    var picker by remember { mutableStateOf(false) }
    fun range(index: Int) = pages[index].let { if (it.size == 1) it.first() else "${it.first()}–${it.last()}" }
    if (picker) AlertDialog(onDismissRequest = { picker = false },
        title = { Text("Jump to episodes") },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp), state = rememberLazyListState(page)) {
                items(pages.size) { i ->
                    Surface(selected = page == i, onClick = { page = i; picker = false },
                        shape = RoundedCornerShape(16.dp),
                        color = if (i == page) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(range(i), Modifier.weight(1f))
                            if (i == page) Icon(Icons.Default.Check, null)
                        }
                    }
                }
            }
        }, confirmButton = { TextButton({ picker = false }) { Text("Cancel") } })
    Column(Modifier.testTag("episode-calendar"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (pages.size > 1) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ page-- }, enabled = page > 0) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous page")
            }
            FilledTonalButton({ picker = true }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(range(page))
                Icon(Icons.Default.ArrowDropDown, "Jump to page")
            }
            IconButton({ page++ }, enabled = page < pages.lastIndex) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next page")
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val room = (maxWidth.value + 6) / LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = if (room >= 544) 8 else (room / 54).toInt().coerceIn(2, 6)
            val reduced = reduceMotion()
            AnimatedContent(pages[page], transitionSpec = {
                val shift = if (reduced) 0 else if (pages.indexOf(targetState) > pages.indexOf(initialState)) 1 else -1
                (fadeIn(tween(if (reduced) 0 else 190)) + slideInHorizontally(tween(190)) { it * shift / columns }) togetherWith
                    (fadeOut(tween(if (reduced) 0 else 160)) + slideOutHorizontally(tween(190)) { -it * shift / columns })
            }, label = "Episode page") { numbers ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                numbers.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { number ->
                            val active = state.number == number
                            val id = "${state.show.key}/$number"
                            val saved = history.positions[id]
                            val total = history.durations[id] ?: 0L
                            val watched = id in history.watched
                            val stretch by animateFloatAsState(if (active) 1f else 0f,
                                if (reduced) snap() else spring(dampingRatio = .65f, stiffness = 420f),
                                label = "Episode selection")
                            val tone by animateColorAsState(
                                when {
                                    active -> MaterialTheme.colorScheme.primary
                                    watched -> MaterialTheme.colorScheme.surfaceContainerLow
                                    else -> MaterialTheme.colorScheme.surfaceContainer
                                },
                                tween(if (reduced) 0 else 160), label = "Episode tile")
                            Surface(selected = active, onClick = { choose(number) },
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp).semantics {
                                    contentDescription = "Episode $number"
                                    val info = listOfNotNull("Watched".takeIf { watched }, saved?.let { "Resume at ${clockTime(it)}" },
                                        "Downloaded".takeIf { number in downloaded })
                                    if (info.isNotEmpty()) stateDescription = info.joinToString(", ")
                                },
                                shape = RoundedCornerShape(8.dp + 9.dp * stretch.coerceIn(0f, 1.1f)),
                                color = tone, contentColor = when {
                                    active -> MaterialTheme.colorScheme.onPrimary
                                    watched -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .8f)
                                    else -> MaterialTheme.colorScheme.onSurface
                                }) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(number, style = MaterialTheme.typography.labelLarge, fontWeight = Bold)
                                    if (number in downloaded) Icon(androidx.compose.ui.res.painterResource(R.drawable.download),
                                        null, Modifier.align(Alignment.TopEnd).padding(2.dp).size(12.dp))
                                    if (watched) Icon(Icons.Default.Check, null,
                                        Modifier.align(Alignment.TopStart).padding(3.dp).size(13.dp))
                                    if (saved != null) {
                                        val ink = if (active) LocalContentColor.current else MaterialTheme.colorScheme.primary
                                        val mark = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)
                                        if (total > 0) {
                                            val fraction by animateFloatAsState((saved.toFloat() / total).coerceIn(0f, 1f),
                                                if (reduced) snap() else tween(240), label = "Watch progress")
                                            Box(mark.fillMaxWidth(.74f).height(4.dp).clip(CircleShape)
                                                .background(ink.copy(alpha = .22f))) {
                                                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(ink, CircleShape))
                                            }
                                        } else Icon(Icons.Default.PlayArrow, null, mark.size(11.dp), tint = ink)
                                    }
                                }
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            }
        }
    }
}

internal val AudioMode.label get() = if (this == AudioMode.DUB) "Dub" else "Sub"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EpisodeOptions(state: EpisodeState, episodes: Episodes, resume: Long, play: () -> Unit, openDownloads: () -> Unit) {
    val optionHeight = (166 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(vertical = 10.dp)) {
        Text("Series audio",
            style = MaterialTheme.typography.titleMedium, fontWeight = Bold,
            modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().heightIn(min = optionHeight), contentAlignment = Alignment.Center) {
            when {
                state.loading -> Row(
                    Modifier.fillMaxWidth().testTag("episode-checking"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    CatalogLoading()
                    Text(if (state.number == null) "Loading episodes…" else "Checking languages…",
                        Modifier.padding(start = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
                }
                state.error != null -> Column(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(state.error, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    TextButton(episodes::retry) { Text("Retry") }
                }
                else -> Column(Modifier.fillMaxWidth()) {
                if (state.selectedMode == null) {
                    Text("${state.preferred?.label} unavailable for this episode. Choose another language.",
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(bottom = 8.dp))
                }
                SeriesAudio(state.modes, state.selectedMode, episodes::language)
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(play, enabled = state.selectedMode != null, shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (resume > 0) "Resume episode ${state.number} · ${clockTime(resume)}" else "Play episode ${state.number}")
                }
                DownloadButton(state, episodes, openDownloads)
                }
                Text("Available episodes (${state.numbers.size})", Modifier.padding(top = 16.dp),
                    style = MaterialTheme.typography.titleMedium, fontWeight = Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SeriesAudio(modes: Set<AudioMode>, choice: AudioMode?, select: (AudioMode) -> Unit) {
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AudioMode.entries.filter { it in modes }.forEach { mode ->
            val selected = choice == mode
            val radius by animateDpAsState(if (selected) 14.dp else 8.dp,
                MaterialTheme.motionScheme.fastSpatialSpec(), label = "Language corners")
            val tone by animateColorAsState(if (selected) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainer,
                MaterialTheme.motionScheme.fastEffectsSpec(), label = "Language tone")
            Surface(selected = selected, onClick = { select(mode) }, Modifier.weight(1f),
                shape = RoundedCornerShape(radius.coerceAtLeast(0.dp)),
                color = tone, contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface) {
                Row(Modifier.heightIn(min = 52.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    if (selected) Icon(Icons.Default.Check, null)
                    Text(mode.label, Modifier.padding(6.dp))
                }
            }
        }
    }
}
