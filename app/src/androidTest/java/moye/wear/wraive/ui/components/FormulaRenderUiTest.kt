package moye.wear.wraive.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Rule
import org.junit.Test

class FormulaRenderUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun screenshotsTheProjectionFormula() {
        val markdown = "b投影 = \\sft(|b|)a|a| = a·b|a|² a\n\n(θ 为 a、b 的夹角，a≠0)"
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                Box(
                    Modifier.fillMaxSize()
                        .background(Color.Black)
                        .padding(12.dp)
                ) {
                    NativeMarkdownText(markdown, Color.White)
                }
            }
        }
        compose.waitForIdle()
        Thread.sleep(800)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshot = InstrumentationRegistry.getInstrumentation()
            .uiAutomation
            .takeScreenshot()
        val directory = context.getExternalFilesDir(null) ?: context.filesDir
        File(directory, "formula-render.png").outputStream().use { output ->
            screenshot.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }
}
