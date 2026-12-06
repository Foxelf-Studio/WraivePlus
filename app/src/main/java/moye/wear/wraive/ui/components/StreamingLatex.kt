package moye.wear.wraive.ui.components

import android.text.SpannableStringBuilder
import android.text.Spanned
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
