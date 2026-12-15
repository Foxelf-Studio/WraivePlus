package moye.wear.wraive.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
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
import android.graphics.Color as AndroidColor

class FormulaViewportTest {
    private val viewport = Rect(10f, 20f, 210f, 180f)

    @Test
    fun zoomClampsToViewerRangeAndInvalidValuesCannotCorruptIt() {
        assertEquals(1f, clampFormulaZoom(0.1f), EPSILON)
        assertEquals(8f, clampFormulaZoom(100f), EPSILON)
        assertEquals(1f, clampFormulaZoom(Float.NaN), EPSILON)
        assertEquals(8f, clampFormulaZoom(Float.POSITIVE_INFINITY), EPSILON)
        assertEquals(1f, clampFormulaZoom(Float.NEGATIVE_INFINITY), EPSILON)
        val current = FormulaViewport(2f, Offset(5f, -4f))
        assertEquals(current, transformFormulaViewport(current, Float.NaN, Offset.Zero, viewport.center, viewport))
        assertEquals(current, transformFormulaViewport(current, -1f, Offset.Zero, viewport.center, viewport))
    }

    @Test
    fun fitUsesBothDimensionsForLongEquationsTallMatricesAndSmallFormula() {
        assertEquals(0.2f, formulaResetScale(Size(1000f, 40f), viewport.size, false, 0f), EPSILON)
        assertEquals(0.16f, formulaResetScale(Size(40f, 1000f), viewport.size, false, 0f), EPSILON)
        assertEquals(4f, formulaResetScale(Size(30f, 40f), viewport.size, false, 0f), EPSILON)
        assertEquals(1f, formulaResetScale(Size.Zero, viewport.size, false, 0f), EPSILON)
        assertEquals(1f, formulaResetScale(Size(30f, 40f), Size.Zero, false, 0f), EPSILON)
    }

    @Test
    fun resetFitsActualFormulaAspectRatioRatherThanCroppingToAControlRectangle() {
        val screen = Size(192f, 192f)
        listOf(Size(1000f, 40f), Size(40f, 1000f), Size(200f, 200f)).forEach { content ->
            val scale = formulaResetScale(content, screen, true, 12f)
            val halfDiagonal = kotlin.math.hypot(content.width * scale, content.height * scale) / 2f
            assertEquals("Every formula corner must fit at reset", 84f, halfDiagonal, EPSILON)
        }
    }

    @Test
    fun panIsUnboundedOnBothAxesEvenAtResetZoomAndCanReturn() {
        val moved = transformFormulaViewport(FormulaViewport(), 1f, Offset(5000f, -5000f), viewport.center, viewport)
        assertOffset(Offset(5000f, -5000f), moved.pan)
        val restored = transformFormulaViewport(moved, 1f, Offset(-5000f, 5000f), viewport.center, viewport)
        assertEquals(FormulaViewport(), restored)
        val zoomed = transformFormulaViewport(FormulaViewport(8f), 1f, Offset(-10000f, 20000f), viewport.center, viewport)
        assertOffset(Offset(-10000f, 20000f), zoomed.pan)
    }

    @Test
    fun pinchKeepsTheContentPointUnderTheMovingCentroid() {
        val current = FormulaViewport(2f, Offset(10f, -8f))
        val centroid = viewport.center + Offset(16f, -10f)
        val pan = Offset(7f, 4f)
        val contentPoint = (centroid - viewport.center - current.pan) / current.zoom
        val next = transformFormulaViewport(current, 1.5f, pan, centroid, viewport)
        val pointOnScreen = viewport.center + next.pan + contentPoint * next.zoom
        assertEquals(3f, next.zoom, EPSILON)
        assertOffset(centroid + pan, pointOnScreen)
    }

    @Test
    fun centroidAnchorUsesTheEffectiveZoomRatioAtUpperClamp() {
        val current = FormulaViewport(7f, Offset(20f, -12f))
        val centroid = viewport.center + Offset(24f, -16f)
        val contentPoint = (centroid - viewport.center - current.pan) / current.zoom
        val next = transformFormulaViewport(current, 3f, Offset.Zero, centroid, viewport)
        assertEquals(8f, next.zoom, EPSILON)
        assertOffset(centroid, viewport.center + next.pan + contentPoint * next.zoom)
        // At the zoom limit a pure pan must not be multiplied by the rejected zoom delta.
        val panned = transformFormulaViewport(next, 2f, Offset(3f, 5f), centroid, viewport)
        assertOffset(next.pan + Offset(3f, 5f), panned.pan)
    }

    @Test
    fun zoomThenInverseZoomReturnsToOriginalTransformAwayFromEdges() {
        val original = FormulaViewport(2f, Offset(10f, 8f))
        val centroid = viewport.center + Offset(-20f, 14f)
        val zoomed = transformFormulaViewport(original, 1.7f, Offset.Zero, centroid, viewport)
        val restored = transformFormulaViewport(zoomed, 1f / 1.7f, Offset.Zero, centroid, viewport)
        assertEquals(original.zoom, restored.zoom, EPSILON)
        assertOffset(original.pan, restored.pan)
    }

    @Test
    fun repeatedPanCanReachFarBeyondTheScreenWithoutClamping() {
        var current = FormulaViewport()
        repeat(200) { step ->
            current = transformFormulaViewport(
                current,
                1f,
                Offset(1000f, 400f),
                viewport.center,
                viewport
            )
            assertTrue(current.zoom in FORMULA_MIN_ZOOM..FORMULA_MAX_ZOOM)
            assertOffset(Offset((step + 1) * 1000f, (step + 1) * 400f), current.pan)
        }
    }

    private fun assertOffset(expected: Offset, actual: Offset) {
        assertEquals("x", expected.x, actual.x, EPSILON)
        assertEquals("y", expected.y, actual.y, EPSILON)
    }

    private companion object {
        const val EPSILON = 0.001f
    }
}

/** Exercise the production draw helper, not a second implementation of its transform. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FormulaVectorDrawingTest {
    @Test
    fun formulaPixelsAreNotClippedToTheInitialFramingRectangle() {
        JLatexMathAndroid.init(RuntimeEnvironment.getApplication())
        val drawable = JLatexMathDrawable.builder("x+y+z=12345").textSize(24f).color(AndroidColor.BLACK).build()
        val bitmap = Bitmap.createBitmap(400, 240, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(AndroidColor.WHITE)
            val framing = Rect(180f, 100f, 220f, 140f)
            drawFormulaVector(canvas, drawable, framing, 1f, FormulaViewport(2f))
            val pixels = IntArray(400 * 240)
            bitmap.getPixels(pixels, 0, 400, 0, 0, 400, 240)
            val inkOutsideFrame = pixels.indices.count { index ->
                pixels[index] != AndroidColor.WHITE &&
                    !framing.contains(Offset((index % 400).toFloat(), (index / 400).toFloat()))
            }
            assertTrue("A fit rectangle must never discard the formula's outer glyphs", inkOutsideFrame > 100)
        } finally { bitmap.recycle() }
    }

    @Test
    fun zoomRedrawsVectorGlyphsInsteadOfMagnifyingTheFitBitmap() {
        JLatexMathAndroid.init(RuntimeEnvironment.getApplication())
        val drawable = JLatexMathDrawable.builder(normalizeFormula("""\frac{x^{2}+y^{2}}{\sqrt{a+b}}=\sum_{n=1}^{8}\frac{1}{n}"""))
            .textSize(12f)
            .color(AndroidColor.BLACK)
            .build()
        drawable.setBounds(0, 0, drawable.intrinsicWidth, drawable.intrinsicHeight)
        val originalBounds = android.graphics.Rect(drawable.bounds)
        val width = drawable.intrinsicWidth + 8
        val height = drawable.intrinsicHeight + 8
        val fitBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val vectorBitmap = Bitmap.createBitmap(width * 6, height * 6, Bitmap.Config.ARGB_8888)
        val bitmapZoom = Bitmap.createBitmap(width * 6, height * 6, Bitmap.Config.ARGB_8888)
        try {
            Canvas(fitBitmap).also { canvas ->
                canvas.drawColor(AndroidColor.WHITE)
                drawFormulaVector(canvas, drawable, Rect(0f, 0f, width.toFloat(), height.toFloat()), 1f, FormulaViewport())
            }
            val canvas = Canvas(vectorBitmap)
            canvas.drawColor(AndroidColor.WHITE)
            val originalSaveCount = canvas.saveCount
            drawFormulaVector(canvas, drawable, Rect(0f, 0f, width * 6f, height * 6f), 1f, FormulaViewport(6f))
            assertEquals("Canvas state must not leak into later Compose drawing", originalSaveCount, canvas.saveCount)
            assertEquals("Zoom must not resize the drawable's intrinsic bounds", originalBounds, drawable.bounds)
            Canvas(bitmapZoom).drawBitmap(
                fitBitmap,
                null,
                android.graphics.Rect(0, 0, bitmapZoom.width, bitmapZoom.height),
                Paint(Paint.FILTER_BITMAP_FLAG)
            )
            val vectorPixels = IntArray(vectorBitmap.width * vectorBitmap.height)
            val bitmapPixels = IntArray(vectorPixels.size)
            vectorBitmap.getPixels(vectorPixels, 0, vectorBitmap.width, 0, 0, vectorBitmap.width, vectorBitmap.height)
            bitmapZoom.getPixels(bitmapPixels, 0, bitmapZoom.width, 0, 0, bitmapZoom.width, bitmapZoom.height)
            assertTrue("The transformed drawable must paint visible formula glyphs", vectorPixels.count { it != AndroidColor.WHITE } > 100)
            assertTrue(
                "Native glyph rerasterization must differ from magnifying the low-resolution fit frame",
                vectorPixels.indices.count { vectorPixels[it] != bitmapPixels[it] } > 100
            )
            // Return to fit and redraw the same drawable. A previous 6x draw must not mutate it.
            fitBitmap.eraseColor(AndroidColor.WHITE)
            drawFormulaVector(Canvas(fitBitmap), drawable, Rect(0f, 0f, width.toFloat(), height.toFloat()), 1f, FormulaViewport())
            assertEquals(originalBounds, drawable.bounds)
        } finally {
            fitBitmap.recycle()
            vectorBitmap.recycle()
            bitmapZoom.recycle()
        }
    }
}
