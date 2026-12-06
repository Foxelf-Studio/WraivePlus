package moye.wear.wraive.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.text.Spanned
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assert
import androidx.compose.ui.unit.dp
import io.noties.markwon.ext.latex.JLatexAsyncDrawableSpan
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w480dp-h1000dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkdownFormulaLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun projectionMessageAndTableDrawCompleteMathWithoutIntrinsicMeasurementCrashes() {
        renderProjectionMessage("projection-message.png")
    }

    @Test
    @Config(qualifiers = "w240dp-h1000dp-mdpi")
    fun watchWidthPreservesFormulaBoundsAndCanScrollToTheLastColumn() {
        renderProjectionMessage("projection-message-watch.png", scrollToLastColumn = true)
    }

    private fun renderProjectionMessage(outputName: String, scrollToLastColumn: Boolean = false) {
        val markdown = """
            ## 投影向量（Projection Vector）

            ### 1. 公式

            ${'$'}${'$'}
            \operatorname{proj}_{\mathbf b}\mathbf a
            = \frac{\mathbf a\cdot\mathbf b}{\lVert\mathbf b\rVert^{2}}\,\mathbf b
            ${'$'}${'$'}

            ### 2. 两个容易混淆的量

            | 名称 | 符号 | 类型 | 公式 |
            | --- | --- | --- | --- |
            | 数量投影 | ${'$'}\operatorname{comp}_{\mathbf b}\mathbf a${'$'} | 数 | ${'$'}\frac{\mathbf a\cdot\mathbf b}{\lVert\mathbf b\rVert}=\lVert\mathbf a\rVert\cos\theta${'$'} |
            | 向量投影 | ${'$'}\operatorname{proj}_{\mathbf b}\mathbf a${'$'} | 向量 | ${'$'}\frac{\mathbf a\cdot\mathbf b}{\lVert\mathbf b\rVert^{2}}\,\mathbf b${'$'} |
        """.trimIndent()
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "light") {
                Column(Modifier.fillMaxWidth().background(Color.White).padding(12.dp).testTag("projection-message")) {
                    MarkdownMessageText(markdown, Color.Black)
                }
            }
        }
        compose.waitForIdle()
        try {
            compose.waitUntil(15_000) {
                val formulas = textViews(compose.activity.window.decorView).flatMap { view ->
                    val text = view.text as? Spanned
                    text?.getSpans(0, text.length, JLatexAsyncDrawableSpan::class.java)?.toList().orEmpty()
                }
                formulas.size == 5 && formulas.all { it.drawable.hasResult() }
            }
        } catch (error: Throwable) {
            val details = textViews(compose.activity.window.decorView).joinToString("\n") { view ->
                val text = view.text as? Spanned
                val formulas = text?.getSpans(0, text.length, JLatexAsyncDrawableSpan::class.java).orEmpty()
                "${view.width}x${view.height} ${view.text}: " + formulas.joinToString { "${it.drawable.destination} ready=${it.drawable.hasResult()}" }
            }
            throw AssertionError(details, error)
        }
        // The first draw supplies Markwon's canvas width. Its async resize callback then
        // requests a new TextView/Compose measure before the settled frame is inspected.
        compose.runOnIdle {
            val root = compose.activity.window.decorView
            root.draw(android.graphics.Canvas(Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)))
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.waitForIdle()
        compose.runOnIdle {
            val formulas = textViews(compose.activity.window.decorView).flatMap { view ->
                val text = view.text as? Spanned
                text?.getSpans(0, text.length, JLatexAsyncDrawableSpan::class.java)?.toList().orEmpty()
            }
            assertEquals(5, formulas.size)
            assertTrue(formulas.all { it.drawable.hasResult() })
            val clipped = textViews(compose.activity.window.decorView).flatMap { view ->
                val text = view.text as? Spanned ?: return@flatMap emptyList()
                text.getSpans(0, text.length, JLatexAsyncDrawableSpan::class.java).mapNotNull { span ->
                    if (view.height >= span.drawable.bounds.height()) null else
                        "view=${view.width}x${view.height}, layout=${view.layout.height}, bounds=${span.drawable.bounds}, known=${span.drawable.hasKnownDimensions()}, source=${span.drawable.destination}"
                }
            }
            assertTrue("Formulas clipped:\n${clipped.joinToString("\n")}", clipped.isEmpty())
            textViews(compose.activity.window.decorView).forEach { view ->
                val text = view.text as? Spanned ?: return@forEach
                text.getSpans(0, text.length, JLatexAsyncDrawableSpan::class.java).forEach { span ->
                    assertTrue("Formula exceeds cell width", span.drawable.bounds.width() <= view.width)
                }
            }
        }
        if (scrollToLastColumn) {
            val table = compose.onNode(androidx.compose.ui.test.hasScrollAction())
            table.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(10_000f, 0f) }
            compose.waitForIdle()
            table.assert(androidx.compose.ui.test.SemanticsMatcher("table scrolled horizontally") { node ->
                node.config[androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange].value() > 0f
            })
        }
        compose.runOnIdle {
            val root = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bitmap))
            val output = File("build/reports/formulas").apply { mkdirs() }
            File(output, outputName).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun textViews(view: View): List<TextView> = buildList {
        if (view is TextView) add(view)
        if (view is ViewGroup) repeat(view.childCount) { addAll(textViews(view.getChildAt(it))) }
    }
}
