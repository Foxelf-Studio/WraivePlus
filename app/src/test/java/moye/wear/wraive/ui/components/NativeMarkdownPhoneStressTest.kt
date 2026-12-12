package moye.wear.wraive.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.text.Spanned
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import io.noties.markwon.ext.latex.JLatexAsyncDrawableSpan
import io.noties.markwon.image.AsyncDrawableScheduler
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Exercises the production MarkdownMessageText/AndroidView/table path under simultaneous
 * message composition. A failed JLatexMath async load leaves Markwon's replacement span
 * drawing its TeX source as ordinary text, so only checking TextView.text would be a false
 * positive: the source is normally retained inside a successful replacement span as well.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w393dp-h873dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NativeMarkdownPhoneStressTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val bareComponent = "\\operatorname{comp}_{\\mathbf b}\\mathbf a"
    private val denseFormula =
        "\\mathrm{comp}_{\\mathbf b}\\mathbf a = " +
            "\\frac{\\vec a\\cdot\\vec b}{|\\vec b|} = \\lVert\\vec a\\rVert\\cos\\theta"

    @Test(timeout = 60_000)
    fun highDensityPhoneSettlesTwentyFiveConcurrentFormulaMessagesAndTableCells() =
        renderStress("phone-393-xxhdpi", expectedDpi = 480)

    @Test(timeout = 60_000)
    @Config(qualifiers = "w240dp-h240dp-mdpi")
    fun sameConcurrentReplyStillRendersOnTheWatchProfile() =
        renderStress("watch-240-mdpi", expectedDpi = 160)

    private fun renderStress(name: String, expectedDpi: Int) {
        val messageCount = 25
        // Keep the table small: this exercises table-cell inline rendering without making
        // the test spend its time measuring dozens of tall rows rather than rendering math.
        val table = buildString {
            appendLine("| 量 | 表达式 |")
            appendLine("|---|---|")
            appendLine("| 分量 | ${'$'}$denseFormula${'$'} |")
            appendLine("| 夹角 | ${'$'}\\operatorname{comp}_{\\mathbf b}\\mathbf a = \\frac{a}{b}${'$'} |")
        }
        val bareFallback = normalizeLatexDelimiters(bareComponent)
        assertFalse(
            "Unwrapped formula should take the plain-text normalization path, not create a raw operatorname placeholder",
            bareFallback.contains("\\operatorname")
        )

        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .background(ComposeColor(0xFF101010))
                            .padding(6.dp)
                    ) {
                        repeat(messageCount) { index ->
                            val markdown = if (index == 0) {
                                // Reproduce the screenshot's delimiter-less command as well as
                                // the normal delimited path. Bare conversion must remove commands
                                // before plain Markwon sees the text.
                                "消息 $index\n\n$bareComponent\n后续说明。"
                            } else {
                                val formula = if (index % 5 == 0) bareComponent else denseFormula
                                "消息 $index\n\n${'$'}${'$'}$formula${'$'}${'$'}\n后续说明。"
                            }
                            MarkdownMessageText(markdown, MaterialTheme.colorScheme.onSurface)
                        }
                        MarkdownMessageText(table, MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }

        try {
            assertEquals("The test must actually run at its requested density", expectedDpi,
                compose.activity.resources.displayMetrics.densityDpi)
            // Message zero is intentionally delimiter-less and should be flattened by
            // normalizeBareLatex; the other 24 messages plus two table cells are drawables.
            val expectedFormulaCount = messageCount - 1 + 2
            compose.waitUntil(30_000) {
                val formulas = textViews(compose.activity.window.decorView).flatMap(::formulaSpans)
                formulas.size == expectedFormulaCount && formulas.all { it.drawable.hasResult() }
            }
            repeat(3) {
                compose.runOnIdle {
                    val root = compose.activity.window.decorView
                    root.draw(Canvas(Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)))
                }
                shadowOf(Looper.getMainLooper()).idle()
                compose.waitForIdle()
            }

            val views = textViews(compose.activity.window.decorView)
            val spans = views.flatMap(::formulaSpans)
            assertEquals("Every message and both table cells should have a math drawable",
                expectedFormulaCount, spans.size)
            spans.forEach { span ->
                assertTrue("Formula async load failed: ${span.drawable.destination}", span.drawable.hasResult())
                assertTrue("Formula has empty bounds: ${span.drawable.destination}",
                    span.drawable.bounds.width() > 0 && span.drawable.bounds.height() > 0)
            }
            assertNoTexOutsideSuccessfulFormulaSpans(views)

            val root = compose.activity.window.decorView
            val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(image))
            val inkPixels = IntArray(image.width * image.height)
            image.getPixels(inkPixels, 0, image.width, 0, 0, image.width, image.height)
            assertTrue("Native screenshot should contain formula strokes",
                inkPixels.count { Color.alpha(it) > 0 && Color.red(it) > 150 } > 500)
            val destination = File("build/reports/formulas/phone-stress").apply { mkdirs() }
            File(destination, "$name-${root.width}x${root.height}.png").outputStream().use {
                assertTrue("Unable to save screenshot", image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            textViews(compose.activity.window.decorView).forEach(AsyncDrawableScheduler::unschedule)
        }
    }

    /** Remove replacement-span ranges before asserting that no fallback TeX is actually drawn. */
    private fun assertNoTexOutsideSuccessfulFormulaSpans(views: List<TextView>) {
        views.forEach { view ->
            val spanned = view.text as? Spanned ?: return@forEach
            val replacements = spanned
                .getSpans(0, spanned.length, JLatexAsyncDrawableSpan::class.java)
                .map { spanned.getSpanStart(it) until spanned.getSpanEnd(it) }
                .sortedBy { it.first }
            val visible = StringBuilder()
            var cursor = 0
            replacements.forEach { range ->
                if (range.first >= cursor) {
                    visible.append(spanned, cursor, range.first)
                    cursor = range.last + 1
                }
            }
            visible.append(spanned, cursor, spanned.length)
            assertFalse("A failed LaTeX span is exposing raw TeX: ${visible}",
                Regex("\\\\(?:operatorname|frac|mathbf|vec|cos)").containsMatchIn(visible))
        }
    }

    private fun formulaSpans(view: View): List<JLatexAsyncDrawableSpan> {
        val spanned = (view as? TextView)?.text as? Spanned ?: return emptyList()
        return spanned.getSpans(0, spanned.length, JLatexAsyncDrawableSpan::class.java).toList()
    }

    private fun textViews(view: View): List<TextView> = buildList {
        if (view is TextView) add(view)
        if (view is ViewGroup) repeat(view.childCount) { addAll(textViews(view.getChildAt(it))) }
    }
}
