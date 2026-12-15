package moye.wear.wraive.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.ColorUtils
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import moye.wear.wraive.ui.navigation.SwipeBackGuard
import moye.wear.wraive.ui.tr
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.JLatexMathDrawable
import kotlin.math.min
import kotlin.math.sqrt

internal data class FormulaPreview(val source: String, val textSizePx: Float, val color: Int)

internal const val FORMULA_MIN_ZOOM = 1f
internal const val FORMULA_MAX_ZOOM = 8f
internal val FORMULA_CONTROL_SIZE = 35.2.dp // 80% of the original 44dp.
internal val FORMULA_CONTROL_GAP = 12.8.dp // Keeps adjacent centers at least 48dp apart.

/** Pan is in screen pixels, independent of the fit scale and the drawable's intrinsic bounds. */
internal data class FormulaViewport(val zoom: Float = FORMULA_MIN_ZOOM, val pan: Offset = Offset.Zero)

/**
 * Initial/reset framing only. The formula's actual aspect ratio fits inside the round screen;
 * this is NOT a drawing clip or a panning boundary. Controls overlay the infinite formula plane.
 */
internal fun formulaResetScale(content: Size, screen: Size, roundScreen: Boolean, padding: Float): Float {
    if (!content.width.isFinite() || !content.height.isFinite() ||
        content.width <= 0f || content.height <= 0f || screen.width <= 0f || screen.height <= 0f
    ) return 1f
    val width = (screen.width - padding * 2f).coerceAtLeast(1f)
    val height = (screen.height - padding * 2f).coerceAtLeast(1f)
    return if (roundScreen) {
        min(width, height) / kotlin.math.hypot(content.width, content.height)
    } else min(width / content.width, height / content.height)
}

internal fun clampFormulaZoom(zoom: Float): Float = when {
    zoom.isNaN() -> FORMULA_MIN_ZOOM
    else -> zoom.coerceIn(FORMULA_MIN_ZOOM, FORMULA_MAX_ZOOM)
}

/**
 * detectTransformGestures supplies the previous centroid plus a screen-space pan delta. Preserve
 * the content point under that centroid after the clamped zoom, then apply UNBOUNDED pan.
 * Even at reset zoom, users can move any part of a formula to the center of a round display.
 */
internal fun transformFormulaViewport(
    current: FormulaViewport,
    zoomChange: Float,
    panChange: Offset,
    centroid: Offset,
    viewport: Rect
): FormulaViewport {
    val oldZoom = clampFormulaZoom(current.zoom)
    val factor = if (zoomChange.isNaN() || zoomChange <= 0f) 1f else zoomChange
    val nextZoom = clampFormulaZoom(oldZoom * factor)
    val ratio = nextZoom / oldZoom
    val nextPan = current.pan * ratio + (centroid - viewport.center) * (1f - ratio) + panChange
    return FormulaViewport(nextZoom, Offset(
        if (nextPan.x.isFinite()) nextPan.x else current.pan.x,
        if (nextPan.y.isFinite()) nextPan.y else current.pan.y
    ))
}

/** Redraw glyphs at the destination scale; never resize the drawable or cache a rasterized frame. */
internal fun drawFormulaVector(
    canvas: android.graphics.Canvas,
    drawable: JLatexMathDrawable,
    bounds: Rect,
    fit: Float,
    viewport: FormulaViewport
) {
    val saveCount = canvas.save()
    try {
        // No fit-area clip: the physical display is the only viewport. Off-screen glyphs
        // remain in the formula and can be brought back by freely panning in any direction.
        canvas.translate(bounds.center.x + viewport.pan.x, bounds.center.y + viewport.pan.y)
        canvas.scale(fit * viewport.zoom, fit * viewport.zoom)
        canvas.translate(-drawable.intrinsicWidth / 2f, -drawable.intrinsicHeight / 2f)
        drawable.draw(canvas)
    } finally {
        canvas.restoreToCount(saveCount)
    }
}

private sealed interface FormulaLoadState {
    data object Loading : FormulaLoadState
    data class Ready(val drawable: JLatexMathDrawable) : FormulaLoadState
    data object Failed : FormulaLoadState
}

/** A viewer owns its drawable: message spans and their width-dependent bounds are never mutated. */
@Composable
internal fun FormulaViewer(formula: FormulaPreview, onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val background = MaterialTheme.colorScheme.background
    val backgroundArgb = background.toArgb()
    val fallbackInk = MaterialTheme.colorScheme.onBackground.toArgb()
    // A user bubble may have light ink on a light theme's dark primaryContainer. Do not retain
    // unreadable bubble colors when moving the formula onto the full-screen viewer background.
    val ink = remember(formula.color, backgroundArgb, fallbackInk) {
        val opaqueInk = ColorUtils.setAlphaComponent(formula.color, 255)
        if (ColorUtils.calculateContrast(opaqueInk, backgroundArgb) >= 4.5) opaqueInk else fallbackInk
    }
    val loadState by produceState<FormulaLoadState>(FormulaLoadState.Loading, formula, ink, context) {
        value = FormulaLoadState.Loading
        // Never close this dispatcher: NativeMarkdown owns the single process-wide parser worker.
        val result = withContext(latexRenderExecutor.asCoroutineDispatcher()) {
            runCatching {
                JLatexMathAndroid.init(context)
                JLatexMathDrawable.builder(normalizeFormula(formula.source))
                    .textSize(formula.textSizePx.takeIf { it.isFinite() && it > 0f } ?: 24f)
                    .color(ink)
                    .build()
                    .also { drawable ->
                        check(drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0)
                        drawable.setBounds(0, 0, drawable.intrinsicWidth, drawable.intrinsicHeight)
                    }
            }
        }
        value = result.fold(onSuccess = { FormulaLoadState.Ready(it) }, onFailure = { FormulaLoadState.Failed })
    }
    DisposableEffect(Unit) {
        SwipeBackGuard.lock()
        onDispose { SwipeBackGuard.unlock() }
    }
    val dismiss by rememberUpdatedState(onDismiss)
    val title = tr("公式查看器")
    val closeLabel = tr("关闭公式")
    val formulaLabel = tr("公式")
    val roundScreen = LocalConfiguration.current.isScreenRound
    val density = LocalDensity.current
    val edgePadding = with(density) { 12.dp.toPx() }
    var canvasSize by remember { mutableStateOf(Size.Zero) }
    val buttonRadius = with(density) { FORMULA_CONTROL_SIZE.toPx() / 2f }
    val controlsGap = with(density) { FORMULA_CONTROL_GAP.toPx() }
    val controlsEdge = with(density) { 8.dp.toPx() }
    // Include square touch-target corners, not just the circular visible controls,
    // so the full hit areas remain usable on a small round watch.
    val controlsBottom = if (roundScreen && canvasSize.width > 0f) {
        val safeRadius = (min(canvasSize.width, canvasSize.height) / 2f - controlsEdge / 2f).coerceAtLeast(0f)
        val rowHalfWidth = buttonRadius * 3f + controlsGap
        val maxCornerY = sqrt((safeRadius * safeRadius - rowHalfWidth * rowHalfWidth).coerceAtLeast(0f))
        maxOf(controlsEdge, canvasSize.height / 2f - maxCornerY)
    } else controlsEdge
    val viewportBounds = Rect(Offset.Zero, canvasSize)
    val drawable = (loadState as? FormulaLoadState.Ready)?.drawable
    val intrinsicSize = drawable?.let { Size(it.intrinsicWidth.toFloat(), it.intrinsicHeight.toFloat()) } ?: Size.Zero
    val fit = formulaResetScale(intrinsicSize, canvasSize, roundScreen, edgePadding)
    var viewport by remember(formula, canvasSize) { mutableStateOf(FormulaViewport()) }
    val ready = drawable != null && canvasSize.width > 0f && canvasSize.height > 0f
    val zoomDescription = when {
        ready -> "${(viewport.zoom * 100).toInt()}%"
        loadState is FormulaLoadState.Failed -> tr("公式加载失败")
        else -> tr("正在加载公式…")
    }

    Dialog(
        onDismissRequest = { dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(background)
                .testTag("formula-viewer")
                .semantics { paneTitle = title }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("formula-viewer-canvas")
                    .onSizeChanged { canvasSize = Size(it.width.toFloat(), it.height.toFloat()) }
                    .semantics {
                        contentDescription = formulaLabel
                        stateDescription = zoomDescription
                    }
                    .pointerInput(formula, ready, canvasSize) {
                        detectTapGestures(
                            onDoubleTap = { position ->
                                if (ready) {
                                    viewport = if (viewport.zoom > 1.01f) FormulaViewport() else {
                                        transformFormulaViewport(viewport, 2.5f, Offset.Zero, position, viewportBounds)
                                    }
                                }
                            }
                        )
                    }
                    .pointerInput(formula, ready, canvasSize) {
                        if (ready) detectTransformGestures(panZoomLock = true) { centroid, pan, zoom, _ ->
                            viewport = transformFormulaViewport(viewport, zoom, pan, centroid, viewportBounds)
                        }
                    }
            ) {
                if (drawable != null && ready) {
                    drawIntoCanvas { composeCanvas ->
                        drawFormulaVector(composeCanvas.nativeCanvas, drawable, viewportBounds, fit, viewport)
                    }
                }
            }

            if (loadState !is FormulaLoadState.Ready) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp, vertical = 60.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (loadState is FormulaLoadState.Loading) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                    Text(
                        text = tr(if (loadState is FormulaLoadState.Loading) "正在加载公式…" else "公式加载失败"),
                        color = if (loadState is FormulaLoadState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                }
            }

            FormulaViewerButton(
                image = Icons.Default.Close,
                label = closeLabel,
                tag = "formula-close",
                onClick = { dismiss() },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp)
            )
            // Controls overlay the drawing plane; there is no hidden rectangular crop behind them.
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = with(density) { controlsBottom.toDp() }),
                horizontalArrangement = Arrangement.spacedBy(FORMULA_CONTROL_GAP),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FormulaViewerButton(
                    image = Icons.Default.Remove,
                    label = tr("缩小公式"),
                    tag = "formula-zoom-out",
                    enabled = ready && viewport.zoom > FORMULA_MIN_ZOOM,
                    onClick = {
                        viewport = transformFormulaViewport(viewport, 1f / 1.5f, Offset.Zero, viewportBounds.center, viewportBounds)
                    }
                )
                FormulaViewerButton(
                    image = Icons.Default.Refresh,
                    label = tr("重置公式缩放"),
                    tag = "formula-reset",
                    enabled = ready,
                    onClick = { viewport = FormulaViewport() }
                )
                FormulaViewerButton(
                    image = Icons.Default.Add,
                    label = tr("放大公式"),
                    tag = "formula-zoom-in",
                    enabled = ready && viewport.zoom < FORMULA_MAX_ZOOM,
                    onClick = {
                        viewport = transformFormulaViewport(viewport, 1.5f, Offset.Zero, viewportBounds.center, viewportBounds)
                    }
                )
            }
        }
    }
}

@Composable
private fun FormulaViewerButton(
    image: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .size(FORMULA_CONTROL_SIZE)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = image,
            contentDescription = label,
            modifier = Modifier.size(17.6.dp),
            tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        )
    }
}
