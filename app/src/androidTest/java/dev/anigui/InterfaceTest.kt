package dev.anigui

import android.graphics.Bitmap
import android.content.res.Configuration
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.width
import android.content.pm.ActivityInfo
import androidx.activity.compose.setContent
import androidx.activity.BackEventCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import java.io.File
import org.junit.Rule
import org.junit.Test

class InterfaceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun snapshot(name: String) {
        val image = try {
            ui.onRoot().captureToImage().asAndroidBitmap()
        } catch (_: ComposeTimeoutException) {
            ui.runOnIdle {
                val view = ui.activity.window.decorView
                Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
                    view.draw(android.graphics.Canvas(it))
                }
            }
        }
        val w = 480
        val scaled = Bitmap.createScaledBitmap(image, w, image.height * w / image.width, true)
        File(ui.activity.cacheDir, "$name.png").outputStream().use {
            scaled.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val title = "Frieren: Beyond Journey’s End"
    private val fixture = """{number:1},{number:1.5},tracks:[{track:"sub",servers:[{server:"a",streams:[{url:"https://example.org/test"}]}]}],config:{}"""
    private fun fake(watch: suspend (Selection) -> String = { fixture }) =
        SearchModel(androidx.lifecycle.SavedStateHandle(), watch) {
        when (it) {
            "Frieren" -> listOf(Show("one", 154587, title, "TV", 2023, 28))
            "Mushishi" -> listOf(Show("two", null, "Mushishi", "TV"))
            else -> emptyList()
        }
    }

    private fun searchFor(query: String) {
        ui.onNode(hasSetTextAction()).performTextReplacement(query)
        ui.onNodeWithContentDescription("Search catalog").performClick()
    }

    @Test fun liveRecommendations() {
        org.junit.Assume.assumeTrue(androidx.test.platform.app.InstrumentationRegistry
            .getArguments().getString("liveSearch") == "true")
        val model = SearchModel(androidx.lifecycle.SavedStateHandle(),
            recommendations = Miruro()::airing, lookup = Miruro()::search)
        ui.runOnUiThread { ui.activity.setContent { AniApp(model = model) } }
        waitForLabel("Featured")
        val featured = (model.featured.value as Results.Ready).shows.first()
        ui.waitUntil(25000) { ui.onAllNodesWithTag("art-${featured.key}", useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty() }
        snapshot("featured")
        ui.onNodeWithText("Featured").performClick()
        ui.onNodeWithContentDescription("Save series").assertIsDisplayed()
        check(model.selected.value?.key == featured.key && model.state.value.query.isEmpty())
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithContentDescription("Refresh recommendations").performClick()
        waitForLabel("Featured")
    }

    @Test fun playerRetryAndExit() {
        var calls = 0
        val model = fake {
            if (++calls > 1) throw java.io.IOException("Fixture unavailable")
            fixture
        }
        ui.runOnUiThread { ui.activity.setContent { AniApp(model = model, muted = true) } }
        searchFor("Frieren")
        ui.onNodeWithText(title).performClick()
        waitForLabel("Play episode 1")
        ui.onNodeWithText("Play episode 1").performScrollTo().performClick()
        waitForLabel("Retry playback")
        ui.onNodeWithText("Retry playback").performClick()
        ui.waitUntil(5000) { calls == 3 }
        ui.onNodeWithContentDescription("Back to episodes").performClick()
        ui.onNodeWithText("Sub").assertIsSelected()
        ui.onNodeWithText("Play episode 1").assertIsEnabled()
    }

    @Test fun livePlayback() {
        org.junit.Assume.assumeTrue(androidx.test.platform.app.InstrumentationRegistry
            .getArguments().getString("livePlayback") == "true")
        val model = SearchModel(androidx.lifecycle.SavedStateHandle(), lookup = Miruro()::search)
        ui.runOnUiThread { ui.activity.setContent { AniApp(model = model, muted = true) } }
        searchFor("Frieren")
        waitForLabel(title)
        ui.onNodeWithText(title).performClick()
        waitForLabel("Sub")
        ui.onNodeWithText("Dub").performClick()
        ui.onNodeWithText("Play episode 1").performScrollTo().performClick()
        fun reveal() {
            if (ui.onAllNodesWithTag("player-controls").fetchSemanticsNodes().isEmpty())
                ui.onNodeWithTag("video-frame").performTouchInput { click() }
        }
        waitForLabel("Episode 1 · Dub")
        ui.waitUntil(60000) { ui.onAllNodesWithTag("video-frame").fetchSemanticsNodes().isNotEmpty() }
        reveal()
        ui.onNodeWithContentDescription("Pause").performClick()
        val play = ui.onNodeWithContentDescription("Play").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val center = ui.onNodeWithTag("player-controls").fetchSemanticsNode().boundsInRoot.center
        check((play.center - center).getDistance() < 2f)
        ui.onNodeWithContentDescription("Volume").performClick()
        ui.onNodeWithContentDescription("Player volume").assertExists()
        ui.onNodeWithContentDescription("Volume").performClick()
        ui.onNodeWithContentDescription("Quality").performClick()
        ui.onNodeWithText("Auto · ", substring = true).performScrollTo().assertIsSelected()
        val quality = hasText("p", substring = true) and isSelectable() and
            SemanticsMatcher("resolution") {
                it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)
                    ?.any { text -> text.text.matches(Regex("[0-9]+p")) } == true
            }
        ui.onAllNodes(quality)[0].performScrollTo().performClick().assertIsSelected()
        ui.onNodeWithText("Auto").performScrollTo().performClick()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithContentDescription("Subtitles").performClick()
        ui.onNodeWithTag("player-controls").assertDoesNotExist()
        ui.onNodeWithText("Off").performScrollTo().assertIsSelected()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithContentDescription("Forward 10 seconds").performClick()
        ui.waitUntil(10000) {
            ui.onAllNodes(hasTestTag("elapsed") and hasText("0:1", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithContentDescription("Back 10 seconds").performClick()
        val overlay = ui.onNodeWithTag("player-controls")
        overlay.performTouchInput {
            down(percentOffset(.16f, .35f))
            moveTo(percentOffset(.45f, .35f), 80)
            moveTo(percentOffset(.72f, .35f), 80)
        }
        ui.onNodeWithTag("swipe-preview").assertIsDisplayed()
        overlay.performTouchInput { up() }
        ui.waitUntil(10000) {
            ui.onAllNodes(hasTestTag("elapsed") and hasText("1:", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        overlay.performTouchInput { swipe(percentOffset(.75f, .35f), percentOffset(.1f, .35f)) }
        ui.waitUntil(10000) {
            ui.onAllNodes(hasTestTag("elapsed") and hasText("0:00")).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithContentDescription("Play").performClick()
        ui.onNodeWithContentDescription("Pause").assertIsDisplayed()
        ui.onNodeWithContentDescription("Audio track").performClick()
        ui.onNodeWithText("Original audio").performClick()
        waitForLabel("Episode 1 · Sub")
        ui.waitUntil(60000) { ui.onAllNodesWithTag("video-frame").fetchSemanticsNodes().isNotEmpty() }
        val playingActivity = ui.activity
        fun rotate(request: Int, orientation: Int) {
            ui.runOnUiThread { playingActivity.requestedOrientation = request }
            ui.waitUntil(15000) {
                playingActivity.resources.configuration.orientation == orientation &&
                    ui.onAllNodesWithTag("video-frame").fetchSemanticsNodes().size == 1
            }
            reveal()
            ui.onNodeWithText("Episode 1 · Sub").assertIsDisplayed()
            ui.onNodeWithTag("video-frame").assertIsDisplayed()
            val elapsed = ui.onNodeWithTag("elapsed").fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
            ui.waitUntil(15000) {
                ui.onAllNodes(hasTestTag("elapsed") and !hasText(elapsed) and !hasText("0:00"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
        }
        rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
        rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
        reveal()
        ui.onNodeWithContentDescription("Subtitles").performClick()
        val englishTrack = ui.onAllNodes(hasText("English", substring = true) and isSelectable())
        if (englishTrack.fetchSemanticsNodes().isNotEmpty()) englishTrack[0].performScrollTo().performClick()
        ui.onNodeWithText("Off").performScrollTo().assertIsNotSelected()
        ui.onNodeWithText("Done").performClick()
        ui.waitUntil(60000) {
            ui.onAllNodesWithContentDescription("Caption visible").fetchSemanticsNodes().isNotEmpty()
        }
        reveal()
        ui.onNodeWithContentDescription("Back to episodes").performClick()
        ui.onNodeWithText("Sub").assertIsSelected()
        val resume = hasText("Resume episode 1 ·", substring = true)
        ui.waitUntil(5000) { ui.onAllNodes(resume).fetchSemanticsNodes().isNotEmpty() }
        val saved = model.preferences.value.positions.values.single()
        ui.onNode(resume).performScrollTo().performClick()
        ui.waitUntil(60000) {
            ui.onAllNodesWithTag("video-frame").fetchSemanticsNodes().isNotEmpty() &&
                ui.onAllNodes(hasTestTag("elapsed") and !hasText("0:00")).fetchSemanticsNodes().isNotEmpty()
        }
        check(saved >= 1000)
        ui.onNodeWithContentDescription("Next episode 2").performClick()
        waitForLabel("Episode 2 · Sub")
        ui.waitUntil(60000) { ui.onAllNodesWithTag("video-frame").fetchSemanticsNodes().isNotEmpty() }
        reveal()
        ui.onNodeWithContentDescription("Back to episodes").performClick()
        ui.onNodeWithContentDescription("Episode 2").assertIsSelected()
    }

    @Test fun liveSearch() {
        org.junit.Assume.assumeTrue(androidx.test.platform.app.InstrumentationRegistry
            .getArguments().getString("liveSearch") == "true")
        val model = SearchModel(androidx.lifecycle.SavedStateHandle(), lookup = Miruro()::search)
        ui.runOnUiThread { ui.activity.setContent { AniApp(model = model) } }
        ui.onNode(hasSetTextAction()).performTextInput("Frieren")
        // No IME submission here. The pause alone must trigger the live query.
        ui.waitUntil(35000) {
            ui.onAllNodes(hasText("Results (", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        snapshot("results")
        ui.onAllNodes(hasText("Beyond Journey", substring = true, ignoreCase = true))[0].performClick()
        ui.onNodeWithContentDescription("Save series").assertExists()
        ui.onNodeWithText("TV  ·  2023  ·  28 episodes").assertExists()
        waitForLabel("Dub")
        ui.onNodeWithText("Episodes (28)").assertExists()
        ui.onNodeWithText("Sub").performClick().assertIsSelected()
        ui.onNodeWithText("Dub").performClick().assertIsSelected()
        snapshot("episodes")
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        ui.onNodeWithContentDescription("Episode 2").performClick().assertIsSelected()
        waitForLabel("Dub")
        ui.onNodeWithContentDescription("Episode 2").assertIsSelected()
        ui.onNodeWithText("Dub").assertIsSelected()
        snapshot("selected")
        ui.onNodeWithContentDescription("Next page").performClick()
        ui.onNodeWithContentDescription("Episode 28").assertIsDisplayed()
    }

    private fun waitForLabel(label: String) {
        ui.waitUntil(35000) {
            ui.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun jumpAcrossLongSeries() {
        val model = fake { (1..1000).joinToString { "{number:$it}" } + fixture.substringAfter("{number:1.5}") }
        ui.runOnUiThread { ui.activity.setContent { AniApp(model = model) } }
        searchFor("Frieren")
        ui.onNodeWithText(title).performClick()
        waitForLabel("Play episode 1")
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        ui.onNodeWithContentDescription("Jump to page").performClick()
        ui.onNode(hasScrollToIndexAction() and hasAnyAncestor(isDialog())).performScrollToIndex(41)
        ui.onNodeWithText("985–1000").performClick()
        ui.onNodeWithContentDescription("Episode 1000").performScrollTo().performClick()
        waitForLabel("Play episode 1000")
        ui.onNodeWithContentDescription("Next page").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Previous page").performClick()
        ui.onNodeWithContentDescription("Episode 961").assertExists()
    }

    @Test fun retryFractionalEpisode() {
        var failed = false
        val model = fake { selection ->
            if (selection.number == "1.5" && !failed) {
                failed = true
                throw HttpFailure(503)
            }
            if (selection.number == "1") fixture.replace("sub", "dub") else fixture
        }
        ui.runOnUiThread { ui.activity.setContent { AniApp(model = model) } }
        searchFor("Frieren")
        ui.onNodeWithText(title).performClick()
        waitForLabel("Dub")
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        ui.onNodeWithContentDescription("Episode 1.5").performClick()
        waitForLabel("Retry")
        ui.onNodeWithText("Retry").performClick()
        waitForLabel("Series audio")
        ui.onNodeWithContentDescription("Episode 1.5").assertIsSelected()
        ui.onNodeWithText("Dub").assertDoesNotExist()
        ui.onNodeWithText("Sub").assertIsNotSelected().performClick().assertIsSelected()
    }


    @Test fun offlineSearchRetainsQuery() {
        var offline = true
        val model = SearchModel(androidx.lifecycle.SavedStateHandle()) {
            if (offline) throw java.net.UnknownHostException()
            listOf(Show("retry", null, title))
        }
        ui.runOnUiThread { ui.activity.setContent { AniApp(model = model) } }
        searchFor("Frieren")
        ui.onNodeWithText("Couldn’t reach the catalog. Check your connection.").assertIsDisplayed()
        ui.onNode(hasSetTextAction() and hasText("Frieren")).assertExists()
        offline = false
        ui.onNodeWithText("Retry").performClick()
        ui.onNodeWithText(title).assertIsDisplayed()
    }

    @Test fun resizeWithoutMotion() {
        val width = androidx.compose.runtime.mutableIntStateOf(390)
        val pixels = ui.activity.resources.displayMetrics.widthPixels
        val model = fake()
        ui.runOnUiThread {
            ui.activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(pixels.toFloat() / 900),
                    LocalReduceMotion provides true) {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.width(width.intValue.dp)) {
                        AniApp(model = model)
                    }
                }
            }
        }
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Preview loading animation").performClick()
        ui.onNodeWithContentDescription("Loading").assert(
            SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo,
                androidx.compose.ui.semantics.ProgressBarRangeInfo.Indeterminate))
        ui.onNodeWithText("Done").performClick()
        searchFor("Frieren")
        ui.onNodeWithText(title).performClick()
        for (dpWidth in listOf(900, 390)) {
            ui.runOnIdle { width.intValue = dpWidth }
            ui.onNodeWithContentDescription("Save series").assertIsDisplayed()
            ui.onNodeWithText("Sub").performScrollTo().assertIsSelected()
            if (dpWidth == 900) ui.waitUntil(5000) { ui.onNodeWithText("Discover").isDisplayed() }
            else ui.onNodeWithText("Discover").assertDoesNotExist()
        }
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText(title).assertIsDisplayed()
    }

    @Test fun failedRequestCanRetry() {
        var calls = 0
        val model = SearchModel(androidx.lifecycle.SavedStateHandle()) {
            if (++calls == 1) throw HttpFailure(403)
            listOf(Show("retry", null, title))
        }
        ui.runOnUiThread { ui.activity.setContent { AniApp(model = model) } }
        searchFor("Frieren")
        ui.onNodeWithText("Retry").performClick()
        ui.onNodeWithText(title).assertIsDisplayed()
    }

    @Test fun predictiveBackCancelAndCommit() {
        layout(390, 1f, true)
        searchFor("Mushishi")
        ui.onNode(hasText("Mushishi") and !hasSetTextAction()).performClick()
        ui.onNodeWithContentDescription("Save series").performClick()
        val dispatcher = ui.activity.onBackPressedDispatcher
        fun progress(value: Float) = BackEventCompat(10f, 300f, value, BackEventCompat.EDGE_LEFT)
        fun start() {
            ui.runOnIdle { dispatcher.dispatchOnBackStarted(progress(0f)) }
            ui.runOnIdle { dispatcher.dispatchOnBackProgressed(progress(.55f)) }
            ui.mainClock.advanceTimeBy(80)
        }
        start()
        snapshot("gesture")
        ui.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        ui.onNodeWithContentDescription("Remove from saved").assertIsOn()
        start()
        ui.runOnIdle { dispatcher.onBackPressed() }
        ui.onNodeWithText("Results (1)").assertIsDisplayed()
        ui.onNodeWithContentDescription("Remove from saved").assertDoesNotExist()
    }

    @Test fun loadingPreview() {
        layout(390, 1f, true)
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Preview loading animation").performClick()
        ui.onNodeWithContentDescription("Loading").assertExists()
        ui.onNodeWithText("Stop preview").performClick()
        ui.onNodeWithContentDescription("Loading").assertDoesNotExist()
    }

    @Test fun localSearchAcrossTabs() {
        val model = fake()
        val shows = listOf(Show("one", 1, title), Show("two", 2, "Mushishi"))
        ui.runOnUiThread {
            model.update { it.copy(shows = shows, recent = shows) }
            ui.activity.setContent { AniApp(model = model) }
        }
        ui.onNodeWithText("History").performClick()
        waitForLabel("Recently opened")
        snapshot("history-search")
        ui.onNode(hasSetTextAction()).performTextReplacement("MUSH")
        ui.onNodeWithText(title).assertDoesNotExist()
        ui.onNodeWithText("Mushishi").assertExists()
        ui.onNodeWithText("Saved").performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("fri")
        ui.onNodeWithText(title).assertExists()
        ui.onNodeWithText("Mushishi").assertDoesNotExist()
        ui.onNode(hasSetTextAction()).performTextReplacement("xyz")
        ui.onNodeWithText("Show all").performClick()
        ui.onNodeWithText("Mushishi").assertExists()
        ui.onNodeWithText("History").performClick()
        ui.onNodeWithText("MUSH").assertExists()
        ui.onNodeWithContentDescription("Clear search").performClick()
        ui.onNodeWithText(title).assertExists()
        check(model.state.value.query.isEmpty())
    }

    @Test fun historyOnlyTracksOpenedShows() {
        layout(390, 1f, true)
        searchFor("Frieren")
        ui.onNodeWithText("History").performClick().assertIsSelected()
        ui.onNodeWithText("Open a series to see it here.").assertIsDisplayed()
        ui.onNodeWithText("Browse all").assertIsDisplayed()
        snapshot("empty-history")
        ui.onNodeWithText("Discover").performClick()
        ui.onNodeWithText(title).performClick()
        ui.onNodeWithContentDescription("Save series").performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("History").performClick()
        ui.onNodeWithText(title).assertIsDisplayed()
        ui.onNodeWithText("Frieren").assertDoesNotExist()
        snapshot("history")
        ui.onNodeWithText(title).performClick()
        ui.onNodeWithContentDescription("Remove from saved").assertExists()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithContentDescription("Remove $title from history").performClick()
        ui.onNodeWithText("Open a series to see it here.").assertExists()
        ui.onNodeWithText("Saved").performClick()
        ui.onNodeWithText(title).performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("History").performClick()
        ui.onNodeWithText(title).assertIsDisplayed()
    }

    @Test fun historyControls() {
        layout(390, 1f, true)
        searchFor("Frieren")
        ui.onNodeWithText(title).performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("History").performClick()
        ui.onNodeWithText("Clear history").performClick()
        ui.onNodeWithText("Clear all").performClick()
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Save series history").performClick().assertIsOff()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithText("Discover").performClick()
        ui.onNodeWithText(title).performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("History").performClick()
        ui.onNodeWithText("History is paused in Settings.").assertExists()
        ui.onNodeWithText("Open a series to see it here.").assertExists()
    }

    @Test fun navigationFrames() {
        val registry = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue(ui.activity.packageName.endsWith(".benchmark"))
        layout(390, 1f, true)
        searchFor("Frieren")
        fun navigate() {
            ui.onNodeWithText(title).performClick()
            ui.onNodeWithContentDescription("Back").performClick()
            ui.waitForIdle()
        }
        repeat(2) { navigate() }
        val window = ui.activity.window
        val thread = android.os.HandlerThread("frame-metrics").apply { start() }
        val times = java.util.concurrent.ConcurrentLinkedQueue<Long>()
        val missed = java.util.concurrent.atomic.AtomicInteger()
        val listener = android.view.Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            val duration = metrics.getMetric(android.view.FrameMetrics.TOTAL_DURATION)
            if (duration > 0) {
                times.add(duration)
                if (android.os.Build.VERSION.SDK_INT >= 31 &&
                    duration > metrics.getMetric(android.view.FrameMetrics.DEADLINE)) missed.incrementAndGet()
            }
        }
        try {
            ui.runOnIdle { window.addOnFrameMetricsAvailableListener(listener, android.os.Handler(thread.looper)) }
            repeat(6) { navigate() }
        } finally {
            ui.runOnIdle { window.removeOnFrameMetricsAvailableListener(listener) }
            thread.quitSafely()
            thread.join()
        }
        val sorted = times.sorted()
        check(sorted.isNotEmpty())
        fun ms(percent: Int) = sorted[(sorted.size - 1) * percent / 100] / 1e6
        registry.sendStatus(0, android.os.Bundle().apply {
            putString("stream", "frames=${sorted.size} p50=${ms(50)} p95=${ms(95)} missed=$missed pssKiB=${android.os.Debug.getPss()}")
        })
    }

    @Test fun browseAndSave() {
        layout(390, 1f, true)
        snapshot("home")
        searchFor("Frieren")
        ui.onNodeWithText(title).performClick()
        snapshot("series")
        ui.onNodeWithContentDescription("Save series").performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Saved").performClick()
        ui.onNodeWithText(title).assertExists()
        ui.onNodeWithText("Discover").performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("zzzzz")
        ui.onNodeWithContentDescription("Search catalog").performClick()
        ui.onNodeWithText("No matches. Try a different title.").assertExists()
        ui.onNodeWithContentDescription("Clear search").performClick()
        ui.onNodeWithText("Search anime").assertExists()
    }

    private fun layout(width: Int, scale: Float, dark: Boolean) {
        val model = fake()
        val density = ui.activity.resources.displayMetrics.widthPixels.toFloat() / width
        ui.runOnUiThread {
            ui.activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                    AniApp(dark, model)
                }
            }
        }
        ui.waitForIdle()
    }

    @Test fun appearance() {
        layout(390, 1f, true)
        snapshot("dark")
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Save series history").assertExists()
        ui.onNodeWithText("Live search").assertDoesNotExist()
        ui.onNodeWithText("Search text goes to Miruro", substring = true).assertDoesNotExist()
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            ui.onNodeWithText("Dynamic color").performClick().assertIsOn()
        }
        ui.onNodeWithText("Done").performClick()
        snapshot("dynamic")
    }

    @Test fun largerType() {
        layout(320, 2f, false)
        snapshot("large")
        searchFor("Frieren")
        ui.onNodeWithText(title).performClick()
        ui.onNodeWithContentDescription("Save series").assertIsDisplayed()
        ui.onNodeWithContentDescription("Back").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        ui.onNodeWithText("Play episode 1").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }

    @Test fun seriesProgressAcrossTabs() {
        val model = fake { fixture.replace("number:1.5", "number:4") }
        val show = Show("one", 154587, title)
        ui.runOnUiThread {
            model.update { it.opened(show).checkpoint(Selection(show, "4"), 30000L, 120000L) }
            ui.activity.setContent { AniApp(model = model) }
        }
        ui.onNodeWithText("Saved").performClick()
        ui.onNodeWithText("Tap the heart on a series to save it here.").assertIsDisplayed()
        snapshot("empty-saved")
        ui.onNodeWithText("Browse all").performClick()
        ui.onNodeWithText("History").performClick()
        waitForLabel("Episode 4 · 0:30 / 2:00 · 25%")
        snapshot("watch-history")
        ui.onNodeWithText(title).performClick()
        waitForLabel("Series audio")
        ui.onNodeWithContentDescription("Episode 4").performScrollTo().assertIsSelected()
        ui.onNodeWithContentDescription("Save series").performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Saved").performClick()
        ui.onNodeWithText(title).performClick()
        ui.onNodeWithContentDescription("Episode 4").performScrollTo().assertIsSelected()
    }

    @Test fun continueBannerSelectsSavedEpisode() {
        val model = fake { fixture.replace("number:1.5", "number:4") }
        val show = Show("one", 154587, title)
        ui.runOnUiThread {
            model.update { it.opened(show).checkpoint(Selection(show, "4"), 8000L, 120000L) }
            ui.activity.setContent { AniApp(model = model) }
        }
        waitForLabel("Continue watching")
        ui.onNodeWithText("Episodes ›").performScrollTo().performClick()
        waitForLabel("Series audio")
        ui.onNodeWithContentDescription("Episode 4").performScrollTo().assertIsSelected()
    }

    @Test fun tabletResumeAndCalendar() {
        val show = Show("demo", null, "The Last Train Across the Mountains")
        val selection = androidx.compose.runtime.mutableStateOf("7")
        val density = ui.activity.resources.displayMetrics.widthPixels / 900f
        ui.runOnUiThread {
            ui.activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(density)) {
                    AniTheme(false, true) {
                        androidx.compose.foundation.layout.Column {
                            ProgrammeHero(show, "7", 552000L, {}, play = {})
                            EpisodeCalendar(EpisodeState(show, (1..24).map { it.toString() }, selection.value),
                                LibraryState(positions = mapOf("demo/7" to 552000L, "demo/8" to 230000L),
                                    watched = (1..6).map { "demo/$it" }.toSet(),
                                    durations = mapOf("demo/7" to 1440000L, "demo/8" to 1440000L))) { selection.value = it }
                        }
                    }
                }
            }
        }
        ui.onNodeWithText("Continue watching").assertIsDisplayed()
        ui.onNodeWithContentDescription("Episode 7").assertIsSelected()
        ui.onNodeWithContentDescription("Episode 8").performClick().assertIsSelected()
        ui.onNodeWithContentDescription("Episode 7").assertIsNotSelected()
        ui.onNodeWithContentDescription("Episode 24").assertIsDisplayed()
        snapshot("tablet-calendar")
    }

    @Test fun wideTabletBanner() {
        layout(1344, 1.3f, true)
        searchFor("Frieren")
        ui.onNodeWithText(title).performClick()
        ui.onNodeWithContentDescription("Back").assertIsDisplayed()
        ui.onNodeWithContentDescription("Save series").assertIsDisplayed()
        val banner = ui.onNodeWithTag("series-banner").fetchSemanticsNode().boundsInRoot
        val heading = ui.onNodeWithTag("series-title").fetchSemanticsNode().boundsInRoot
        check(banner.bottom < heading.top) { "Banner $banner overlaps title $heading" }
        snapshot("tablet-banner")
    }

    @Test fun expanded() {
        layout(900, 1f, false)
        searchFor("Frieren")
        ui.onNodeWithText(title).performClick()
        ui.onNodeWithText("Discover").assertIsDisplayed()
        ui.onNodeWithContentDescription("Save series").assertIsDisplayed()
        snapshot("wide")
    }
}
