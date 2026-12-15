package moye.wear.wraive.ui.components

import android.graphics.Bitmap
import android.text.Spanned
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.noties.markwon.ext.latex.JLatexAsyncDrawableSpan
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Exercises the actual production Compose/AndroidView renderer on a phone emulator. */
class PhoneFormulaRegressionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun projectionSummaryWithDelimitersCompletesEveryNativeDrawable() = renderSummary(slashDelimiters = false)

    @Test
    fun projectionSummaryWithSlashDelimitersCompletesEveryNativeDrawable() = renderSummary(slashDelimiters = true)

    private fun renderSummary(slashDelimiters: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val fixture = instrumentation.context.assets.open("phone-projection-summary.txt").bufferedReader().use { it.readText() }
        var opening = true
        val source = if (slashDelimiters) fixture.lineSequence().joinToString("\n") { line ->
            if (line.trim() == "${'$'}${'$'}") {
                (if (opening) "\\[" else "\\]").also { opening = !opening }
            } else line
        } else fixture
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                Column(Modifier.fillMaxSize().background(Color(0xFF242832))
                    .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 32.dp)) {
                    MarkdownMessageText(source, Color.White)
                }
            }
        }
        compose.waitUntil(30_000) {
            val spans = textViews(compose.activity.window.decorView).flatMap(::formulas)
            spans.size == 7 && spans.all { it.drawable.hasResult() }
        }
        compose.runOnIdle {
            val views = textViews(compose.activity.window.decorView)
            assertEquals(7, views.sumOf { formulas(it).size })
            views.forEach { view ->
                val text = view.text as? Spanned ?: return@forEach
                formulas(view).forEach { span ->
                    assertTrue("Formula failed: ${span.drawable.destination}", span.drawable.hasResult())
                    val start = text.getSpanStart(span)
                    val left = view.layout.getPrimaryHorizontal(start)
                    assertTrue("Formula overflows phone viewport: ${span.drawable.destination}, left=$left, bounds=${span.drawable.bounds}",
                        left + span.drawable.bounds.width() <= view.width - view.compoundPaddingLeft - view.compoundPaddingRight + 1)
                }
            }
        }
        instrumentation.waitForIdleSync()
        val image = instrumentation.uiAutomation.takeScreenshot()
        val name = if (slashDelimiters) "phone-projection-slash-delimited.png" else "phone-projection-delimited.png"
        File(instrumentation.targetContext.getExternalFilesDir(null), name).outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun formulas(view: TextView): List<JLatexAsyncDrawableSpan> {
        val text = view.text as? Spanned ?: return emptyList()
        return text.getSpans(0, text.length, JLatexAsyncDrawableSpan::class.java).toList()
    }

    private fun textViews(view: View): List<TextView> = buildList {
        if (view is TextView) add(view)
        if (view is ViewGroup) repeat(view.childCount) { addAll(textViews(view.getChildAt(it))) }
    }
}
