package moye.wear.wraive.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LargeTablePagesTest {
    @Test
    fun twelveRowsStayWholeAndThirteenRowsSplitIntoSixRowGroups() {
        val small = table(12)
        val whole = paginateLargeTable(small).single()
        assertSame(small, whole.table)
        assertTrue(whole.first && whole.last)
        assertEquals(0, whole.sourceRow)

        val pages = paginateLargeTable(table(13))
        assertEquals(listOf(6, 6, 1), pages.map { it.table.rows.size })
        assertEquals(listOf(0, 6, 12), pages.map { it.sourceRow })
        assertEquals(listOf(true, false, false), pages.map { it.first })
        assertEquals(listOf(false, false, true), pages.map { it.last })
    }

    @Test
    fun allPagesShareOneWidthVectorAndPreserveEveryOriginalCellAndColumn() {
        val source = table(29)
        val pages = paginateLargeTable(source)
        assertEquals(listOf(0, 6, 12, 18, 24), pages.map { it.sourceRow })
        assertEquals(source.rows, pages.flatMap { it.table.rows })
        pages.forEach { page ->
            assertSame(source.header, page.table.header)
            assertSame(source.alignments, page.table.alignments)
            assertSame(pages.first().columnWidthsDp, page.columnWidthsDp)
            assertEquals(source.columns, page.columnWidthsDp.size)
            page.table.rows.forEachIndexed { index, row -> assertSame(source.rows[page.sourceRow + index], row) }
        }
    }

    @Test
    fun widthsIncludeLateWideCellsAndStayWithinExistingColumnAllowance() {
        val source = table(20).let { original ->
            original.copy(rows = original.rows.mapIndexed { index, row ->
                if (index == 19) listOf("x".repeat(500), row[1], "中文".repeat(40)) else row
            })
        }
        val pages = paginateLargeTable(source)
        assertEquals(236f, pages.first().columnWidthsDp[0])
        assertEquals(236f, pages.first().columnWidthsDp[2])
        assertTrue(pages.all { it.columnWidthsDp.all { width -> width.isFinite() && width in 64f..236f } })
        assertSame(pages.first().columnWidthsDp, pages.last().columnWidthsDp)
    }

    @Test
    fun formulasRetainDelimitersNestedFractionsAndUnescapedPipes() {
        val formula = """\(\operatorname{proj}_{\mathbf b}\mathbf a=\frac{|a|}{\sqrt{b^2+c^2}}\)"""
        val rows = List(25) { index -> listOf("r$index", formula, "`x|y`<br>原文") }
        val source = table(0).copy(rows = rows)
        val pages = paginateLargeTable(source)
        assertEquals(rows, pages.flatMap { it.table.rows })
        assertEquals(236f, pages.first().columnWidthsDp[1])
        assertTrue(pages.flatMap { it.table.rows }.all { it[1] == formula && containsLatex(it[1]) })
    }

    @Test
    fun emptyCellsHeaderOnlyAndZeroColumnTablesStillProduceValidSinglePages() {
        val blank = MarkdownTableBlock(listOf("", ""), emptyList(), emptyList())
        val page = paginateLargeTable(blank).single()
        assertEquals(listOf(64f, 64f), page.columnWidthsDp)
        assertSame(blank, page.table)
        assertTrue(page.first && page.last)
        val zero = paginateLargeTable(MarkdownTableBlock(emptyList(), emptyList(), emptyList())).single()
        assertTrue(zero.columnWidthsDp.isEmpty())
    }

    @Test
    fun estimatesUseVisibleLongestLineRatherThanRawMarkupOrTotalLineLength() {
        fun widths(value: String) = paginateLargeTable(
            MarkdownTableBlock(listOf(""), List(13) { listOf(value) }, listOf(MarkdownTableAlignment.START))
        ).first().columnWidthsDp.single()
        assertEquals(widths("abcdefghij"), widths("**abcdefghij**"))
        assertEquals(widths("abcdefghij"), widths("abcdefghij<br>abcdefghij"))
        assertTrue(widths("中文中文中文中文中文") > widths("abcdefghij"))
        assertFalse(widths("short").isNaN())
    }

    private fun table(rows: Int) = MarkdownTableBlock(
        header = listOf("ID", "Value", "备注"),
        rows = List(rows) { index -> listOf("row-$index", "value-$index", "备注$index") },
        alignments = listOf(MarkdownTableAlignment.START, MarkdownTableAlignment.CENTER, MarkdownTableAlignment.END)
    )
}
