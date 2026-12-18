package moye.wear.wraive.ui.components

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.ext.tasklist.TaskListPlugin
import io.noties.markwon.html.HtmlPlugin
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin
import io.noties.markwon.image.AsyncDrawableScheduler
import moye.wear.wraive.ui.theme.linkColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val fencedSegmentRegex = Regex("```([^\\n`]*)\\n([\\s\\S]*?)(?:```|$)")
private val codeLiteralRegex = Regex("\\b(?:true|false|null|nil|None|[0-9]+(?:\\.[0-9]+)?)\\b")
private val codeKeywordRegex = Regex(
    "\\b(?:abstract|as|async|await|break|case|catch|class|const|continue|data|def|do|else|enum|extends|false|final|finally|for|fun|function|if|implements|import|in|interface|internal|is|let|new|null|object|override|package|private|protected|public|return|sealed|static|struct|super|suspend|switch|this|throw|true|try|typealias|typeof|val|var|void|when|while|with|yield)\\b"
)
private val codeStringRegex = Regex("\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'")
private val codeCommentRegex = Regex("(?m)//.*$|/\\*[\\s\\S]*?\\*/|(?m)^\\s*#.*$")

@Composable
internal fun MarkdownMessageText(text: String, color: Color) {
    val preparedState = rememberPreparedMarkdown(text)
    val prepared = preparedState.prepared
    if (prepared == null) {
        Text("…", color = color, maxLines = 1, overflow = TextOverflow.Clip)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        prepared.segments.forEach { segment ->
            when (segment.segment.kind) {
                MarkdownSegmentKind.MARKDOWN -> PreparedMarkdownBlockText(segment.blocks, color, preparedState.committedSource == text)
                MarkdownSegmentKind.CODE -> CodeCard(segment.segment.content, segment.segment.language)
                MarkdownSegmentKind.MERMAID -> MermaidCard(segment.segment.content)
            }
        }
    }
}

@Composable
private fun PreparedMarkdownBlockText(blocks: List<PreparedMarkdownBlock>, color: Color, committed: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { prepared ->
            when (val block = prepared.block) {
                is MarkdownBlock.Text -> if (block.markdown.isNotBlank()) {
                    NativeMarkdownTextPrepared(
                        markdown = block.markdown.takeIf { committed }.orEmpty(),
                        normalized = prepared.normalized.orEmpty(),
                        needsLatex = prepared.needsLatex,
                        color = color
                    )
                }
                is MarkdownBlock.Table -> {
                    val pages = paginateLargeTable(block.table)
                    if (pages.size > 1) {
                        pages.forEach { page ->
                            MarkdownTable(page.table, page.columnWidthsDp, page.first, page.last)
                        }
                    } else MarkdownTable(block.table)
                }
            }
        }
    }
}

@Composable
internal fun NativeMarkdownText(
    markdown: String,
    color: Color,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    textAlign: TextAlign = TextAlign.Start,
    inlineOnly: Boolean = false
) {
    val preparedState = rememberPreparedInlineMarkdown(markdown, inlineOnly)
    val prepared = preparedState.prepared
    if (prepared == null) {
        Text(
            text = "…",
            modifier = modifier.fillMaxWidth(),
            color = color,
            style = style,
            textAlign = textAlign,
            maxLines = 1,
            overflow = TextOverflow.Clip
        )
        return
    }
    NativeMarkdownTextPrepared(
        markdown = markdown.takeIf { preparedState.committedSource == markdown }.orEmpty(),
        normalized = prepared.normalized,
        needsLatex = prepared.needsLatex,
        color = color,
        modifier = modifier,
        style = style,
        textAlign = textAlign
    )
}

@Composable
private fun NativeMarkdownTextPrepared(
    markdown: String,
    normalized: String,
    needsLatex: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    textAlign: TextAlign = TextAlign.Start
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val textSize = style.fontSize
    val textSizePx = with(density) { textSize.toPx() }
    val textColor = color.toArgb()
    val linkColor = MaterialTheme.colorScheme.linkColor.toArgb()
    // JLatexMath draws thin glyphs; low-density panels make them look washed out,
    // so formulas render a little larger there. The body text keeps its size.
    val densityDpi = LocalConfiguration.current.densityDpi
    val latexScale = if (densityDpi <= 320) 1.2f else 1.08f
    val latexSizePx = textSizePx * latexScale
    val formulaPadding = if (needsLatex) with(density) { 1.dp.roundToPx() } else 0
    val markwon = remember(latexSizePx, textColor, needsLatex) {
        cachedNativeMarkwon(context, latexSizePx, textColor, needsLatex)
    }
    val cacheable = remember(markdown) {
        !markdown.contains("![") && !markdown.contains("<img", ignoreCase = true)
    }
    var previewFormula by remember { mutableStateOf<FormulaPreview?>(null) }
    val mathLayout = remember { mutableIntStateOf(0) }
    AndroidView(
        factory = { viewContext ->
            MarkdownTextView(viewContext).apply {
                setTextColor(textColor)
                setLinkTextColor(linkColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize.value)
                includeFontPadding = false
                setLineSpacing(0f, 1.08f)
                setTextIsSelectable(true)
            }
        },
        update = { textView ->
            textView.onMathLayoutChanged = if (needsLatex) ({ mathLayout.intValue++ }) else null
            textView.onFormulaClick = { source ->
                previewFormula = FormulaPreview(source, latexSizePx, textColor)
            }
            textView.setTextColor(textColor)
            textView.setLinkTextColor(linkColor)
            textView.includeFontPadding = needsLatex
            // Replacement-span metrics can round a pixel shorter than the math drawable.
            textView.setPadding(0, formulaPadding, 0, formulaPadding)
            textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx)
            textView.setTypeface(null, if ((style.fontWeight ?: FontWeight.Normal) >= FontWeight.SemiBold) {
                android.graphics.Typeface.BOLD
            } else android.graphics.Typeface.NORMAL)
            textView.gravity = when (textAlign) {
                TextAlign.Center -> Gravity.CENTER_HORIZONTAL
                TextAlign.End, TextAlign.Right -> Gravity.END
                else -> Gravity.START
            }
            when {
                needsLatex -> setStreamingMarkdown(markwon, textView, normalized)
                cacheable -> setCachedMarkdown(markwon, textView, normalized)
                else -> setStreamingMarkdown(markwon, textView, normalized)
            }
        },
        onReset = null,
        onRelease = {
            it.onMathLayoutChanged = null
            it.onFormulaClick = null
            AsyncDrawableScheduler.unschedule(it)
        },
        modifier = modifier.fillMaxWidth().then(if (!needsLatex) Modifier else Modifier.layout { child, constraints ->
            // Measure again when Markwon resolves a span while the chat is being
            // relaid out. Reading in measure invalidates only this cell and its row.
            mathLayout.intValue
            val placeable = child.measure(constraints)
            layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
        })
    )
    previewFormula?.let { formula -> FormulaViewer(formula) { previewFormula = null } }
}

// JLatexMath 0.2 mutates process-wide macro/font tables while parsing. Use one
// process-wide worker: the plugin's default is a cached pool per renderer, and a
// parser exception leaves Markwon's raw-TeX placeholder on screen.
internal val latexRenderExecutor by lazy {
    java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "Wraive-LaTeX").apply { isDaemon = true }
    }
}

internal fun createNativeMarkwon(
    context: Context,
    textSizePx: Float,
    textColor: Int,
    latexExecutor: java.util.concurrent.ExecutorService? = null
): Markwon {
    // Rendering must work even when a host did not run the library's ContentProvider.
    ru.noties.jlatexmath.JLatexMathAndroid.init(context.applicationContext)
    return Markwon.builder(context)
        .usePlugin(MarkwonInlineParserPlugin.create())
        .usePlugin(TablePlugin.create(context))
        .usePlugin(StrikethroughPlugin.create())
        .usePlugin(TaskListPlugin.create(context))
        .usePlugin(HtmlPlugin.create())
        .usePlugin(SoftBreakAddsNewLinePlugin.create())
        .usePlugin(StreamingLatexPlugin(JLatexMathPlugin.create(textSizePx) { builder ->
            builder.inlinesEnabled(true)
            builder.executorService(latexExecutor ?: latexRenderExecutor)
            builder.theme().textColor(textColor)
        }))
        .build()
}

/**
 * Building Markwon is expensive and the same configuration is shared by every message bubble.
 * Keep a few instances so scrolling through images and long replies does not rebuild the parser
 * for each item that enters the viewport.
 */
private val markwonCache = LruCache<String, Markwon>(4)

private fun cachedNativeMarkwon(
    context: Context,
    textSizePx: Float,
    textColor: Int,
    latex: Boolean
): Markwon {
    val key = if (latex) "$textSizePx:$textColor" else "plain"
    markwonCache.get(key)?.let { return it }
    val markwon = if (latex) {
        createNativeMarkwon(context.applicationContext, textSizePx, textColor)
    } else {
        createPlainMarkwon(context.applicationContext)
    }
    markwonCache.put(key, markwon)
    return markwon
}

/** Markwon without the LaTeX plugin is markedly cheaper for the common case of plain replies. */
private fun createPlainMarkwon(context: Context): Markwon = Markwon.builder(context)
    .usePlugin(MarkwonInlineParserPlugin.create())
    .usePlugin(TablePlugin.create(context))
    .usePlugin(StrikethroughPlugin.create())
    .usePlugin(TaskListPlugin.create(context))
    .usePlugin(HtmlPlugin.create())
    .usePlugin(SoftBreakAddsNewLinePlugin.create())
    .build()

private class ParsedMarkdown(val source: String, val text: Spanned)

/** Parsed plain markdown survives list items leaving the viewport, so scrolling back is cheap. */
private val parsedMarkdownCache = LruCache<String, ParsedMarkdown>(8)

private fun setCachedMarkdown(markwon: Markwon, textView: TextView, markdown: String) {
    val key = "${markdown.length}:${markdown.hashCode()}"
    val cached = parsedMarkdownCache.get(key)
    val rendered: Spanned = if (cached != null && cached.source == markdown) {
        cached.text
    } else {
        val parsed = SpannableStringBuilder(markwon.toMarkdown(markdown))
        parsedMarkdownCache.put(key, ParsedMarkdown(markdown, parsed))
        parsed
    }
    if (textView.tag !== rendered) {
        markwon.setParsedMarkdown(textView, rendered)
        textView.tag = rendered
    }
}

@Composable
private fun CodeCard(source: String, language: String) {
    val keywordColor = MaterialTheme.colorScheme.tertiary
    val literalColor = MaterialTheme.colorScheme.secondary
    val commentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
    val numberColor = MaterialTheme.colorScheme.primary
    val highlighted = rememberHighlightedCode(
        source, keywordColor, literalColor, commentColor, numberColor
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (language.isNotBlank()) {
            Text(
                text = language.lowercase(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            text = highlighted ?: AnnotatedString(source),
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.horizontalScroll(rememberScrollState())
        )
    }
}

@Composable
private fun rememberHighlightedCode(
    source: String,
    keywordColor: Color,
    literalColor: Color,
    commentColor: Color,
    numberColor: Color
): AnnotatedString? {
    if (!requiresBackgroundMarkdownPreparation(source.length)) {
        return remember(source, keywordColor, literalColor, commentColor, numberColor) {
            highlightCode(source, keywordColor, literalColor, commentColor, numberColor)
        }
    }
    val result = produceState<HighlightedCode?>(
        null, source, keywordColor, literalColor, commentColor, numberColor
    ) {
        value = withContext(Dispatchers.Default) {
            HighlightedCode(
                source,
                keywordColor,
                literalColor,
                commentColor,
                numberColor,
                highlightCode(source, keywordColor, literalColor, commentColor, numberColor)
            )
        }
    }.value
    return result?.takeIf {
        it.source == source && it.keywordColor == keywordColor && it.literalColor == literalColor &&
            it.commentColor == commentColor && it.numberColor == numberColor
    }?.annotated
}

private data class HighlightedCode(
    val source: String,
    val keywordColor: Color,
    val literalColor: Color,
    val commentColor: Color,
    val numberColor: Color,
    val annotated: AnnotatedString
)

@Composable
private fun MermaidCard(source: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(8.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Mermaid",
                color = MaterialTheme.colorScheme.tertiary,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = source,
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.horizontalScroll(rememberScrollState())
            )
        }
    }
}

internal data class MarkdownSegment(
    val content: String,
    val kind: MarkdownSegmentKind,
    val language: String = ""
)

internal enum class MarkdownSegmentKind { MARKDOWN, CODE, MERMAID }

internal fun splitFencedSegments(text: String): List<MarkdownSegment> {
    val result = mutableListOf<MarkdownSegment>()
    var cursor = 0
    fencedSegmentRegex.findAll(text).forEach { match ->
        if (match.range.first > cursor) {
            result += MarkdownSegment(text.substring(cursor, match.range.first), MarkdownSegmentKind.MARKDOWN)
        }
        val language = match.groupValues[1].trim()
        val content = match.groupValues[2].trimEnd()
        result += MarkdownSegment(
            content = content,
            kind = if (language.equals("mermaid", ignoreCase = true)) {
                MarkdownSegmentKind.MERMAID
            } else {
                MarkdownSegmentKind.CODE
            },
            language = language
        )
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        result += MarkdownSegment(text.substring(cursor), MarkdownSegmentKind.MARKDOWN)
    }
    return result.filter { it.content.isNotBlank() }
}

internal fun highlightCode(
    source: String,
    keywordColor: Color,
    literalColor: Color,
    commentColor: Color,
    numberColor: Color
): AnnotatedString {
    val builder = AnnotatedString.Builder(source)
    fun add(pattern: Regex, color: Color, weight: FontWeight? = null) {
        pattern.findAll(source).forEach { match ->
            builder.addStyle(
                SpanStyle(color = color, fontWeight = weight),
                match.range.first,
                match.range.last + 1
            )
        }
    }
    add(codeLiteralRegex, numberColor)
    add(codeKeywordRegex, keywordColor, FontWeight.SemiBold)
    add(codeStringRegex, literalColor)
    add(codeCommentRegex, commentColor)
    return builder.toAnnotatedString()
}

private data class PreparedSource(val source: String, val prepared: PreparedMarkdown)
private data class PreparedInlineSource(val source: String, val inlineOnly: Boolean, val prepared: PreparedInlineMarkdown)
private data class PreparedMarkdownState(val prepared: PreparedMarkdown?, val committedSource: String)
private data class PreparedInlineState(val prepared: PreparedInlineMarkdown?, val committedSource: String)

@Composable
private fun rememberPreparedMarkdown(source: String): PreparedMarkdownState {
    if (!requiresBackgroundMarkdownPreparation(source.length)) {
        return remember(source) { PreparedMarkdownState(cachedPreparedMarkdown(source), source) }
    }
    val cached = remember(source) { findCachedPreparedMarkdown(source) }
    val result = produceState(cached?.let { PreparedSource(source, it) }, source) {
        value = PreparedSource(source, withContext(Dispatchers.Default) {
            cachedPreparedMarkdown(source)
        })
    }.value
    return if (result == null) PreparedMarkdownState(null, "") else PreparedMarkdownState(
        result.prepared,
        if (result.source == source) source else result.source
    )
}

@Composable
private fun rememberPreparedInlineMarkdown(source: String, inlineOnly: Boolean): PreparedInlineState {
    if (!requiresBackgroundMarkdownPreparation(source.length)) {
        return remember(source, inlineOnly) { PreparedInlineState(cachedPreparedInlineMarkdown(source, inlineOnly), source) }
    }
    val cached = remember(source, inlineOnly) { findCachedPreparedInlineMarkdown(source, inlineOnly) }
    val result = produceState(cached?.let { PreparedInlineSource(source, inlineOnly, it) }, source, inlineOnly) {
        value = PreparedInlineSource(source, inlineOnly, withContext(Dispatchers.Default) {
            cachedPreparedInlineMarkdown(source, inlineOnly)
        })
    }.value
    return if (result == null) PreparedInlineState(null, "") else PreparedInlineState(
        result.prepared,
        if (result.source == source && result.inlineOnly == inlineOnly) source else result.source
    )
}
