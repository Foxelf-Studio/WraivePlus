package moye.wear.wraive.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import moye.wear.wraive.ui.theme.LocalScreenRound
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Decide ownership at the start of a drag. A fling reaching the edge never
 * turns into a new outer-list gesture. */
internal class ReasoningEdgeScroll(
    private val watch: Boolean,
    private val scope: CoroutineScope,
    private val reduceMotion: Boolean
) : NestedScrollConnection {
    private var atTop = false
    private var atBottom = false
    private var handedOff = false
    private var impacted = false
    private var returning: Job? = null
    var height = 1
    var stretch by mutableFloatStateOf(0f)
        private set

    fun beginGesture(top: Boolean, bottom: Boolean) {
        atTop = top
        atBottom = bottom
        handedOff = false
        impacted = false
    }

    private fun release() {
        if (stretch == 0f || returning?.isActive == true) return
        returning = scope.launch {
            animate(stretch, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = 380f)) { value, _ ->
                stretch = value
            }
        }
    }

    private fun pull(delta: Float) {
        if (reduceMotion || delta == 0f) return
        returning?.cancel()
        val distance = delta / height.coerceAtLeast(1)
        stretch = (stretch + distance * 0.32f).coerceIn(-0.09f, 0.09f)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (handedOff) return Offset.Zero
        if (consumed.y != 0f) {
            atTop = false
            atBottom = false
            release()
        }
        val dy = available.y
        if (dy == 0f) return Offset.Zero
        if (watch && source == NestedScrollSource.UserInput &&
            ((dy > 0f && atTop) || (dy < 0f && atBottom))) {
            handedOff = true
            release()
            return Offset.Zero
        }
        if (source == NestedScrollSource.UserInput) {
            pull(dy)
        } else if (!impacted) {
            impacted = true
            pull(dy)
            release()
        }
        return Offset(0f, dy)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        release()
        return Velocity.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (handedOff) return Velocity.Zero
        if (!impacted && returning?.isActive != true) pull(available.y * 0.025f)
        release()
        return Velocity(0f, available.y)
    }
}

@Composable
private fun Modifier.reasoningEdges(list: LazyListState, watch: Boolean): Modifier {
    val scope = rememberCoroutineScope()
    val reduced = LocalReduceMotion.current
    val edge = remember(list, watch, reduced) { ReasoningEdgeScroll(watch, scope, reduced) }
    return this.onSizeChanged { edge.height = it.height }
        .pointerInput(edge) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                edge.beginGesture(!list.canScrollBackward, !list.canScrollForward)
            }
        }
        .nestedScroll(edge)
        .graphicsLayer {
            val amount = edge.stretch
            transformOrigin = TransformOrigin(0.5f, if (amount > 0f) 0f else 1f)
            scaleY = 1f + abs(amount)
        }
}

/** Keep the outer message key and height stable even for very long explanations. */
@Composable
internal fun ExpandedReasoning(reasoning: String, reveal: Boolean = false, controlSpace: Dp = 0.dp) {
    val chunks = remember(reasoning) { splitReasoning(reasoning) }
    val starts = remember(chunks) {
        chunks.runningFold(0) { offset, chunk -> offset + chunk.length }
    }
    val list = rememberLazyListState()
    val scheme = MaterialTheme.colorScheme
    val configuration = LocalConfiguration.current
    val round = LocalScreenRound.current
    val screenHeight = with(LocalDensity.current) {
        (configuration.screenHeightDp * configuration.densityDpi / 160f).toDp()
    }
    val watch = round || configuration.screenWidthDp.toFloat() / configuration.screenHeightDp in 0.8f..1.25f
    val maxHeight = minOf(screenHeight * (if (watch) 0.8f else 0.55f),
        (screenHeight - controlSpace).coerceAtLeast(1.dp))
    // Keep the first and last lines away from the narrow ends of a round screen.
    val edge = if (round) screenHeight * 0.11f else if (watch) screenHeight * 0.09f else 6.dp
    val revealInset = maxOf(controlSpace, (screenHeight - maxHeight) / 2)
    val topPadding = maxOf(6.dp, edge - (screenHeight - revealInset - maxHeight))
    val bottomPadding = maxOf(6.dp, edge - revealInset)
    val requester = remember { BringIntoViewRequester() }
    val clearance = with(LocalDensity.current) { revealInset.toPx() }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    // Include the floating controls only in this one-time reveal request.
    LaunchedEffect(requester, panelSize != IntSize.Zero) {
        if (reveal && panelSize != IntSize.Zero) {
            requester.bringIntoView(Rect(0f, 0f, panelSize.width.toFloat(), panelSize.height + clearance))
        }
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = if (LocalScreenRound.current) 10.dp else 0.dp)
        .onSizeChanged { panelSize = it }.bringIntoViewRequester(requester).clip(RoundedCornerShape(12.dp))
        .background(scheme.surfaceContainer)) {
        LazyColumn(
            state = list,
            overscrollEffect = null,
            contentPadding = PaddingValues(start = 8.dp, end = 16.dp, top = topPadding, bottom = bottomPadding),
            modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight)
                .reasoningEdges(list, watch).testTag("reasoning-scroll")
        ) {
            items(chunks.size) { index ->
                SelectionContainer {
                    Text(chunks[index].removeSuffix("\n"), style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant)
                }
            }
        }
        Canvas(Modifier.matchParentSize().padding(end = 8.dp, top = topPadding, bottom = bottomPadding)
            .wrapContentWidth(Alignment.End).width(3.dp)
            .testTag("reasoning-scrollbar")) {
            if (!list.canScrollForward && !list.canScrollBackward) return@Canvas
            val info = list.layoutInfo
            val viewport = info.viewportEndOffset - info.afterContentPadding
            val first = info.visibleItemsInfo.firstOrNull { it.offset + it.size > 0 } ?: return@Canvas
            val last = info.visibleItemsInfo.lastOrNull { it.offset < viewport } ?: return@Canvas
            if (info.totalItemsCount != chunks.size || viewport <= 0) return@Canvas

            // A lazy list only measures visible chunks. A one-line tail cannot
            // tell us how tall the rest is. Use the measured proportion for a
            // single chunk and a stable thumb for multi-chunk text.
            val minimum = min(10.dp.toPx(), size.height)
            val thumb = if (chunks.size == 1) {
                (size.height * viewport / first.size.coerceAtLeast(1)).coerceIn(minimum, size.height)
            } else minimum

            // Weight the hidden portions by source length, not by chunk count.
            val before = starts[first.index] + chunks[first.index].length *
                (-first.offset.toFloat() / first.size.coerceAtLeast(1)).coerceIn(0f, 1f)
            val after = reasoning.length - starts[last.index + 1] + chunks[last.index].length *
                ((last.offset + last.size - viewport).toFloat() / last.size.coerceAtLeast(1)).coerceIn(0f, 1f)
            val progress = when {
                !list.canScrollBackward -> 0f
                !list.canScrollForward -> 1f
                else -> before / (before + after).coerceAtLeast(0.001f)
            }
            val top = (size.height - thumb) * progress
            drawRect(scheme.outlineVariant)
            drawRect(scheme.primary, topLeft = Offset(0f, top),
                size = androidx.compose.ui.geometry.Size(size.width, thumb))
        }
    }
}

/** Passive preview with a bounded text window. */
@Composable
internal fun ReasoningStreamPanel(reasoning: String, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val round = LocalScreenRound.current
    val reduceMotion = LocalReduceMotion.current
    val style = MaterialTheme.typography.bodySmall
    val lineHeight = style.lineHeight.takeIf { it.isSp && it.value > 0f }
        ?: ((style.fontSize.takeIf { it.isSp } ?: 14.sp) * 1.45f)
    val linePx = with(density) { lineHeight.toPx() }
    // displayScale changes LocalDensity, but the physical screen does not change size.
    val physicalDensity = configuration.densityDpi / 160f
    val screenWidthPx = configuration.screenWidthDp * physicalDensity
    val screenHeightPx = configuration.screenHeightDp * physicalDensity
    val rows = reasoningPreviewRows(round, screenHeightPx, linePx)
    val maxHeight = with(density) { (rows * linePx).toDp() }
    val textWindow = remember { ReasoningPreviewWindow() }
    val tail = remember(reasoning) { textWindow.update(reasoning) }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    var slideRequest by remember { mutableIntStateOf(0) }
    var slide by remember { mutableFloatStateOf(0f) }
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val barColor = MaterialTheme.colorScheme.outlineVariant
    val marginPx = with(density) { 4.dp.toPx() }
    val timelineInsetPx = with(density) { 12.dp.toPx() }

    LaunchedEffect(slideRequest, reduceMotion) {
        if (reduceMotion) slide = 0f
        else if (slide > 0f) {
            val request = slideRequest
            animate(slide, 0f, animationSpec = tween(140, easing = LinearOutSlowInEasing)) { value, _ ->
                if (request == slideRequest) slide = value
            }
        }
    }

    BoxWithConstraints(
        modifier.fillMaxWidth().heightIn(max = maxHeight)
            .onGloballyPositioned { bounds = it.boundsInRoot() }
            .clipToBounds()
            .testTag("reasoning-stream-panel")
    ) {
        val availableWidth = constraints.maxWidth.toFloat()
        val insets = reasoningPreviewInsets(
            round, screenWidthPx, screenHeightPx, availableWidth, bounds,
            marginPx, timelineInsetPx
        )
        val hasReadableWidth = availableWidth - insets.first - insets.second >= with(density) { 12.dp.toPx() }
        Box(Modifier.fillMaxWidth().graphicsLayer { alpha = if (hasReadableWidth) 1f else 0f }.padding(
            start = with(density) { insets.first.toDp() },
            end = with(density) { insets.second.toDp() }
        )) {
            Canvas(Modifier.matchParentSize().wrapContentWidth(Alignment.Start).width(2.dp)
                .testTag("reasoning-stream-bar")) {
                val stroke = 2.dp.toPx()
                val fade = min(linePx * 0.35f, size.height * 0.4f)
                drawLine(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        (fade / size.height.coerceAtLeast(1f)) to barColor,
                        (1f - fade / size.height.coerceAtLeast(1f)) to barColor,
                        1f to Color.Transparent
                    ),
                    start = Offset(stroke / 2f, stroke / 2f),
                    end = Offset(stroke / 2f, (size.height - stroke / 2f).coerceAtLeast(stroke / 2f)),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
            Text(
                text = tail,
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .padding(start = 10.dp)
                    .wrapContentHeight(align = Alignment.Bottom, unbounded = true)
                    .graphicsLayer { translationY = slide }
                    .testTag("reasoning-stream-text")
                    .clearAndSetSemantics { },
                style = style.copy(lineHeight = lineHeight),
                color = textColor,
                onTextLayout = { layout ->
                    val growth = textWindow.measured(layout)
                    // Offset in the measurement frame so the new line cannot flash
                    // at its destination before the animation starts. Animate only
                    // overflow, carrying unfinished movement across burst updates.
                    val overflow = (layout.size.height - rows * linePx).coerceAtLeast(0f)
                    if (!reduceMotion && growth >= linePx * 0.8f && overflow > 0f) {
                        slide = min(slide + growth, min(overflow, rows * linePx))
                        slideRequest++
                    } else if ((growth < 0 || overflow == 0f) && slide > 0f) {
                        slide = 0f
                        slideRequest++
                    }
                }
            )
        }
    }
}

internal fun reasoningPreviewRows(round: Boolean, screenHeightPx: Float, lineHeightPx: Float): Int =
    min(if (round) 3 else 5, floor(screenHeightPx * 0.30f / lineHeightPx).toInt().coerceAtLeast(1))

internal fun reasoningPreviewInsets(
    round: Boolean, screenWidth: Float, screenHeight: Float, width: Float, bounds: Rect?,
    margin: Float, timelineInset: Float
): Pair<Float, Float> {
    if (!round) return margin to margin
    val radius = min(screenWidth, screenHeight) / 2f
    val centerX = screenWidth / 2f
    val centerY = screenHeight / 2f
    val fallbackHalfWidth = screenWidth * 0.33f
    val panelLeft = bounds?.left ?: ((screenWidth - width) / 2f)
    val farY = bounds?.let { max(abs(it.top - centerY), abs(it.bottom - centerY)) }
    // Only wholly off-screen/unknown items use the fallback. A partly visible
    // window at the pole has no rectangular safe chord and its text is hidden.
    val offscreen = bounds == null || bounds.bottom <= centerY - radius || bounds.top >= centerY + radius
    val halfWidth = if (!offscreen && farY != null) {
        min(sqrt((radius * radius - farY * farY).coerceAtLeast(0f)), fallbackHalfWidth)
    } else fallbackHalfWidth
    if (halfWidth <= margin) {
        val left = (centerX - panelLeft).coerceIn(0f, width)
        return left to (width - left)
    }
    val left = max(margin, centerX - halfWidth + margin - panelLeft)
    val right = max(margin, panelLeft + width - min(centerX + halfWidth - margin, screenWidth - timelineInset))
    return left.coerceAtMost((width - margin).coerceAtLeast(0f)) to
        right.coerceAtMost((width - left - 1f).coerceAtLeast(0f))
}

/** Keep the truncation boundary on an already measured visual line. */
private class ReasoningPreviewWindow {
    private var start = 0
    private var previousLength = 0
    private var layout: TextLayoutResult? = null
    private var removedHeight = 0f

    fun update(source: String): String {
        if (source.length < previousLength || start > source.length) {
            start = 0
            layout = null
            removedHeight = 0f
        }
        if (source.length - start > PREVIEW_CHARS + PREVIEW_STEP) {
            val measured = layout
            val desiredOffset = source.length - start - PREVIEW_CHARS
            val line = measured?.let { result ->
                (1 until result.lineCount).firstOrNull { result.getLineStart(it) >= desiredOffset }
            }
            if (measured != null && line != null) {
                start += measured.getLineStart(line)
                removedHeight += measured.getLineTop(line)
            } else {
                val suffix = reasoningPreviewTail(source)
                start = source.length - suffix.length
                layout = null
            }
        }
        previousLength = source.length
        return source.substring(start)
    }

    fun measured(current: TextLayoutResult): Float {
        val previous = layout
        val growth = if (previous != null && previous.size.width == current.size.width) {
            current.size.height - previous.size.height + removedHeight
        } else 0f
        removedHeight = 0f
        layout = current
        return growth
    }
}

// A watch shows only 3–5 lines. Bound text shaping even for a long, unbroken stream.
private const val PREVIEW_CHARS = 200
private const val PREVIEW_STEP = 48

/** Preserve whole lines and surrogate pairs where the window starts. */
internal fun reasoningPreviewTail(source: String): String {
    if (source.length <= PREVIEW_CHARS) return source
    // Advance in small batches so the beginning does not rewrap on every token.
    var start = ((source.length - PREVIEW_CHARS) / PREVIEW_STEP) * PREVIEW_STEP
    val newline = source.indexOf('\n', start)
    if (newline in start until min(start + 64, source.length - 144)) start = newline + 1
    if (start > 0 && source[start - 1].isHighSurrogate() && source[start].isLowSurrogate()) start++
    return source.substring(start)
}
