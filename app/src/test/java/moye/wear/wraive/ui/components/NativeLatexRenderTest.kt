package moye.wear.wraive.ui.components

import android.app.Application
import android.app.Activity
import android.os.Looper
import android.view.View
import io.noties.markwon.image.AsyncDrawableScheduler
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.text.Spanned
import android.widget.TextView
import io.noties.markwon.ext.latex.JLatexAsyncDrawableSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.JLatexMathDrawable
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NativeLatexRenderTest {
    private val projection = """\operatorname{proj}_{\mathbf b}\mathbf a = \frac{\mathbf a\cdot\mathbf b}{\lVert\mathbf b\rVert^{2}}\,\mathbf b"""

    @Test
    fun engineRendersProjectionNestedFractionsAndAlignedEquations() {
        JLatexMathAndroid.init(RuntimeEnvironment.getApplication())
        val formulas = listOf(
            projection,
            """\operatorname{comp}_{\mathbf b}\mathbf a = \frac{\mathbf a\cdot\mathbf b}{\lVert\mathbf b\rVert} = \lVert\mathbf a\rVert\cos\theta""",
            """\frac{1+\frac{a}{b}}{\sqrt{x^2+y^2}}""",
            """\begin{aligned} a &= b+c \\ d &= \frac{x}{y} \end{aligned}""",
            """\begin{pmatrix} a & b \\ c & d \end{pmatrix}""",
            """\sum_{n=1}^{\infty}\frac{1}{n^2}=\frac{\pi^2}{6}"""
        )
        val output = File("build/reports/formulas").apply { mkdirs() }
        formulas.forEachIndexed { index, formula ->
            val drawable = JLatexMathDrawable.builder(formula).textSize(26f).color(Color.BLACK).build()
            assertTrue(formula, drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0)
            val bitmap = Bitmap.createBitmap(drawable.intrinsicWidth + 16, drawable.intrinsicHeight + 16, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            drawable.setBounds(8, 8, bitmap.width - 8, bitmap.height - 8)
            drawable.draw(canvas)
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            assertTrue("Formula must draw visible glyphs: $formula", pixels.count { it != Color.WHITE } > 30)
            File(output, "formula-$index.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun displayAndTableFormulasCompleteTheirAsyncDrawingAndSurviveStreaming() {
        val executor = Executors.newSingleThreadExecutor()
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val view = TextView(activity).apply { setTextColor(Color.BLACK); textSize = 18f }
        activity.setContentView(view)
        try {
            val markwon = createNativeMarkwon(activity, 24f, Color.BLACK, executor)
            val sources = listOf(
                "${'$'}${'$'}\n$projection\n${'$'}${'$'}" to false,
                "${'$'}$projection${'$'}" to true,
                "\\($projection\\)" to true
            )
            sources.forEachIndexed { index, (source, inlineOnly) ->
                val normalized = normalizeLatexDelimiters(source, inlineOnly)
                setStreamingMarkdown(markwon, view, normalized)
                executor.submit {}.get(10, TimeUnit.SECONDS)
                shadowOf(Looper.getMainLooper()).idle()
                val text = view.text as Spanned
                val spans = text.getSpans(0, text.length, JLatexAsyncDrawableSpan::class.java)
                assertEquals(source, 1, spans.size)
                assertTrue("Formula must finish rendering, not retain raw source: $source", spans.single().drawable.hasResult())
                view.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)
                view.draw(canvas)
                val output = File("build/reports/formulas").apply { mkdirs() }
                File(output, "markwon-$index.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val drawable = spans.single().drawable
                repeat(4) { update ->
                    setStreamingMarkdown(markwon, view, normalized + "\n后续说明。".repeat(update + 1))
                    val next = view.text as Spanned
                    val nextSpan = next.getSpans(0, next.length, JLatexAsyncDrawableSpan::class.java).single()
                    assertTrue("Completed formula must be retained during streaming", nextSpan.drawable === drawable && nextSpan.drawable.hasResult())
                }
            }
        } finally {
            AsyncDrawableScheduler.unschedule(view)
            executor.shutdownNow()
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun markwonPreservesTheEntireDisplayFormulaAsOneDrawable() {
        val context = RuntimeEnvironment.getApplication()
        val markwon = createNativeMarkwon(context, 24f, Color.BLACK)
        val markdown = "${'$'}${'$'}\n$projection\n${'$'}${'$'}"
        val rendered = markwon.toMarkdown(normalizeLatexDelimiters(markdown)) as Spanned
        val formulas = rendered.getSpans(0, rendered.length, JLatexAsyncDrawableSpan::class.java)
        assertEquals(1, formulas.size)
        assertEquals(projection, formulas.single().drawable.destination.trim())
        val view = TextView(context)
        setStreamingMarkdown(markwon, view, normalizeLatexDelimiters(markdown))
        assertEquals(1, (view.text as Spanned).getSpans(0, view.text.length, JLatexAsyncDrawableSpan::class.java).size)
    }
}
