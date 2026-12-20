package dev.anigui

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.activity.BackEventCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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

    @Test fun predictiveBackCancelAndCommit() {
        ui.onNodeWithText("Mushishi").performClick()
        ui.onNodeWithText("Dub").performClick()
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
        ui.onNodeWithText("Dub").assertIsSelected()
        start()
        ui.runOnIdle { dispatcher.onBackPressed() }
        ui.onNodeWithText("Explore").assertIsDisplayed()
        ui.onNodeWithText("Dub").assertDoesNotExist()
    }

    @Test fun loadingPreview() {
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Preview loading animation").performClick()
        ui.onNodeWithContentDescription("Loading").assertExists()
        ui.onNodeWithText("Stop preview").performClick()
        ui.onNodeWithContentDescription("Loading").assertDoesNotExist()
    }

    @Test fun browseAndSave() {
        snapshot("home")
        ui.onNodeWithText("Frieren").performClick()
        snapshot("series")
        ui.onNodeWithContentDescription("Save series").performClick()
        ui.onNodeWithText("Dub").performClick().assertIsSelected()
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        ui.onNodeWithText("Episode 2").performClick().assertIsSelected()
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        ui.onNodeWithText("Play episode 2").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Saved").performClick()
        ui.onNodeWithText("Frieren: Beyond Journey’s End").assertExists()
        ui.onNodeWithText("Discover").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("zzzzz")
        ui.onNodeWithText("No matching titles in this preview.").assertExists()
        ui.onNodeWithContentDescription("Clear search").performClick()
        ui.onNodeWithText("Frieren").assertExists()
    }

    private fun layout(width: Int, scale: Float, dark: Boolean) {
        val density = ui.activity.resources.displayMetrics.widthPixels.toFloat() / width
        ui.runOnUiThread {
            ui.activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                    AniApp(dark)
                }
            }
        }
        ui.waitForIdle()
    }

    @Test fun appearance() {
        layout(390, 1f, true)
        snapshot("dark")
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Preview mode").assertExists()
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            ui.onNodeWithText("Dynamic color").performClick().assertIsOn()
        }
        ui.onNodeWithText("Done").performClick()
        snapshot("dynamic")
    }

    @Test fun largerType() {
        layout(320, 2f, false)
        snapshot("large")
        ui.onNodeWithText("Frieren").performClick()
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        ui.onNodeWithText("Episode 1").assertIsDisplayed()
    }

    @Test fun expanded() {
        layout(900, 1f, false)
        ui.onNodeWithText("Frieren").performClick()
        ui.onNodeWithText("Discover").assertIsDisplayed()
        ui.onNodeWithText("Play episode 1").assertIsDisplayed()
        snapshot("wide")
    }
}
