package moye.wear.wraive.ui.components

/** A lossless slice of a message body. [offset] is a UTF-16 index into the original source. */
internal data class MessageBodyChunk(val offset: Int, val source: String)

private const val CHUNKING_THRESHOLD = 4_000
private const val TARGET_CHUNK_SIZE = 1_400
private const val MIN_CHUNK_SIZE = 900
private const val MAX_CHUNK_SIZE = 1_800

private data class SourceLine(val start: Int, val contentEnd: Int, val end: Int)
private data class SourceRange(val start: Int, val end: Int)
private data class Cut(val offset: Int, val quality: Int)
private data class InlineScanResult(val hasSyntax: Boolean, val nextMathRange: Int)

/**
 * Losslessly splits long message bodies at conservative semantic boundaries. Chunks retain the
 * exact source (including whitespace), and offsets use Kotlin String/UTF-16 indexing.
 *
 * This is deliberately not a Markdown renderer or a complete CommonMark parser. Fenced blocks,
 * tables, list/quote blocks, math spans, and Markdown paragraphs containing inline syntax are
 * kept intact. A reference-link definition or HTML tag disables splitting for the whole source,
 * because separately rendered chunks could lose cross-block dependencies. Oversized protected
 * structures may therefore produce chunks longer than [MAX_CHUNK_SIZE].
 */
internal fun splitMessageBody(source: String, markdownEnabled: Boolean = true): List<MessageBodyChunk> {
    if (source.length < CHUNKING_THRESHOLD) return listOf(MessageBodyChunk(0, source))
    if (source.isEmpty()) return listOf(MessageBodyChunk(0, source))

    val lines = sourceLines(source)
    val fencedRanges = if (markdownEnabled) findFencedRanges(source, lines) else emptyList()
    val mathRanges = findMathRanges(source, fencedRanges)

    if (markdownEnabled && hasCrossBlockDependency(source, lines, fencedRanges, mathRanges)) {
        return listOf(MessageBodyChunk(0, source))
    }

    val protected = ArrayList<SourceRange>()
    protected.addAll(fencedRanges)
    protected.addAll(mathRanges)

    if (markdownEnabled) {
        val blockRanges = findMarkdownBlockRanges(source, lines, fencedRanges)
        protected.addAll(blockRanges)
        val mergedBlocks = mergeRanges(fencedRanges + blockRanges)
        protected.addAll(findInlineMarkdownParagraphRanges(source, lines, mergedBlocks, mathRanges))
    }

    val mergedProtected = mergeRanges(protected)
    val cuts = findCuts(source, mergedProtected)
    return chunkAtSafeCuts(source, cuts)
}

private fun sourceLines(source: String): List<SourceLine> {
    val lines = ArrayList<SourceLine>()
    var start = 0
    while (start < source.length) {
        val newline = source.indexOf('\n', start)
        val end = if (newline < 0) source.length else newline + 1
        var contentEnd = if (newline < 0) source.length else newline
        if (contentEnd > start && source[contentEnd - 1] == '\r') contentEnd--
        lines += SourceLine(start, contentEnd, end)
        start = end
    }
    return lines
}

private fun lineText(source: String, line: SourceLine): String =
    source.substring(line.start, line.contentEnd)

private fun findFencedRanges(source: String, lines: List<SourceLine>): List<SourceRange> {
    val ranges = ArrayList<SourceRange>()
    var index = 0
    while (index < lines.size) {
        val opening = fenceMarker(lineText(source, lines[index]))
        if (opening == null) {
            index++
            continue
        }

        var end = lines[index].end
        var closeIndex = index + 1
        while (closeIndex < lines.size) {
            end = lines[closeIndex].end
            if (isFenceClose(lineText(source, lines[closeIndex]), opening)) break
            closeIndex++
        }
        // An unfinished streaming fence is protected through the current end of the source.
        if (closeIndex == lines.size) end = source.length
        ranges += SourceRange(lines[index].start, end)
        index = if (closeIndex < lines.size) closeIndex + 1 else lines.size
    }
    return ranges
}

private data class FenceMarker(val character: Char, val length: Int)

private fun fenceMarker(line: String): FenceMarker? {
    var index = 0
    while (index < line.length && line[index] == ' ' && index < 4) index++
    if (index > 3 || index >= line.length) return null
    val character = line[index]
    if (character != '`' && character != '~') return null
    val start = index
    while (index < line.length && line[index] == character) index++
    val count = index - start
    if (count < 3) return null
    if (character == '`' && line.indexOf('`', index) >= 0) return null
    return FenceMarker(character, count)
}

private fun isFenceClose(line: String, marker: FenceMarker): Boolean {
    var index = 0
    while (index < line.length && line[index] == ' ' && index < 4) index++
    if (index > 3 || index >= line.length || line[index] != marker.character) return false
    val start = index
    while (index < line.length && line[index] == marker.character) index++
    if (index - start < marker.length) return false
    while (index < line.length) {
        if (!line[index].isWhitespace()) return false
        index++
    }
    return true
}

private fun findMathRanges(source: String, ignoredRanges: List<SourceRange>): List<SourceRange> {
    val ranges = ArrayList<SourceRange>()
    var ignoredIndex = 0
    var index = 0
    while (index < source.length) {
        while (ignoredIndex < ignoredRanges.size && ignoredRanges[ignoredIndex].end <= index) ignoredIndex++
        val ignored = ignoredRanges.getOrNull(ignoredIndex)
        if (ignored != null && ignored.start <= index && index < ignored.end) {
            index = ignored.end
            continue
        }

        val character = source[index]
        if (character == '\\') {
            var runEnd = index + 1
            while (runEnd < source.length && source[runEnd] == '\\') runEnd++
            val slashCount = runEnd - index
            val opener = source.getOrNull(runEnd)
            if (slashCount % 2 == 1 && (opener == '(' || opener == '[')) {
                val contentStart = runEnd + 1
                val closer = if (opener == '(') ')' else ']'
                val closeEnd = findSlashMathClose(source, contentStart, closer)
                val end = closeEnd ?: source.length
                ranges += SourceRange(index + slashCount - 1, end)
                if (closeEnd == null) break
                index = end
            } else {
                index = runEnd
            }
            continue
        }

        if (character == '$' && !isEscapedByOddSlashes(source, index)) {
            var runEnd = index + 1
            while (runEnd < source.length && source[runEnd] == '$') runEnd++
            val delimiterLength = if (runEnd - index >= 2) 2 else 1
            val closeEnd = findDollarMathClose(source, runEnd, delimiterLength)
            val end = closeEnd ?: source.length
            ranges += SourceRange(index, end)
            if (closeEnd == null) break
            index = end
            continue
        }
        index++
    }
    return ranges
}

private fun isEscapedByOddSlashes(source: String, index: Int): Boolean {
    var cursor = index - 1
    var count = 0
    while (cursor >= 0 && source[cursor] == '\\') {
        count++
        cursor--
    }
    return count % 2 == 1
}

private fun findDollarMathClose(source: String, from: Int, delimiterLength: Int): Int? {
    var index = from
    while (index < source.length) {
        if (source[index] == '\\') {
            val slashStart = index
            do index++ while (index < source.length && source[index] == '\\')
            if ((index - slashStart) % 2 == 1 && index < source.length) index++
            continue
        }
        if (source[index] != '$') {
            index++
            continue
        }
        var runEnd = index + 1
        while (runEnd < source.length && source[runEnd] == '$') runEnd++
        val runLength = runEnd - index
        if (delimiterLength == 1 && runLength == 1) return runEnd
        if (delimiterLength == 2 && runLength >= 2) return index + 2
        index = runEnd
    }
    return null
}

private fun findSlashMathClose(source: String, from: Int, closer: Char): Int? {
    var index = from
    while (index < source.length) {
        if (source[index] != '\\') {
            index++
            continue
        }
        val runStart = index
        while (index < source.length && source[index] == '\\') index++
        if ((index - runStart) % 2 == 1 && source.getOrNull(index) == closer) return index + 1
        if (index < source.length) index++
    }
    return null
}

private fun hasCrossBlockDependency(
    source: String,
    lines: List<SourceLine>,
    fences: List<SourceRange>,
    math: List<SourceRange>
): Boolean {
    var fenceIndex = 0
    var mathIndex = 0
    for (line in lines) {
        while (fenceIndex < fences.size && fences[fenceIndex].end <= line.start) fenceIndex++
        if (fenceIndex < fences.size && fences[fenceIndex].start <= line.start) continue
        val text = lineText(source, line)
        if (isReferenceDefinition(text)) return true

        var index = line.start
        while (index < line.contentEnd) {
            while (mathIndex < math.size && math[mathIndex].end <= index) mathIndex++
            if (mathIndex < math.size && math[mathIndex].start <= index && index < math[mathIndex].end) {
                index = minOf(line.contentEnd, math[mathIndex].end)
                continue
            }
            if (looksLikeHtmlTagStart(source, index, line.contentEnd)) return true
            index++
        }
    }
    return false
}

private fun isReferenceDefinition(line: String): Boolean {
    var index = 0
    while (index < line.length && line[index] == ' ' && index < 4) index++
    if (index > 3 || line.getOrNull(index) != '[') return false
    val close = line.indexOf(']', index + 1)
    return close > index + 1 && line.getOrNull(close + 1) == ':'
}

private fun looksLikeHtmlTagStart(source: String, index: Int, end: Int): Boolean {
    if (index + 1 >= end || source[index] != '<') return false
    val next = source[index + 1]
    // Treat even incomplete tags as a dependency; this also handles a stream ending mid-tag and
    // avoids repeated forward searches that can become quadratic on malformed input.
    return next.isLetter() || next == '/' || next == '!' || next == '?'
}

private fun findMarkdownBlockRanges(
    source: String,
    lines: List<SourceLine>,
    fences: List<SourceRange>
): List<SourceRange> {
    val ranges = ArrayList<SourceRange>()
    var fenceIndex = 0

    fun isFenced(line: SourceLine): Boolean {
        while (fenceIndex < fences.size && fences[fenceIndex].end <= line.start) fenceIndex++
        return fenceIndex < fences.size && fences[fenceIndex].start <= line.start &&
            line.start < fences[fenceIndex].end
    }

    // Tables are atomic: neither the header/separator pair nor any data row is detached.
    var index = 0
    while (index + 1 < lines.size) {
        if (isFenced(lines[index]) || isFenced(lines[index + 1])) {
            index++
            continue
        }
        val header = lineText(source, lines[index])
        val separator = lineText(source, lines[index + 1])
        if (header.indexOf('|') < 0 || !isTableSeparator(separator)) {
            index++
            continue
        }
        var endIndex = index + 2
        while (endIndex < lines.size && !isFenced(lines[endIndex])) {
            val text = lineText(source, lines[endIndex])
            if (text.isBlank() || text.indexOf('|') < 0) break
            endIndex++
        }
        ranges += SourceRange(lines[index].start, lines[endIndex - 1].end)
        index = endIndex
    }
    val tableRanges = ranges.toList()
    var tableRangeIndex = 0

    // List and quote blocks stay together, including blank lines between adjacent items and
    // continuation lines. This keeps nested structure and ordered numbering self-contained.
    fenceIndex = 0
    index = 0
    while (index < lines.size) {
        while (tableRangeIndex < tableRanges.size && tableRanges[tableRangeIndex].end <= lines[index].start) {
            tableRangeIndex++
        }
        if (isFenced(lines[index])) {
            index++
            continue
        }
        val text = lineText(source, lines[index])
        if (!startsListOrQuote(text) && !isIndentedLine(text)) {
            if (isAtRangeStartOrInside(lines[index].start, tableRanges, tableRangeIndex)) {
                index++
                continue
            }
            if (startsAtxHeader(text)) ranges += SourceRange(lines[index].start, lines[index].end)
            if (index + 1 < lines.size && isSetextUnderline(lineText(source, lines[index + 1]))) {
                ranges += SourceRange(lines[index].start, lines[index + 1].end)
            }
            index++
            continue
        }
        if (isAtRangeStartOrInside(lines[index].start, tableRanges, tableRangeIndex)) {
            index++
            continue
        }
        val start = index
        var lastIncluded = index
        var cursor = index + 1
        while (cursor < lines.size && !isFenced(lines[cursor])) {
            val nextText = lineText(source, lines[cursor])
            if (nextText.isBlank()) {
                val following = lines.getOrNull(cursor + 1)?.let { lineText(source, it) }
                if (following != null && (startsListOrQuote(following) || isIndentedLine(following))) {
                    lastIncluded = cursor
                    cursor++
                    continue
                }
                break
            }
            lastIncluded = cursor
            cursor++
        }
        ranges += SourceRange(lines[start].start, lines[lastIncluded].end)
        index = maxOf(cursor, start + 1)
    }
    return ranges
}

private fun startsListOrQuote(line: String): Boolean {
    var index = 0
    while (index < line.length && line[index] == ' ' && index < 4) index++
    if (index > 3 || index >= line.length) return false
    if (line[index] == '>') return true
    if ((line[index] == '-' || line[index] == '+' || line[index] == '*') &&
        line.getOrNull(index + 1)?.isWhitespace() == true
    ) return true
    if (!line[index].isDigit()) return false
    while (index < line.length && line[index].isDigit()) index++
    return (line.getOrNull(index) == '.' || line.getOrNull(index) == ')') &&
        line.getOrNull(index + 1)?.isWhitespace() == true
}

private fun isIndentedLine(line: String): Boolean =
    line.startsWith("    ") || (line.isNotEmpty() && line[0] == '\t')

private fun startsAtxHeader(line: String): Boolean {
    var index = 0
    while (index < line.length && line[index] == ' ' && index < 4) index++
    if (index > 3) return false
    val start = index
    while (index < line.length && line[index] == '#') index++
    return index - start in 1..6 && (index == line.length || line[index].isWhitespace())
}

private fun isSetextUnderline(line: String): Boolean {
    val trimmed = line.trim()
    if (trimmed.length < 1 || (trimmed[0] != '=' && trimmed[0] != '-')) return false
    return trimmed.all { it == trimmed[0] }
}

private fun isTableSeparator(line: String): Boolean {
    var start = 0
    var end = line.length
    while (start < end && line[start].isWhitespace()) start++
    while (end > start && line[end - 1].isWhitespace()) end--
    if (start < end && line[start] == '|') start++
    if (start < end && line[end - 1] == '|') end--
    var cellStart = start
    var cells = 0
    while (cellStart <= end) {
        var cellEnd = cellStart
        while (cellEnd < end && line[cellEnd] != '|') cellEnd++
        var left = cellStart
        var right = cellEnd
        while (left < right && line[left].isWhitespace()) left++
        while (right > left && line[right - 1].isWhitespace()) right--
        if (left < right && line[left] == ':') left++
        if (right > left && line[right - 1] == ':') right--
        if (right - left < 3) return false
        for (cursor in left until right) if (line[cursor] != '-') return false
        cells++
        if (cellEnd == end) break
        cellStart = cellEnd + 1
    }
    return cells > 0
}

private fun isAtRangeStartOrInside(position: Int, ranges: List<SourceRange>, index: Int): Boolean =
    ranges.getOrNull(index)?.let { it.start <= position && position < it.end } == true

private fun findInlineMarkdownParagraphRanges(
    source: String,
    lines: List<SourceLine>,
    blockRanges: List<SourceRange>,
    mathRanges: List<SourceRange>
): List<SourceRange> {
    val result = ArrayList<SourceRange>()
    val mergedBlocks = mergeRanges(blockRanges)
    var blockRangeIndex = 0
    var mathRangeIndex = 0
    var index = 0
    while (index < lines.size) {
        if (lineText(source, lines[index]).isBlank()) {
            index++
            continue
        }
        val start = index
        while (index < lines.size && !lineText(source, lines[index]).isBlank()) index++
        val end = lines[index - 1].end
        val paragraphStart = lines[start].start
        while (blockRangeIndex < mergedBlocks.size && mergedBlocks[blockRangeIndex].end <= paragraphStart) {
            blockRangeIndex++
        }
        var segmentStart = paragraphStart
        while (segmentStart < end) {
            while (blockRangeIndex < mergedBlocks.size && mergedBlocks[blockRangeIndex].end <= segmentStart) {
                blockRangeIndex++
            }
            val block = mergedBlocks.getOrNull(blockRangeIndex)
            if (block == null || block.start >= end) {
                val scan = containsInlineMarkdownSyntax(source, segmentStart, end, mathRanges, mathRangeIndex)
                mathRangeIndex = scan.nextMathRange
                if (scan.hasSyntax) result += SourceRange(segmentStart, end)
                break
            }
            if (block.start > segmentStart) {
                val segmentEnd = minOf(end, block.start)
                val scan = containsInlineMarkdownSyntax(source, segmentStart, segmentEnd, mathRanges, mathRangeIndex)
                mathRangeIndex = scan.nextMathRange
                if (scan.hasSyntax) result += SourceRange(segmentStart, segmentEnd)
            }
            segmentStart = maxOf(segmentStart, block.end)
        }
    }
    return result
}

private fun containsInlineMarkdownSyntax(
    source: String,
    start: Int,
    end: Int,
    mathRanges: List<SourceRange>,
    startMathIndex: Int
): InlineScanResult {
    var mathIndex = startMathIndex
    var index = start
    while (index < end) {
        while (mathIndex < mathRanges.size && mathRanges[mathIndex].end <= index) mathIndex++
        if (mathIndex < mathRanges.size && mathRanges[mathIndex].start <= index && index < mathRanges[mathIndex].end) {
            index = minOf(end, mathRanges[mathIndex].end)
            continue
        }
        when (source[index]) {
            '`', '*', '_', '~', '[', ']' -> return InlineScanResult(true, mathIndex)
        }
        index++
    }
    return InlineScanResult(false, mathIndex)
}

private fun mergeRanges(ranges: List<SourceRange>): List<SourceRange> {
    if (ranges.isEmpty()) return emptyList()
    val sorted = ranges.asSequence()
        .filter { it.end > it.start }
        .sortedWith(compareBy<SourceRange> { it.start }.thenBy { it.end })
        .toList()
    if (sorted.isEmpty()) return emptyList()
    val merged = ArrayList<SourceRange>()
    var current = sorted[0]
    for (index in 1 until sorted.size) {
        val next = sorted[index]
        if (next.start <= current.end) {
            current = SourceRange(current.start, maxOf(current.end, next.end))
        } else {
            merged += current
            current = next
        }
    }
    merged += current
    return merged
}

private fun findCuts(source: String, protected: List<SourceRange>): List<Cut> {
    val cuts = ArrayList<Cut>()
    var rangeIndex = 0
    var whitespaceRunStart = -1
    var newlineCount = 0

    for (position in 1 until source.length) {
        val previous = source[position - 1]
        val current = source[position]
        if (previous.isWhitespace()) {
            if (whitespaceRunStart < 0) whitespaceRunStart = position - 1
            if (previous == '\n') newlineCount++
        }
        if (current.isWhitespace()) continue

        val hadWhitespace = whitespaceRunStart >= 0
        if (!hadWhitespace) continue
        while (rangeIndex < protected.size && protected[rangeIndex].end <= position) rangeIndex++
        val range = protected.getOrNull(rangeIndex)
        val isProtected = range != null && range.start < position && position < range.end
        val splitsSurrogate = previous.isHighSurrogate() && current.isLowSurrogate()
        if (!isProtected && !splitsSurrogate) {
            val lastVisible = whitespaceRunStart - 1
            val sentence = lastVisible >= 0 && source[lastVisible] in ".!?。！？;；"
            val quality = when {
                newlineCount >= 2 -> 3
                sentence -> 2
                newlineCount > 0 -> 1
                else -> 0
            }
            cuts += Cut(position, quality)
        }
        whitespaceRunStart = -1
        newlineCount = 0
    }
    return cuts
}

private fun chunkAtSafeCuts(source: String, cuts: List<Cut>): List<MessageBodyChunk> {
    val chunks = ArrayList<MessageBodyChunk>()
    var start = 0
    var cutIndex = 0
    while (source.length - start > MAX_CHUNK_SIZE) {
        while (cutIndex < cuts.size && cuts[cutIndex].offset <= start) cutIndex++
        val low = start + MIN_CHUNK_SIZE
        val high = start + MAX_CHUNK_SIZE
        var best: Cut? = null
        var bestIndex = -1
        var firstAfterHigh: Cut? = null
        var index = cutIndex
        while (index < cuts.size && cuts[index].offset <= high) {
            val candidate = cuts[index]
            if (candidate.offset >= low && betterCut(candidate, best, start)) {
                best = candidate
                bestIndex = index
            }
            index++
        }
        if (index < cuts.size) firstAfterHigh = cuts[index]
        val selected = best ?: firstAfterHigh ?: break
        chunks += MessageBodyChunk(start, source.substring(start, selected.offset))
        start = selected.offset
        cutIndex = if (best != null) bestIndex + 1 else index
    }
    chunks += MessageBodyChunk(start, source.substring(start))
    return chunks
}

private fun betterCut(candidate: Cut, current: Cut?, chunkStart: Int): Boolean {
    if (current == null) return true
    if (candidate.quality != current.quality) return candidate.quality > current.quality
    val target = chunkStart + TARGET_CHUNK_SIZE
    val candidateDistance = kotlin.math.abs(candidate.offset - target)
    val currentDistance = kotlin.math.abs(current.offset - target)
    return candidateDistance < currentDistance
}
