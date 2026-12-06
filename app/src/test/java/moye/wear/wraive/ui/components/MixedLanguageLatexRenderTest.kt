package moye.wear.wraive.ui.components

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.text.Spanned
import android.view.View
import io.noties.markwon.ext.latex.JLatexAsyncDrawableSpan
import io.noties.markwon.image.AsyncDrawableScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.JLatexMathDrawable
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/**
 * Native Skia coverage for the mixed-language projection from the reported screenshot.
 * These are structural/pixel assertions rather than a platform-specific golden bitmap:
 * a font fallback may change the Chinese label, but must not remove the rest of the math.
 * Run this class with the other native rendering tests; PNGs go to
 * build/reports/formulas/mixed-language for inspection at their original resolution.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MixedLanguageLatexRenderTest {
    private val mathTail = """\left(|\vec b|\cos\theta\right)\frac{\vec a}{|\vec a|} = \frac{\vec a\cdot\vec b}{|\vec a|^2}\vec a"""
    private val projection = """b_{\text{投影}} = """ + mathTail
    // A COMPLETE pure-math equation, not just a tiny/nonempty unrelated formula.
    private val pureProjection = """b_{\mathrm{proj}} = """ + mathTail
    private val chineseFraction = """\frac{\text{分子}_{1}}{\text{分母}^{2}}"""
    private val chineseScripts = """x_{\text{方向}}^{\text{长度}}"""
    private val chineseMatrix = """\begin{pmatrix} \text{投影} & \frac{\text{分子}}{\text{分母}} \\ x_{\text{方向}}^{2} & \sqrt{\text{长度}^{2}+1} \end{pmatrix}"""
    private val output = File("build/reports/formulas/mixed-language")

    @Test
    fun screenshotProjectionKeepsTheEntirePureMathTailAndFractionBars() {
        JLatexMathAndroid.init(RuntimeEnvironment.getApplication())
        val mixed = renderFormula(projection, "projection-cjk.png")
        val control = renderFormula(pureProjection, "projection-pure-math-control.png")
        val tail = renderFormula(mathTail, "projection-common-math-tail.png")
        writeComparison(mixed, control, "projection-comparison-cjk-above-pure-math.png")

        assertTrue("The full CJK projection must still contain the long mathematical RHS", mixed.width > tail.width)
        assertTrue("The full pure-math control must include its LHS", control.width > tail.width)
        assertTrue("A CJK subscript must not turn a fraction equation into a body-text line",
            abs(mixed.height - control.height) <= ceil(TEXT_SIZE * 0.4).toInt())
        assertSameMathTail(mixed, control, tail)
        assertFractionBars(mixed, minimum = 2, minimumRun = 15)
        assertFractionBars(control, minimum = 2, minimumRun = 15)
    }

    @Test
    fun chineseTextFractionsScriptsAndMatrixRetainTwoDimensionalInk() {
        JLatexMathAndroid.init(RuntimeEnvironment.getApplication())
        val fraction = renderFormula(chineseFraction, "cjk-fraction.png")
        val scripts = renderFormula(chineseScripts, "cjk-subscripts-and-superscripts.png")
        val matrix = renderFormula(chineseMatrix, "cjk-matrix.png")
        val fractionControl = renderFormula("""\frac{p_{1}}{q^{2}}""", "pure-math-fraction-control.png")
        val scriptsControl = renderFormula("""x_{i}^{n}""", "pure-math-scripts-control.png")
        val matrixControl = renderFormula(
            """\begin{pmatrix} p & \frac{p}{q} \\ x_i^{2} & \sqrt{l^{2}+1} \end{pmatrix}""",
            "pure-math-matrix-control.png"
        )
        val flatFraction = renderFormula("""\text{分子分母}""", "cjk-flat-text-negative-control.png")
        val flatScripts = renderFormula("""x\text{方向长度}""", "cjk-flat-scripts-negative-control.png")

        assertFractionBars(fraction, minimum = 1, minimumRun = max(8, fraction.width / 2))
        val bar = longestHorizontalInkRun(fraction)
        assertTrue("Chinese numerator must draw ABOVE the fraction bar", fraction.inkCount(0, 0, fraction.width, bar.y - 2) > 20)
        assertTrue("Chinese denominator must draw BELOW the fraction bar", fraction.inkCount(0, bar.y + 3, fraction.width, fraction.height) > 20)
        assertTrue("Chinese fractions must not flatten to one text baseline", fraction.height > flatFraction.height * 1.35)
        assertTrue("A Chinese numerator/denominator must retain fraction-scale height", fraction.height >= fractionControl.height * 0.8)
        assertTrue("Chinese sub/superscripts must occupy separate vertical positions", scripts.height > flatScripts.height * 1.15)
        assertTrue("Chinese script rendering must be at least as tall as the math script control", scripts.height >= scriptsControl.height * 0.8)
        assertTrue("A Chinese 2x2 matrix must have two substantial rows", matrix.height >= matrixControl.height * 0.8)
        assertTrue("A matrix must be taller than a single scripted symbol", matrix.height > scripts.height * 1.4)
        assertTrue("The matrix first row must contain ink", matrix.inkCount(0, 0, matrix.width, matrix.height / 2) > 60)
        assertTrue("The matrix second row must contain ink", matrix.inkCount(0, matrix.height / 2, matrix.width, matrix.height) > 60)
        assertFractionBars(matrix, minimum = 1, minimumRun = 14)

        // A whole black/grey fallback rectangle would pass a simple nonempty assertion.
        // Complex CJK glyphs must have internal white spaces, edges and varying row widths.
        listOf("投影", "方向", "分子", "分母", "长度").forEachIndexed { index, label ->
            val glyphs = renderFormula("\\text{$label}", "cjk-label-$index.png")
            val density = glyphs.inkCount().toDouble() / (glyphs.width * glyphs.height)
            assertTrue("$label must not be a filled fallback rectangle (density=$density)", density in 0.06..0.65)
            val rowCounts = (0 until glyphs.height).map { y -> glyphs.inkCount(0, y, glyphs.width, y + 1) }
                .filter { it > 0 }
            assertTrue("$label must contain detailed glyph contours, not a featureless box", rowCounts.distinct().size >= 5)
            assertTrue("$label must include solid glyph strokes, not only a faint placeholder", glyphs.darkInkCount() > glyphs.inkCount() / 4)
        }
    }

    @Test
    fun normalizationKeepsTheCjkProjectionAsExactlyOneUnflattenedFormula() {
        val context = RuntimeEnvironment.getApplication()
        val markwon = createNativeMarkwon(context, TEXT_SIZE, Color.BLACK)
        val canonical = normalizeFormula(projection)
        val cases = listOf(
            display(projection) to false,
            "\\[$projection\\]" to false,
            "${'$'}$projection${'$'}" to false,
            "\\($projection\\)" to false,
            display(projection) to true
        )
        cases.forEach { (source, inlineOnly) ->
            val normalized = normalizeLatexDelimiters(source, inlineOnly)
            assertTrue("Chinese math must keep delimiters instead of flattening to body text: $source", containsLatex(normalized))
            assertTrue(normalized, normalized.contains("\\text{投影}"))
            assertTrue(normalized, normalized.contains("\\cos\\theta"))
            assertTrue(normalized, normalized.contains("\\frac{\\vec{a}}{|\\vec{a}|}"))
            assertTrue(normalized, normalized.contains("\\frac{\\vec{a}\\cdot\\vec{b}}{|\\vec{a}|^2}"))
            assertFalse("No plain-text fraction replacement is allowed", normalized.contains("(a)/("))
            val text = markwon.toMarkdown(normalized)
            val formulas = text.getSpans(0, text.length, JLatexAsyncDrawableSpan::class.java)
            assertEquals("The ENTIRE CJK projection must be one drawable: $source", 1, formulas.size)
            assertEquals("TeX commands and Chinese label must reach the engine unchanged", canonical, formulas.single().drawable.destination.trim())
        }
    }

    @Test
    fun bareChineseAndRomanChineseAlsoRenderAsOneNativeFormula() {
        val formulas = listOf(
            """乳酸 + NaHCO_3 \rightarrow 乳酸钠 + H_2CO_3""",
            """\text{碳酸}\mathrm{分解}""",
            """\mathrm{中文}_{2}^{3}"""
        )
        val executor = Executors.newSingleThreadExecutor()
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val view = MarkdownTextView(activity).apply { setTextColor(Color.BLACK); textSize = 18f }
        activity.setContentView(view)
        try {
            val markwon = createNativeMarkwon(activity, TEXT_SIZE, Color.BLACK, executor)
            formulas.forEachIndexed { index, formula ->
                // Raw CJK math and \\mathrm do not take exactly the same engine path
                // as \\text. All three must keep their TeX structure and visible glyphs.
                renderFormula(formula, "direct-cjk-font-path-$index.png")
                val normalized = normalizeLatexDelimiters(display(formula))
                val sources = latexSourceSpans(normalized).filter { it.formula != null }
                assertEquals("Bare/roman Chinese must not flatten outside its math delimiters", 1, sources.size)
                assertEquals(normalizeFormula(formula), sources.single().formula?.trim())
                setStreamingMarkdown(markwon, view, normalized)
                settleAndLayout(view, executor, 320)
                assertReplyFormulas(view, listOf(normalizeFormula(formula)), 320)
                save(drawView(view), "markwon-cjk-font-path-$index.png")
            }
        } finally {
            AsyncDrawableScheduler.unschedule(view)
            executor.shutdownNow()
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun mixedReplyFitsWatchWidthsAndStreamingRetainsRenderedFormulaPixels() {
        val markdown = File("src/androidTest/assets/mixed-projection-reply.txt").readText()
        val expected = listOf(projection, projection, """b_{\text{投影}}""", """\vec a\ne\vec 0""", chineseFraction, chineseScripts, chineseMatrix)
            .map(::normalizeFormula)
        val executor = Executors.newSingleThreadExecutor()
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val view = MarkdownTextView(activity).apply {
            setTextColor(Color.BLACK)
            textSize = 18f
            setPadding(8, 8, 8, 8)
        }
        activity.setContentView(view)
        try {
            val markwon = createNativeMarkwon(activity, TEXT_SIZE, Color.BLACK, executor)
            listOf(240, 320, 480).forEach { width ->
                // Clear the previous binding so each width exercises initial async measurement too.
                setStreamingMarkdown(markwon, view, "")
                setStreamingMarkdown(markwon, view, normalizeLatexDelimiters(markdown))
                settleAndLayout(view, executor, width)
                assertReplyFormulas(view, expected, width)
                val before = drawView(view)
                save(before, "reply-${width}px.png")
                val original = spans(view)
                val originals = original.map { it.drawable }
                val initial = cropFormula(view, original.first(), before)
                save(initial, "reply-projection-${width}px.png")

                repeat(4) { update ->
                    val appended = markdown + "\n\n后续说明：保留投影公式、中文下标和矩阵。".repeat(update + 1)
                    setStreamingMarkdown(markwon, view, normalizeLatexDelimiters(appended))
                    settleAndLayout(view, executor, width)
                    assertReplyFormulas(view, expected, width)
                    spans(view).forEachIndexed { index, span ->
                        assertSame("Streaming must reuse the completed drawable at width=$width, update=$update", originals[index], span.drawable)
                    }
                    val after = drawView(view)
                    val current = cropFormula(view, spans(view).first(), after)
                    assertTrue("Streaming must not erase or change completed formula pixels ($width px, update $update)", initial.sameAs(current))
                    if (update == 3) save(after, "reply-streamed-${width}px.png")
                }
            }
        } finally {
            AsyncDrawableScheduler.unschedule(view)
            executor.shutdownNow()
            controller.pause().stop().destroy()
        }
    }

    private fun assertReplyFormulas(view: MarkdownTextView, expected: List<String>, width: Int) {
        val text = view.text as Spanned
        val formulas = spans(view)
        assertEquals("Every CJK formula must survive normalization at $width px", expected, formulas.map { it.drawable.destination.trim() })
        formulas.forEachIndexed { index, span ->
            val drawable = span.drawable
            assertTrue("Async CJK formula $index failed at $width px: ${drawable.destination}", drawable.hasResult())
            assertTrue("Formula bounds must be visible", drawable.bounds.width() > 0 && drawable.bounds.height() > 0)
            val start = text.getSpanStart(span)
            val end = text.getSpanEnd(span)
            val line = view.layout.getLineForOffset(start)
            assertEquals("The entire equation must remain on one replacement-span line", line, view.layout.getLineForOffset(end - 1))
            val left = view.compoundPaddingLeft + view.layout.getPrimaryHorizontal(start)
            val right = left + drawable.bounds.width()
            assertTrue("Formula starts outside its $width px viewport: left=$left", left >= view.compoundPaddingLeft - 1f)
            assertTrue("Formula overflows its $width px viewport: right=$right, bounds=${drawable.bounds}, source=${drawable.destination}",
                right <= width - view.compoundPaddingRight + 1f)
        }
        val bitmap = drawView(view)
        formulas.forEachIndexed { index, span ->
            val crop = cropFormula(view, span, bitmap)
            assertTrue("Formula $index has bounds but no visible glyphs at $width px", inkCount(crop) > 12)
        }
    }

    private fun settleAndLayout(view: MarkdownTextView, executor: ExecutorService, width: Int) {
        repeat(3) {
            // Measure once before waiting so pending drawables know the constrained width.
            measureAtWidth(view, width)
            executor.submit {}.get(10, TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            // The Activity's traversal may use its default screen width while idling.
            // Reapply the explicit watch viewport AFTER callbacks have completed.
            measureAtWidth(view, width)
            drawView(view)
        }
        assertEquals("The screenshot must really use the requested watch viewport", width, view.width)
    }

    private fun measureAtWidth(view: MarkdownTextView, width: Int) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }

    private fun spans(view: MarkdownTextView): Array<JLatexAsyncDrawableSpan> = (view.text as Spanned).let {
        it.getSpans(0, it.length, JLatexAsyncDrawableSpan::class.java).sortedBy(it::getSpanStart).toTypedArray()
    }

    private fun drawView(view: MarkdownTextView): Bitmap {
        assertTrue("TextView must have positive native drawing dimensions", view.width > 0 && view.height > 0)
        return Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
            val canvas = Canvas(it)
            canvas.drawColor(Color.WHITE)
            view.draw(canvas)
        }
    }

    private fun cropFormula(view: MarkdownTextView, span: JLatexAsyncDrawableSpan, bitmap: Bitmap): Bitmap {
        val text = view.text as Spanned
        val line = view.layout.getLineForOffset(text.getSpanStart(span))
        val x = (view.compoundPaddingLeft + view.layout.getPrimaryHorizontal(text.getSpanStart(span))).toInt()
            .coerceIn(0, bitmap.width - 1)
        val y = (view.totalPaddingTop + view.layout.getLineTop(line)).coerceIn(0, bitmap.height - 1)
        val width = span.drawable.bounds.width().coerceIn(1, bitmap.width - x)
        val height = (view.layout.getLineBottom(line) - view.layout.getLineTop(line)).coerceIn(1, bitmap.height - y)
        return Bitmap.createBitmap(bitmap, x, y, width, height)
    }

    private data class InkImage(val bitmap: Bitmap, val pixels: IntArray) {
        val width: Int get() = bitmap.width
        val height: Int get() = bitmap.height
        fun isInk(x: Int, y: Int): Boolean = x in 0 until width && y in 0 until height && Color.red(pixels[y * width + x]) < 224
        fun inkCount(left: Int = 0, top: Int = 0, right: Int = width, bottom: Int = height): Int {
            var count = 0
            for (y in top.coerceAtLeast(0) until bottom.coerceAtMost(height)) {
                for (x in left.coerceAtLeast(0) until right.coerceAtMost(width)) if (isInk(x, y)) count++
            }
            return count
        }
        fun darkInkCount(): Int = pixels.count { Color.red(it) < 96 }
    }

    private data class InkRun(val y: Int, val left: Int, val right: Int) {
        val length: Int get() = right - left
    }

    private fun renderFormula(formula: String, filename: String): InkImage {
        val drawable = JLatexMathDrawable.builder(normalizeFormula(formula)).textSize(TEXT_SIZE).color(Color.BLACK).build()
        assertTrue("Native drawable must have dimensions: $formula", drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0)
        val bitmap = Bitmap.createBitmap(drawable.intrinsicWidth + 2 * PADDING, drawable.intrinsicHeight + 2 * PADDING, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        drawable.setBounds(PADDING, PADDING, bitmap.width - PADDING, bitmap.height - PADDING)
        drawable.draw(canvas)
        save(bitmap, filename)
        val image = inkImage(bitmap)
        assertTrue("Formula must draw substantial glyphs: $formula", image.inkCount() > 30)
        return image
    }

    private fun inkImage(bitmap: Bitmap): InkImage = InkImage(bitmap, IntArray(bitmap.width * bitmap.height).also {
        bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    })

    private fun inkCount(bitmap: Bitmap): Int = inkImage(bitmap).inkCount()

    private fun rowRuns(image: InkImage, minimumRun: Int): List<InkRun> = buildList {
        for (y in 0 until image.height) {
            var left = 0
            while (left < image.width) {
                while (left < image.width && !image.isInk(left, y)) left++
                var right = left
                while (right < image.width && image.isInk(right, y)) right++
                if (right - left >= minimumRun) add(InkRun(y, left, right))
                left = right + 1
            }
        }
    }

    private fun longestHorizontalInkRun(image: InkImage): InkRun = rowRuns(image, 1).maxBy { it.length }

    private fun assertFractionBars(image: InkImage, minimum: Int, minimumRun: Int) {
        val bars = rowRuns(image, minimumRun).filter { run ->
            image.inkCount(run.left, 0, run.right, run.y - 2) > 8 &&
                image.inkCount(run.left, run.y + 3, run.right, image.height) > 8
        }
        // Rows from one antialiased rule are one bar, not multiple fractions.
        val clusters = mutableListOf<InkRun>()
        bars.forEach { run ->
            if (clusters.none { abs(it.y - run.y) <= 2 && abs(it.left - run.left) <= 3 }) clusters += run
        }
        assertTrue("Expected at least $minimum horizontal fraction rules with ink above AND below, found ${clusters.size}", clusters.size >= minimum)
    }

    private fun assertSameMathTail(mixed: InkImage, control: InkImage, tail: InkImage) {
        // Only the LHS label differs. Right-align a generously cropped shared RHS;
        // tolerate the fractional-pixel origin/baseline caused by label font metrics.
        val cropWidth = tail.width - 2 * PADDING - 4
        var best = 0.0
        for (dx in -2..2) {
            for (dy in -6..6) {
                var common = 0
                var mixedInk = 0
                var controlInk = 0
                for (y in 0 until mixed.height) {
                    for (offset in 0 until cropWidth) {
                        val a = mixed.isInk(mixed.width - PADDING - 1 - offset, y)
                        val b = control.isInk(control.width - PADDING - 1 - offset + dx, y + dy)
                        if (a) mixedInk++
                        if (b) controlInk++
                        if (a && b) common++
                    }
                }
                val dice = 2.0 * common / max(1, mixedInk + controlInk)
                best = max(best, dice)
            }
        }
        assertTrue("The CJK label must not lose cos(theta), vector arrows, fractions or the final a; RHS pixel Dice=$best", best >= 0.90)
    }

    private fun writeComparison(first: InkImage, second: InkImage, filename: String) {
        val bitmap = Bitmap.createBitmap(max(first.width, second.width), first.height + second.height + PADDING, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(first.bitmap, 0f, 0f, null)
        canvas.drawBitmap(second.bitmap, 0f, (first.height + PADDING).toFloat(), null)
        save(bitmap, filename)
    }

    private fun save(bitmap: Bitmap, filename: String) {
        check(output.isDirectory || output.mkdirs()) { "Could not create native formula screenshot directory: $output" }
        File(output, filename).outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private fun display(formula: String): String = "${'$'}${'$'}\n$formula\n${'$'}${'$'}"

    companion object {
        private const val TEXT_SIZE = 30f
        private const val PADDING = 8
    }
}
