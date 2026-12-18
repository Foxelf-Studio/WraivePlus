package moye.wear.wraive.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import moye.wear.wraive.ui.tr

/**
 * A markdown table that keeps natural column widths and scrolls horizontally instead of
 * squeezing every cell into the screen width.
 */
@Composable
internal fun MarkdownTable(
    table: MarkdownTableBlock,
    columnWidthsDp: List<Float>? = null,
    showHeader: Boolean = true,
    showScrollHint: Boolean = true,
    scrollState: ScrollState = rememberScrollState()
) {
    if (table.columns == 0) return
    val density = LocalDensity.current
    val textStyle = MaterialTheme.typography.bodySmall.copy(
        color = MaterialTheme.colorScheme.onSurface
    )
    val headerStyle: TextStyle = textStyle.copy(fontWeight = FontWeight.SemiBold)
    val widths = if (columnWidthsDp != null) {
        // Large tables prepare one shared width vector off the UI thread. Do not rescan all
        // source rows (or create a TextMeasurer) while composing each six-row page.
        remember(columnWidthsDp, table.columns) {
            List(table.columns) { column ->
                val supplied = columnWidthsDp.getOrNull(column)
                (supplied?.takeIf { it.isFinite() }?.coerceIn(64f, 236f) ?: 64f).dp
            }
        }
    } else {
        val measurer = rememberTextMeasurer()
        remember(table, textStyle, headerStyle, density) {
            val maxCellPx = with(density) { MAX_CELL_WIDTH.roundToPx() }
            val minCellPx = with(density) { MIN_CELL_WIDTH.roundToPx() }
            val horizontalPaddingPx = with(density) { CELL_HORIZONTAL_PADDING.roundToPx() * 2 }
            List(table.columns) { column ->
                val cells = buildList {
                    add(table.header.getOrElse(column) { "" })
                    table.rows.forEach { add(it.getOrElse(column) { "" }) }
                }
                val widest = cells.maxOfOrNull { cell ->
                    // Flattened fractions severely underestimate their drawable width. Reserve
                    // the full cell allowance for structured math; the table can scroll sideways.
                    if (containsLatex(cell) && structuredMath.containsMatchIn(cell)) {
                        return@maxOfOrNull maxCellPx
                    }
                    measurer.measure(
                        text = AnnotatedString(renderTableCell(cell)),
                        style = headerStyle,
                        softWrap = true,
                        constraints = Constraints(maxWidth = maxCellPx)
                    ).size.width
                } ?: 0
                with(density) {
                    (widest + horizontalPaddingPx).coerceIn(minCellPx, maxCellPx + horizontalPaddingPx).toDp()
                }
            }
        }
    }
    val totalWidth = widths.fold(0.dp) { acc, width -> acc + width } +
        (table.columns - 1).coerceAtLeast(0).dp
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val scrollable = totalWidth > screenWidth - 48.dp
    val borderColor = MaterialTheme.colorScheme.outlineVariant

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(scrollState)
        ) {
            Column(
                Modifier.width(totalWidth)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                if (showHeader) {
                    TableRow(
                        cells = table.header,
                        widths = widths,
                        alignments = table.alignments,
                        style = headerStyle,
                        background = MaterialTheme.colorScheme.surfaceContainerHigh,
                        borderColor = borderColor
                    )
                }
                table.rows.forEachIndexed { index, row ->
                    if (showHeader || index > 0) TableDivider(borderColor)
                    TableRow(
                        cells = row,
                        widths = widths,
                        alignments = table.alignments,
                        style = textStyle,
                        background = Color.Transparent,
                        borderColor = borderColor
                    )
                }
            }
        }
        if (showScrollHint && scrollable) {
            Text(
                text = tr("表格可左右滑动"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun TableRow(
    cells: List<String>,
    widths: List<Dp>,
    alignments: List<MarkdownTableAlignment>,
    style: TextStyle,
    background: Color,
    borderColor: Color
) {
    // AndroidView does not support Compose intrinsic measurements. Measure each cell once,
    // then use the tallest result for the row and its dividers, including async math updates.
    Layout(
        modifier = Modifier.fillMaxWidth().background(background),
        content = {
            cells.forEachIndexed { index, cell ->
                Box(
                    Modifier.padding(horizontal = CELL_HORIZONTAL_PADDING, vertical = 6.dp),
                    contentAlignment = Alignment.TopStart
                ) {
                    val alignment = when (alignments.getOrElse(index) { MarkdownTableAlignment.START }) {
                        MarkdownTableAlignment.START -> TextAlign.Start
                        MarkdownTableAlignment.CENTER -> TextAlign.Center
                        MarkdownTableAlignment.END -> TextAlign.End
                    }
                    if (containsLatex(cell)) {
                        NativeMarkdownText(
                            markdown = cell,
                            color = style.color,
                            style = style,
                            textAlign = alignment,
                            inlineOnly = true
                        )
                    } else {
                        Text(
                            text = renderTableCell(cell),
                            style = style,
                            textAlign = alignment,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            repeat((cells.size - 1).coerceAtLeast(0)) {
                Box(Modifier.background(borderColor))
            }
        }
    ) { measurables, constraints ->
        val dividerWidth = 1.dp.roundToPx()
        val cellWidths = cells.indices.map { widths.getOrElse(it) { MIN_CELL_WIDTH }.roundToPx() }
        val placeables = cells.indices.map { index ->
            measurables[index].measure(Constraints.fixedWidth(cellWidths[index]))
        }
        val rowHeight = constraints.constrainHeight(placeables.maxOfOrNull { it.height } ?: 0)
        val dividers = measurables.drop(cells.size).map {
            it.measure(Constraints.fixed(dividerWidth, rowHeight))
        }
        layout(constraints.constrainWidth(cellWidths.sum() + dividerWidth * dividers.size), rowHeight) {
            var x = 0
            placeables.forEachIndexed { index, placeable ->
                placeable.placeRelative(x, (rowHeight - placeable.height) / 2)
                x += cellWidths[index]
                dividers.getOrNull(index)?.let { divider ->
                    divider.placeRelative(x, 0)
                    x += dividerWidth
                }
            }
        }
    }
}

@Composable
private fun TableDivider(color: Color) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(color))
}

private val structuredMath = Regex("""\\(?:[dtc]?frac|sqrt|sum|prod|int|begin)\b""")
private val MIN_CELL_WIDTH = 64.dp
private val MAX_CELL_WIDTH = 220.dp
private val CELL_HORIZONTAL_PADDING = 8.dp
