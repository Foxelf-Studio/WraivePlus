package moye.wear.wraive.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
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

/** A bounded, passive preview; full reasoning continues to use the outer chat list. */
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
    val tail = textWindow.update(reasoning)
    var bounds by remember { mutableStateOf<Rect?>(null) }
    var slideRequest by remember { mutableStateOf(0 to 0f) }
    val slide = remember { Animatable(0f) }
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val barColor = MaterialTheme.colorScheme.outlineVariant
    val marginPx = with(density) { 4.dp.toPx() }
    val timelineInsetPx = with(density) { 12.dp.toPx() }
    val fadePx = min(linePx * 0.35f, with(density) { 6.dp.toPx() })

    LaunchedEffect(slideRequest, reduceMotion) {
        if (reduceMotion) {
            slide.snapTo(0f)
        } else if (slideRequest.first > 0) {
            slide.snapTo(slideRequest.second)
            slide.animateTo(0f, tween(140))
        }
    }

    BoxWithConstraints(
        modifier.fillMaxWidth().heightIn(max = maxHeight)
            .onGloballyPositioned { bounds = it.boundsInRoot() }
            .graphicsLayer {
                clip = true
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                val fade = (fadePx / size.height.coerceAtLeast(1f)).coerceAtMost(0.4f)
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        fade to Color.White,
                        1f - fade to Color.White,
                        1f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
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
                    .graphicsLayer { translationY = slide.value }
                    .testTag("reasoning-stream-text")
                    .clearAndSetSemantics { },
                style = style.copy(lineHeight = lineHeight),
                color = textColor,
                onTextLayout = { layout ->
                    val growth = textWindow.measured(layout)
                    if (growth >= linePx * 0.8f) {
                        slideRequest = (slideRequest.first + 1) to min(growth, rows * linePx)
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
        if (source.length - start > 680) {
            val measured = layout
            val desiredOffset = source.length - start - 600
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

/** Keep roughly 600 UTF-16 units, preserving whole lines and surrogate pairs. */
internal fun reasoningPreviewTail(source: String): String {
    if (source.length <= 600) return source
    // Advance in small batches so the beginning does not rewrap on every token.
    var start = ((source.length - 600) / 80) * 80
    val newline = source.indexOf('\n', start)
    if (newline in start until min(start + 120, source.length - 240)) start = newline + 1
    if (start > 0 && source[start - 1].isHighSurrogate() && source[start].isLowSurrogate()) start++
    return source.substring(start)
}
