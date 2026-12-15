package moye.wear.wraive.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageBodyChunksTest {
    @Test
    fun shortMessageIsOneUnchangedChunk() {
        val source = "Short **message** with ${'$'}\\(x^2\\)${'$'} and 😀."

        assertEquals(listOf(MessageBodyChunk(0, source)), splitMessageBody(source))
        assertEquals(listOf(MessageBodyChunk(0, "")), splitMessageBody(""))
    }

    @Test
    fun chunksAreLosslessAndOffsetsLocateOriginalUtf16Source() {
        val source = plainSource(12_000)
        val chunks = splitMessageBody(source)

        assertTrue("expected multiple chunks", chunks.size > 1)
        assertLosslessAndOffsets(source, chunks)
        assertTrue(chunks.all { it.source.length in 900..1_800 || it === chunks.last() })
    }

    @Test
    fun canSplitLongPlainMarkdownParagraphAtSentenceWhitespace() {
        val source = buildString {
            repeat(220) { append("Plain sentence number $it ends safely. More words follow here. ") }
        }
        val chunks = splitMessageBody(source)

        assertTrue(chunks.size > 1)
        assertLosslessAndOffsets(source, chunks)
    }

    @Test
    fun keepsMarkdownInlineEmphasisLinksAndCodeInTheirParagraph() {
        val paragraph = buildString {
            repeat(24) {
                append("Text with **bold $it**, a [link](https://example.com/$it), and `code $it`. ")
            }
        }
        val source = plainSource(1_100) + "\n\n" + paragraph + "\n\n" + plainSource(4_200)
        val chunks = splitMessageBody(source)
        val start = source.indexOf(paragraph)

        assertLosslessAndOffsets(source, chunks)
        assertNoBoundaryInside(chunks, start, start + paragraph.length)
    }

    @Test
    fun keepsDollarAndSlashMathIncludingMultilineMatrixTogether() {
        val matrix = buildString {
            append("\\[\\begin{matrix}\n")
            repeat(100) { row -> append("$row & $row \\\\\n") }
            append("\\end{matrix}\\]\n")
        }
        val source = plainSource(1_200) + matrix + plainSource(4_500)
        val chunks = splitMessageBody(source)
        val start = source.indexOf("\\[\\begin{matrix}")
        val end = source.indexOf("\\end{matrix}\\]") + "\\end{matrix}\\]".length

        assertLosslessAndOffsets(source, chunks)
        assertNoBoundaryInside(chunks, start, end)
    }

    @Test
    fun keepsInlineAndDisplayDollarMathAndUnclosedStreamingMathSafe() {
        val dollar = '$'
        val inline = dollar + "x + y = z" + dollar
        val doubleDollar = "$dollar$dollar"
        val display = doubleDollar + "\\begin{aligned}\na &= b + c\\\\\nd &= e\n\\end{aligned}" + doubleDollar
        val source = plainSource(1_200) + inline + "\n\n" + plainSource(1_000) + display + "\n\n" + plainSource(4_000)
        val chunks = splitMessageBody(source)
        val inlineStart = source.indexOf(inline)
        val displayStart = source.indexOf(display)

        assertLosslessAndOffsets(source, chunks)
        assertNoBoundaryInside(chunks, inlineStart, inlineStart + inline.length)
        assertNoBoundaryInside(chunks, displayStart, displayStart + display.length)

        val unfinished = plainSource(1_200) + "\\( ".padEnd(4_500, 'x')
        val unfinishedChunks = splitMessageBody(unfinished)
        assertLosslessAndOffsets(unfinished, unfinishedChunks)
        assertNoBoundaryInside(unfinishedChunks, unfinished.indexOf("\\("), unfinished.length)
    }

    @Test
    fun keepsTablesAndTheirRowsInOneChunk() {
        val table = buildString {
            append("| Key | Value |\n| --- | --- |\n")
            repeat(55) { append("| row $it | value $it |\n") }
        }
        val source = plainSource(1_100) + table + plainSource(4_200)
        val chunks = splitMessageBody(source)
        val start = source.indexOf("| Key | Value |")
        val end = start + table.length

        assertLosslessAndOffsets(source, chunks)
        assertNoBoundaryInside(chunks, start, end)
    }

    @Test
    fun keepsNestedListsAndQuotesTogether() {
        val list = buildString {
            append("1. outer item\n")
            append("   - nested item\n")
            append("     continuation with enough text to remain part of this list\n")
            append("2. next ordered item\n")
            repeat(45) { append("   > quoted continuation $it with more content\n") }
        }
        val source = plainSource(1_100) + list + "\n\n" + plainSource(4_200)
        val chunks = splitMessageBody(source)
        val start = source.indexOf("1. outer item")
        val end = start + list.length

        assertLosslessAndOffsets(source, chunks)
        assertNoBoundaryInside(chunks, start, end)
    }

    @Test
    fun keepsFencedCodeBlocksIncludingTildeAndUnclosedStreamsTogether() {
        val code = buildString {
            append("~~~kotlin\n")
            repeat(70) { append("val item$it = $it // code row\n") }
            append("~~~\n")
        }
        val source = plainSource(1_100) + code + plainSource(4_200)
        val chunks = splitMessageBody(source)
        val start = source.indexOf("~~~kotlin")
        val end = start + code.length

        assertLosslessAndOffsets(source, chunks)
        assertNoBoundaryInside(chunks, start, end)

        val unfinished = plainSource(1_100) + "```text\n" + plainSource(4_000)
        val unfinishedChunks = splitMessageBody(unfinished)
        assertLosslessAndOffsets(unfinished, unfinishedChunks)
        assertNoBoundaryInside(unfinishedChunks, unfinished.indexOf("```text"), unfinished.length)
    }

    @Test
    fun disablesSplittingWhenReferenceOrHtmlDependenciesCouldCrossChunks() {
        val withReference = plainSource(1_200) + "\n\n[shared]: https://example.com\n\n" + plainSource(4_500)
        val withHtml = plainSource(1_200) + "\n\n<div>content</div>\n\n" + plainSource(4_500)

        assertEquals(1, splitMessageBody(withReference).size)
        assertEquals(1, splitMessageBody(withHtml).size)
    }

    @Test
    fun neverCutsBetweenSurrogateHalves() {
        val source = buildString {
            repeat(400) { append("A readable phrase with an emoji 😀 at the end.\n\n") }
        }
        val chunks = splitMessageBody(source)

        assertLosslessAndOffsets(source, chunks)
        for (chunk in chunks.drop(1)) {
            assertTrue(!chunk.source.first().isLowSurrogate())
        }
        for (chunk in chunks.dropLast(1)) {
            assertTrue(!chunk.source.last().isHighSurrogate())
        }
    }

    @Test
    fun appendingMoreTextDoesNotMoveAlreadyCompletedPlainChunks() {
        val original = plainSource(8_500)
        val appended = original + "\n\n" + plainSource(5_000)
        val before = splitMessageBody(original)
        val after = splitMessageBody(appended)

        assertTrue(before.size >= 2)
        assertEquals(before.dropLast(1), after.take(before.size - 1))
        assertLosslessAndOffsets(appended, after)
    }

    private fun assertLosslessAndOffsets(source: String, chunks: List<MessageBodyChunk>) {
        assertTrue(chunks.isNotEmpty())
        assertEquals(0, chunks.first().offset)
        var offset = 0
        val reconstructed = StringBuilder()
        for (chunk in chunks) {
            assertEquals(offset, chunk.offset)
            assertEquals(source.substring(chunk.offset, chunk.offset + chunk.source.length), chunk.source)
            reconstructed.append(chunk.source)
            offset += chunk.source.length
        }
        assertEquals(source.length, offset)
        assertEquals(source, reconstructed.toString())
    }

    private fun assertNoBoundaryInside(chunks: List<MessageBodyChunk>, protectedStart: Int, protectedEnd: Int) {
        for (chunk in chunks.drop(1)) {
            assertTrue("chunk starts inside protected range at ${chunk.offset}", chunk.offset <= protectedStart || chunk.offset >= protectedEnd)
        }
    }

    private fun plainSource(targetLength: Int): String = buildString {
        var index = 0
        while (length < targetLength) {
            append("Readable sentence $index has enough plain words for a semantic boundary.\n\n")
            index++
        }
    }
}
