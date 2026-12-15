package moye.wear.wraive.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

/** Use the popup's own Compose root; the activity underneath is a separate coordinate space. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h240dp-round-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FormulaViewerLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-mdpi")
    fun round192DarkLoadsAndKeepsAllFourControlsInsideTheDisplay() {
        assertRoundViewer(sizeDp = 192, themeMode = "dark")
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-mdpi")
    fun round192LightLoadsAndKeepsAllFourControlsInsideTheDisplay() {
        assertRoundViewer(sizeDp = 192, themeMode = "light")
    }

    @Test
    fun round240DarkLoadsAndKeepsAllFourControlsInsideTheDisplay() {
        assertRoundViewer(sizeDp = 240, themeMode = "dark")
    }

    @Test
    fun round240LightLoadsAndKeepsAllFourControlsInsideTheDisplay() {
        assertRoundViewer(sizeDp = 240, themeMode = "light")
    }

    private fun assertRoundViewer(sizeDp: Int, themeMode: String) {
        compose.runOnIdle {
            assertTrue("This regression must run with a circular display", compose.activity.resources.configuration.isScreenRound)
        }
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = themeMode) {
                FormulaViewer(
                    formula = FormulaPreview(
                        source = """\operatorname{proj}_{\mathbf b}\mathbf a=\frac{\mathbf a\cdot\mathbf b}{\lVert\mathbf b\rVert^{2}}\,\mathbf b""",
                        textSizePx = 24f,
                        // Deliberately use the opposite ink on each palette. The viewer must
                        // select readable fallback ink, not blindly reuse a message bubble's ink.
                        color = if (themeMode == "dark") android.graphics.Color.BLACK else android.graphics.Color.WHITE
                    ),
                    onDismiss = {}
                )
            }
        }
        compose.onNodeWithTag("formula-viewer").assertIsDisplayed()
        compose.waitUntil(20_000) {
            compose.onNodeWithTag("formula-viewer-canvas").fetchSemanticsNode()
                .config[SemanticsProperties.StateDescription] == "100%"
        }
        compose.waitForIdle()
        compose.onNodeWithText("公式加载失败").assertDoesNotExist()
        compose.onNodeWithText("正在加载公式…").assertDoesNotExist()
        compose.onNodeWithTag("formula-zoom-in").assertIsEnabled()
        compose.onNodeWithTag("formula-reset").assertIsEnabled()
        compose.onNodeWithTag("formula-close").assertIsEnabled()
        compose.onNodeWithTag("formula-zoom-out").assertIsNotEnabled()
        compose.onNodeWithTag("formula-viewer-canvas").performTouchInput { click(center) }
        compose.onNodeWithTag("formula-viewer").assertIsDisplayed()

        // Save before strict geometry assertions so a layout regression still leaves evidence.
        saveDialogScreenshot("formula-viewer-round-$sizeDp-$themeMode.png")

        val popupRoot = compose.onNode(
            isRoot() and hasAnyDescendant(hasTestTag("formula-viewer")),
            useUnmergedTree = true
        ).fetchSemanticsNode()
        val rootBounds = popupRoot.boundsInRoot
        val viewerBounds = compose.onNodeWithTag("formula-viewer").fetchSemanticsNode().boundsInRoot
        val canvasBounds = compose.onNodeWithTag("formula-viewer-canvas").fetchSemanticsNode().boundsInRoot
        val density = compose.activity.resources.displayMetrics.density
        val expectedSize = sizeDp * density
        assertEquals("The popup must retain the round display's width", expectedSize, rootBounds.width, PIXEL_TOLERANCE)
        assertEquals("The popup must retain the round display's height", expectedSize, rootBounds.height, PIXEL_TOLERANCE)
        assertSameBounds("The viewer must fill its own popup root", rootBounds, viewerBounds)
        assertSameBounds("The gesture canvas must fill the viewer", viewerBounds, canvasBounds)

        val center = rootBounds.center
        val radius = minOf(rootBounds.width, rootBounds.height) / 2f
        CONTROL_TAGS.forEach { tag ->
            val node = compose.onNodeWithTag(tag)
            node.assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertEquals("$tag must shrink to 80% of 44dp", 35.2f * density, bounds.width, PIXEL_TOLERANCE)
            assertEquals("$tag must shrink to 80% of 44dp", 35.2f * density, bounds.height, PIXEL_TOLERANCE)
            listOf(bounds.topLeft, bounds.topRight, bounds.bottomLeft, bounds.bottomRight).forEach { corner ->
                assertTrue(
                    "$tag bounds escape the circular dialog: bounds=$bounds, root=$rootBounds, corner=$corner, radius=$radius",
                    (corner - center).getDistance() <= radius + PIXEL_TOLERANCE
                )
            }
        }
        val bottom = listOf("formula-zoom-out", "formula-reset", "formula-zoom-in")
            .map { compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
        bottom.zipWithNext().forEach { (left, right) ->
            assertTrue("Circular controls must have a visible gap and non-overlapping hit areas", right.left - left.right >= 12f * density)
        }
    }

    private fun assertSameBounds(message: String, expected: Rect, actual: Rect) {
        assertEquals("$message (left)", expected.left, actual.left, PIXEL_TOLERANCE)
        assertEquals("$message (top)", expected.top, actual.top, PIXEL_TOLERANCE)
        assertEquals("$message (right)", expected.right, actual.right, PIXEL_TOLERANCE)
        assertEquals("$message (bottom)", expected.bottom, actual.bottom, PIXEL_TOLERANCE)
    }

    private fun saveDialogScreenshot(name: String) {
        compose.runOnIdle {
            val dialog = requireNotNull(ShadowDialog.getLatestDialog()) { "Formula viewer must own a Dialog window" }
            assertTrue("The screenshot must come from the showing popup", dialog.isShowing)
            val decor = requireNotNull(dialog.window).decorView
            assertTrue("The popup decor must be measured", decor.width > 0 && decor.height > 0)
            val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            try {
                decor.draw(Canvas(bitmap))
                val output = File("build/reports/formula-viewer-layout").apply { mkdirs() }
                File(output, name).outputStream().use { stream ->
                    assertTrue("The dialog screenshot must encode as PNG", bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    private companion object {
        const val PIXEL_TOLERANCE = 1f
        val CONTROL_TAGS = listOf("formula-close", "formula-zoom-in", "formula-zoom-out", "formula-reset")
    }
}
