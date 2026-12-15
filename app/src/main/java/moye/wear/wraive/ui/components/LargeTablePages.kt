package moye.wear.wraive.ui.components

/** A source-preserving group of data rows, ready to become one outer lazy-list item. */
internal data class LargeTablePage(
    val table: MarkdownTableBlock,
    val columnWidthsDp: List<Float>,
    val first: Boolean,
    val last: Boolean,
    /** Zero-based index of this page's first data row in the original table. */
    val sourceRow: Int
)

private const val LARGE_TABLE_ROW_THRESHOLD = 12
private const val LARGE_TABLE_PAGE_ROWS = 6
private const val MIN_PREPARED_COLUMN_DP = 64f
private const val MAX_PREPARED_COLUMN_DP = 236f
private val rawTableMathCommand = Regex("""\\(?:[dtc]?frac|sqrt|operatorname|mathbf|vec|begin|sum|prod|int)\b""")

/**
 * Pure source preparation: safe to run on a background dispatcher, with no Compose measurer,
 * Android font access, or formula parsing. Every page shares the SAME width list so its columns
 * remain aligned when only a few groups are composed. Original cells and formula source survive.
 * Small tables stay whole; callers can keep using MarkdownTable's default measurement for them.
 */
internal fun paginateLargeTable(table: MarkdownTableBlock): List<LargeTablePage> {
    val widths = estimateTableColumnWidths(table)
    if (table.rows.size <= LARGE_TABLE_ROW_THRESHOLD) {
        return listOf(LargeTablePage(table, widths, first = true, last = true, sourceRow = 0))
    }
    return (table.rows.indices step LARGE_TABLE_PAGE_ROWS).map { offset ->
        val end = (offset + LARGE_TABLE_PAGE_ROWS).coerceAtMost(table.rows.size)
        LargeTablePage(
            table = table.copy(rows = table.rows.subList(offset, end)),
            columnWidthsDp = widths,
            first = offset == 0,
            last = end == table.rows.size,
            sourceRow = offset
        )
    }
}

private fun estimateTableColumnWidths(table: MarkdownTableBlock): List<Float> =
    List(table.columns) { column ->
        var widest = estimateTableCellWidth(table.header[column])
        for (row in table.rows) {
            if (widest >= MAX_PREPARED_COLUMN_DP) break
            widest = maxOf(widest, estimateTableCellWidth(row.getOrElse(column) { "" }))
        }
        widest.coerceIn(MIN_PREPARED_COLUMN_DP, MAX_PREPARED_COLUMN_DP)
    }

private fun estimateTableCellWidth(source: String): Float {
    // Unknown long cells and math receive the full existing allowance instead of estimating a
    // flattened fraction as a short label. Bound preprocessing cost for a single giant cell.
    if (source.length > 256 || containsLatex(source) || rawTableMathCommand.containsMatchIn(source)) {
        return MAX_PREPARED_COLUMN_DP
    }
    val text = renderTableCell(source)
    var lineWidth = 0f
    var widest = 0f
    var index = 0
    while (index < text.length) {
        val point = Character.codePointAt(text, index)
        index += Character.charCount(point)
        if (point == '\n'.code || point == '\r'.code) {
            widest = maxOf(widest, lineWidth)
            lineWidth = 0f
            continue
        }
        val type = Character.getType(point)
        lineWidth += when {
            type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt() ||
                type == Character.FORMAT.toInt() -> 0f
            point == '\t'.code -> 32f
            point in 0x20..0x7E -> 8f
            else -> 14f
        }
        if (lineWidth + 16f >= MAX_PREPARED_COLUMN_DP) return MAX_PREPARED_COLUMN_DP
    }
    // The width includes the two 8dp cell paddings, matching the original table's max 220+16dp.
    return (maxOf(widest, lineWidth) + 16f).coerceIn(MIN_PREPARED_COLUMN_DP, MAX_PREPARED_COLUMN_DP)
}
