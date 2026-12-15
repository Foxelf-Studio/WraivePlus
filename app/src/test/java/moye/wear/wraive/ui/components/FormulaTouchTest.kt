package moye.wear.wraive.ui.components

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.text.Spanned
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import io.noties.markwon.ext.latex.JLatexAsyncDrawableSpan
import io.noties.markwon.image.AsyncDrawableScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FormulaTouchTest {
    @Test
    fun clicksOnlyTheExactInlineAndIndentedFormulaBounds() = withView { view ->
        val sources = mutableListOf<String>()
        view.onFormulaClick = { sources += it }
        val spans = formulas(view)
        assertEquals(3, spans.size)
        spans.forEach { span ->
            val bounds = requireNotNull(view.formulaBounds(span))
            assertTrue(bounds.width() > 0 && bounds.height() > 0)
            assertSame(span, view.formulaAt(bounds.centerX(), bounds.centerY()))
            assertNull("Whitespace beside a formula is not a formula tap", view.formulaAt(bounds.right + 5f, bounds.centerY()))
            tap(view, bounds.centerX(), bounds.centerY(), 80)
        }
        assertEquals(spans.map { it.drawable.destination.trim() }, sources)
    }

    @Test
    fun longPressDragAndMultiTouchNeverOpenTheFormulaViewer() = withView { view ->
        val sources = mutableListOf<String>()
        view.onFormulaClick = { sources += it }
        val bounds = requireNotNull(view.formulaBounds(formulas(view).first()))
        tap(view, bounds.centerX(), bounds.centerY(), ViewConfiguration.getLongPressTimeout().toLong() + 50)
        val time = android.os.SystemClock.uptimeMillis()
        event(view, time, time, MotionEvent.ACTION_DOWN, bounds.centerX(), bounds.centerY())
        event(view, time, time + 30, MotionEvent.ACTION_MOVE, bounds.centerX() + 50, bounds.centerY())
        event(view, time, time + 80, MotionEvent.ACTION_UP, bounds.centerX(), bounds.centerY())
        event(view, time + 100, time + 100, MotionEvent.ACTION_DOWN, bounds.centerX(), bounds.centerY())
        event(view, time + 100, time + 130, MotionEvent.ACTION_POINTER_DOWN, bounds.centerX(), bounds.centerY())
        event(view, time + 100, time + 180, MotionEvent.ACTION_UP, bounds.centerX(), bounds.centerY())
        assertTrue("Long press and scroll keep native TextView behavior", sources.isEmpty())
    }

    private fun withView(block: (MarkdownTextView) -> Unit) {
        val executor = Executors.newSingleThreadExecutor()
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val view = MarkdownTextView(activity).apply {
            textSize = 18f
            setTextColor(Color.BLACK)
            setTextIsSelectable(true)
            setPadding(8, 6, 8, 6)
        }
        activity.setContentView(view)
        try {
            val source = "正文 ${'$'}\\frac{a}{b}${'$'} 后面文字\n\n" +
                "- 列表 ${'$'}x_1^2${'$'}。\n\n${'$'}${'$'}\n\\operatorname{proj}_{b}a=\\frac{a\\cdot b}{|b|^2}b\n${'$'}${'$'}"
            val markwon = createNativeMarkwon(activity, 24f, Color.BLACK, executor)
            setStreamingMarkdown(markwon, view, normalizeLatexDelimiters(source))
            repeat(3) {
                view.measure(View.MeasureSpec.makeMeasureSpec(380, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                executor.submit {}.get(10, TimeUnit.SECONDS)
                shadowOf(Looper.getMainLooper()).idle()
                view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)))
            }
            block(view)
        } finally {
            AsyncDrawableScheduler.unschedule(view)
            executor.shutdownNow()
            controller.pause().stop().destroy()
        }
    }

    private fun formulas(view: MarkdownTextView): List<JLatexAsyncDrawableSpan> = (view.text as Spanned).let {
        it.getSpans(0, it.length, JLatexAsyncDrawableSpan::class.java).sortedBy(it::getSpanStart)
    }

    private fun tap(view: MarkdownTextView, x: Float, y: Float, duration: Long) {
        val time = android.os.SystemClock.uptimeMillis()
        event(view, time, time, MotionEvent.ACTION_DOWN, x, y)
        event(view, time, time + duration, MotionEvent.ACTION_UP, x, y)
    }

    private fun event(view: MarkdownTextView, downTime: Long, time: Long, action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(downTime, time, action, x, y, 0)
        view.onTouchEvent(event)
        event.recycle()
    }
}
