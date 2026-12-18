package moye.wear.wraive.ui.components

import android.graphics.RectF
import android.graphics.Path
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonPlugin
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.ext.latex.JLatexAsyncDrawableSpan
import io.noties.markwon.image.AsyncDrawableSpan

internal class StreamingLatexPlugin(delegate: JLatexMathPlugin) : MarkwonPlugin by delegate {
    override fun beforeSetText(textView: TextView, markdown: Spanned) {
        val retained = markdown.getSpans(0, markdown.length, AsyncDrawableSpan::class.java)
            .map { it.drawable }.toSet()
        val previous = textView.text as? Spanned ?: return
        previous.getSpans(0, previous.length, AsyncDrawableSpan::class.java).forEach { span ->
            // Keep pending and completed formulas alive while their surrounding text changes.
            if (span.drawable !in retained) span.drawable.setCallback2(null)
        }
    }
}

/** Supply the cell width before async math finishes, so Markwon can request the correct height. */
internal class MarkdownTextView(context: android.content.Context) : TextView(context) {
    var onFormulaClick: ((String) -> Unit)? = null
    var onMathLayoutChanged: (() -> Unit)? = null
    private val notifyMathLayout = Runnable {
        if (isAttachedToWindow && onMathLayoutChanged != null) {
            forceLayout()
            requestLayout()
            onMathLayoutChanged?.invoke()
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(notifyMathLayout)
        super.onDetachedFromWindow()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // A table may re-enter the viewport with drawables completed while detached.
        if (onMathLayoutChanged != null) postOnAnimation(notifyMathLayout)
    }
    private var downFormula: JLatexAsyncDrawableSpan? = null
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var formulaTapMoved = false
    private val formulaTouchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    /**
     * Let TextView own the complete gesture for native selection. Only intercept a short,
     * stationary UP on the same completed formula, before TextView collapses a selection.
     * Parent scrolling, multi-touch and long presses must never open a preview.
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downFormula = if (onFormulaClick != null) formulaAt(event.x, event.y) else null
                downX = event.x
                downY = event.y
                downTime = event.eventTime
                formulaTapMoved = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> formulaTapMoved = true
            MotionEvent.ACTION_MOVE -> {
                if (kotlin.math.abs(event.x - downX) > formulaTouchSlop ||
                    kotlin.math.abs(event.y - downY) > formulaTouchSlop) formulaTapMoved = true
            }
            MotionEvent.ACTION_UP -> {
                val pressed = downFormula
                downFormula = null
                if (pressed != null && !formulaTapMoved &&
                    event.eventTime - downTime < ViewConfiguration.getLongPressTimeout() &&
                    formulaAt(event.x, event.y) === pressed && selectionStart == selectionEnd) {
                    // Cancel TextView's press bookkeeping without replacing its selection machinery.
                    val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                    super.onTouchEvent(cancel)
                    cancel.recycle()
                    onFormulaClick?.invoke(pressed.drawable.destination.trim())
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> downFormula = null
        }
        return super.onTouchEvent(event)
    }

    internal fun formulaAt(viewX: Float, viewY: Float): JLatexAsyncDrawableSpan? {
        val spanned = text as? Spanned ?: return null
        if (layout == null) return null
        return spanned.getSpans(0, spanned.length, JLatexAsyncDrawableSpan::class.java)
            .firstOrNull { it.drawable.hasResult() && formulaBounds(it)?.contains(viewX, viewY) == true }
    }

    /** Coordinates are local to this TextView, including padding and any native scrolling. */
    internal fun formulaBounds(span: JLatexAsyncDrawableSpan): RectF? {
        val spanned = text as? Spanned ?: return null
        val textLayout = layout ?: return null
        val start = spanned.getSpanStart(span)
        val end = spanned.getSpanEnd(span)
        if (start < 0 || end <= start || !span.drawable.hasResult()) return null
        val line = textLayout.getLineForOffset(start)
        val pathBounds = RectF()
        // Selection geometry follows Android's bidi/list/paragraph layout rather than
        // assuming the formula always starts at the leftmost edge of its line.
        val path = Path()
        textLayout.getSelectionPath(start, end, path)
        path.computeBounds(pathBounds, true)
        val left = pathBounds.left
        val width = span.drawable.bounds.width().toFloat()
        val height = span.drawable.bounds.height().toFloat()
        // Markwon's ALIGN_CENTER positions drawables using the line's top/bottom metrics.
        val lineTop = textLayout.getLineTop(line)
        val lineBottom = textLayout.getLineBottom(line)
        val top = lineBottom - height - ((lineBottom - lineTop - height).toInt() / 2)
        return RectF(left, top, left + width, top + height).apply {
            offset(totalPaddingLeft.toFloat() - scrollX, totalPaddingTop.toFloat() - scrollY)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec) - compoundPaddingLeft - compoundPaddingRight
        if (width > 0 && MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            val spanned = text as? Spanned
            spanned?.getSpans(0, spanned.length, JLatexAsyncDrawableSpan::class.java)?.forEach { span ->
                // Markwon resolves against the TextView width, but list/quote paragraphs
                // start after their leading margins. A full-width formula then overflows.
                val start = spanned.getSpanStart(span)
                val end = spanned.getSpanEnd(span)
                val margin = spanned.getSpans(start, end, android.text.style.LeadingMarginSpan::class.java)
                    .sumOf { it.getLeadingMargin(true) }
                // Keep closing punctuation with the formula instead of leaving a
                // comma/full stop alone at the start of the next line.
                val punctuationEnd = closingPunctuationEnd(spanned, end)
                val punctuationWidth = kotlin.math.ceil(
                    paint.measureText(spanned, end, punctuationEnd).toDouble()
                ).toInt()
                val available = (width - margin - punctuationWidth).coerceAtLeast(1)
                span.drawable.initWithKnownDimensions(available, textSize)
                val result = span.drawable.result
                if (result != null && span.drawable.bounds.width() > available) {
                    result.setBounds(0, 0, result.intrinsicWidth, result.intrinsicHeight)
                    span.drawable.setResult(result)
                }
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        // Async replacement spans may grow after the placeholder was measured.
        // Size the native view for the entire last line, including font padding.
        val required = (layout?.height ?: return) + compoundPaddingTop + compoundPaddingBottom
        if (required > measuredHeight) {
            setMeasuredDimension(measuredWidthAndState, resolveSize(required, heightMeasureSpec))
        }
    }

    override fun setText(text: CharSequence?, type: BufferType?) {
        // Markwon rebinds the same Spanned when an async drawable changes size.
        // Explicitly notify the Compose parent even if TextView reused a layout.
        val drawableUpdate = text is Spanned && text === this.text
        super.setText(text, type)
        if (drawableUpdate) {
            requestLayout()
            if (onMathLayoutChanged != null) {
                removeCallbacks(notifyMathLayout)
                postOnAnimation(notifyMathLayout)
            }
        }
    }
}

private fun closingPunctuationEnd(text: CharSequence, from: Int): Int {
    var end = from
    if (end < text.length && text[end] == '\u2060') end++
    while (end < text.length && text[end] in "，。、；：！？,.!?;:)]}）】》〉」』’”") end++
    return end
}

private data class MarkdownBinding(val markwon: Markwon, val markdown: String)

internal fun setStreamingMarkdown(markwon: Markwon, textView: TextView, markdown: String) {
    val previousBinding = textView.tag as? MarkdownBinding
    if (previousBinding?.markwon === markwon && previousBinding.markdown == markdown) return

    val rendered = SpannableStringBuilder(markwon.toMarkdown(markdown))
    // Android can otherwise keep a replacement span attached to the preceding CJK
    // word, even when the complete formula is wider than the remaining line.
    // Break opportunities live OUTSIDE the span: the TeX source stays intact.
    rendered.getSpans(0, rendered.length, JLatexAsyncDrawableSpan::class.java)
        .sortedByDescending { rendered.getSpanStart(it) }
        .forEach { span ->
            val start = rendered.getSpanStart(span)
            val end = rendered.getSpanEnd(span)
            val flags = rendered.getSpanFlags(span)
            val breakPosition = closingPunctuationEnd(rendered, end)
            val breakAfter = breakPosition < rendered.length && !rendered[breakPosition].isWhitespace()
            val breakBefore = start > 0 && !rendered[start - 1].isWhitespace()
            rendered.removeSpan(span)
            if (breakAfter) rendered.insert(breakPosition, "\u200B")
            // Android treats a ReplacementSpan boundary as breakable even before
            // CJK closing punctuation. A word joiner keeps that punctuation attached.
            if (breakPosition > end) rendered.insert(end, "\u2060")
            if (breakBefore) rendered.insert(start, "\u200B")
            val offset = if (breakBefore) 1 else 0
            rendered.setSpan(span, start + offset, end + offset, flags)
        }
    val previous = textView.text as? Spanned
    if (previousBinding?.markwon === markwon && previous != null) {
        val reusable = previous.getSpans(0, previous.length, JLatexAsyncDrawableSpan::class.java)
            .groupBy { it.javaClass to it.drawable.destination }
            .mapValues { (_, spans) -> ArrayDeque(spans) }
        rendered.getSpans(0, rendered.length, JLatexAsyncDrawableSpan::class.java).forEach { span ->
            val retained = reusable[span.javaClass to span.drawable.destination]?.removeFirstOrNull()
            if (retained != null) {
                val start = rendered.getSpanStart(span)
                val end = rendered.getSpanEnd(span)
                val flags = rendered.getSpanFlags(span)
                rendered.removeSpan(span)
                rendered.setSpan(retained, start, end, flags)
            }
        }
    }
    markwon.setParsedMarkdown(textView, rendered)
    textView.tag = MarkdownBinding(markwon, markdown)
}
