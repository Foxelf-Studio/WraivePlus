package moye.wear.wraive.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Stop
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Checks the production button's icon against its own container, not the whole row. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h300dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MinimalInputButtonsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val labels = listOf("语音输入", "拍照", "相册", "附件")
    private val icons = listOf(
        Icons.Default.Mic,
        Icons.Default.PhotoCamera,
        Icons.Default.AddPhotoAlternate,
        Icons.Default.AttachFile
    )

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-mdpi")
    fun recordingShowsSecondsToTheRightOfStop() {
        var stops = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ComposerIconButton(
                        ComposerAction(Icons.Default.Stop, "停止并转写", true, recordedSeconds = 123) { stops++ },
                        Modifier.weight(1f).testTag("voice")
                    )
                    ComposerIconButton(ComposerAction(Icons.Default.Mic, "语音输入", true) {}, Modifier.weight(1f))
                }
            }
        }
        val button = compose.onNodeWithTag("voice").fetchSemanticsNode().boundsInRoot
        val icon = compose.onNodeWithContentDescription("停止并转写", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val timer = compose.onNodeWithText("123s", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(timer.left > icon.right && timer.right <= button.right)
        assertEquals(timer.center.y, icon.center.y, 1f)
        compose.onNodeWithTag("voice").performClick()
        assertEquals(1, stops)
    }

    @Test
    fun allFourEnabledIconsAreCenteredAndKeepTheirActions() {
        val clicks = IntArray(labels.size)
        compose.setContent {
            Buttons(enabled = true, direction = LayoutDirection.Ltr) { clicks[it]++ }
        }
        assertIconsCentered()
        compose.runOnIdle {
            val root = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            val output = File("build/reports/chat-controls").apply { mkdirs() }
            File(output, "minimal-buttons.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        labels.indices.forEach { index ->
            compose.onNodeWithTag("minimal-button-$index").assertIsEnabled().performClick()
        }
        compose.runOnIdle {
            labels.indices.forEach { assertEquals("Each icon must retain its action", 1, clicks[it]) }
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h900dp-mdpi")
    fun widePhoneButtonsAlsoKeepIconsCentered() {
        compose.setContent { Buttons(enabled = true, direction = LayoutDirection.Ltr) {} }
        assertIconsCentered()
    }

    @Test
    fun disabledIconsAreStillCenteredInRightToLeftLayout() {
        compose.setContent {
            Buttons(enabled = false, direction = LayoutDirection.Rtl) {}
        }
        assertIconsCentered()
        labels.indices.forEach { index ->
            compose.onNodeWithTag("minimal-button-$index").assertIsNotEnabled()
        }
    }

    @Composable
    private fun Buttons(enabled: Boolean, direction: LayoutDirection, onClick: (Int) -> Unit) {
        WraiveTheme(dynamicColor = false, localeTag = "zh") {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    labels.indices.chunked(2).forEach { indices ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            indices.forEach { index ->
                                ComposerIconButton(
                                    action = ComposerAction(icons[index], labels[index], enabled) { onClick(index) },
                                    modifier = Modifier.weight(1f).testTag("minimal-button-$index")
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun assertIconsCentered() {
        compose.waitForIdle()
        labels.forEachIndexed { index, label ->
            val button = compose.onNodeWithTag("minimal-button-$index")
                .fetchSemanticsNode().boundsInRoot
            // Read the real Icon child, since the merged button inherits its description.
            val icon = compose.onNodeWithContentDescription(label, useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            assertTrue("The icon must be narrower than its button ($label)", icon.width < button.width)
            assertTrue("The icon must fit vertically inside its button ($label)", icon.height < button.height)
            assertEquals("Icon must be horizontally centered in its own button ($label)", button.center.x, icon.center.x, 1f)
            assertEquals("Icon must be vertically centered in its own button ($label)", button.center.y, icon.center.y, 1f)
        }
    }
}
