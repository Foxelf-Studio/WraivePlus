package moye.wear.wraive.ui.components

/** Plain, immutable source data only: no Android views, contexts, drawables or Markwon spans. */
internal data class PreparedMarkdown(
    val segments: List<PreparedMarkdownSegment>
)

internal data class PreparedMarkdownSegment(
    val segment: MarkdownSegment,
    val blocks: List<PreparedMarkdownBlock>
)

internal data class PreparedMarkdownBlock(
    val block: MarkdownBlock,
    val normalized: String? = null,
    val needsLatex: Boolean = false
)

internal data class PreparedInlineMarkdown(
    val normalized: String,
    val needsLatex: Boolean
)

/** Keep the common, short-message path byte-for-byte equivalent to its former synchronous path. */
internal const val MARKDOWN_PREPARATION_ASYNC_THRESHOLD = 4_096

internal fun requiresBackgroundMarkdownPreparation(sourceLength: Int): Boolean =
    sourceLength >= MARKDOWN_PREPARATION_ASYNC_THRESHOLD

private const val PREPARATION_CACHE_MAX_ENTRIES = 24
private const val PREPARATION_CACHE_MAX_CHARS = 96_000

private sealed interface PreparationKey {
    val source: String

    data class Full(override val source: String) : PreparationKey
    data class Inline(override val source: String, val inlineOnly: Boolean) : PreparationKey
}

private data class CacheEntry(val value: Any, val estimatedChars: Int)

/**
 * Bounded access-order cache for reusable source-only preparation results. The estimate includes
 * the source key and derived text payloads; entry overhead is charged as a small fixed allowance.
 */
internal class MarkdownPreparationCache(
    private val maxEntries: Int = PREPARATION_CACHE_MAX_ENTRIES,
    private val maxChars: Int = PREPARATION_CACHE_MAX_CHARS
) {
    private val entries = LinkedHashMap<PreparationKey, CacheEntry>(16, 0.75f, true)
    private var estimatedChars = 0

    @Synchronized
    fun getFull(source: String): PreparedMarkdown? = entries[PreparationKey.Full(source)]?.value as? PreparedMarkdown

    fun getOrPrepareFull(source: String): PreparedMarkdown {
        getFull(source)?.let { return it }
        val prepared = prepareMarkdownSource(source)
        put(PreparationKey.Full(source), prepared, estimate(source, prepared))
        return prepared
    }

    @Synchronized
    fun getInline(source: String, inlineOnly: Boolean): PreparedInlineMarkdown? =
        entries[PreparationKey.Inline(source, inlineOnly)]?.value as? PreparedInlineMarkdown

    fun getOrPrepareInline(source: String, inlineOnly: Boolean): PreparedInlineMarkdown {
        getInline(source, inlineOnly)?.let { return it }
        val prepared = prepareInlineMarkdown(source, inlineOnly)
        put(PreparationKey.Inline(source, inlineOnly), prepared, source.length + prepared.normalized.length + 32)
        return prepared
    }

    @Synchronized
    fun clear() {
        entries.clear()
        estimatedChars = 0
    }

    @Synchronized
    fun sizeForTest(): Int = entries.size

    @Synchronized
    fun estimatedCharsForTest(): Int = estimatedChars

    private fun put(key: PreparationKey, value: Any, chars: Int) {
        synchronized(this) {
            if (maxEntries <= 0 || maxChars <= 0 || chars > maxChars) return
            entries.remove(key)?.let { estimatedChars -= it.estimatedChars }
            entries[key] = CacheEntry(value, chars)
            estimatedChars += chars
            val iterator = entries.entries.iterator()
            while (entries.size > maxEntries || estimatedChars > maxChars) {
                if (!iterator.hasNext()) break
                estimatedChars -= iterator.next().value.estimatedChars
                iterator.remove()
            }
        }
    }

    private fun estimate(source: String, prepared: PreparedMarkdown): Int {
        var chars = source.length + 32
        prepared.segments.forEach { segment ->
            chars += segment.segment.content.length + segment.segment.language.length
            segment.blocks.forEach { block ->
                when (val parsed = block.block) {
                    is MarkdownBlock.Text -> chars += parsed.markdown.length
                    is MarkdownBlock.Table -> {
                        chars += parsed.table.header.sumOf(String::length)
                        chars += parsed.table.rows.sumOf { row -> row.sumOf(String::length) }
                    }
                }
                chars += block.normalized?.length ?: 0
            }
        }
        return chars
    }
}

private val preparationCache = MarkdownPreparationCache()

internal fun cachedPreparedMarkdown(source: String): PreparedMarkdown =
    preparationCache.getOrPrepareFull(source)

internal fun findCachedPreparedMarkdown(source: String): PreparedMarkdown? =
    preparationCache.getFull(source)

internal fun cachedPreparedInlineMarkdown(source: String, inlineOnly: Boolean): PreparedInlineMarkdown =
    preparationCache.getOrPrepareInline(source, inlineOnly)

internal fun findCachedPreparedInlineMarkdown(source: String, inlineOnly: Boolean): PreparedInlineMarkdown? =
    preparationCache.getInline(source, inlineOnly)

internal fun clearMarkdownPreparationCacheForTest() = preparationCache.clear()
internal fun markdownPreparationCacheSizeForTest(): Int = preparationCache.sizeForTest()
internal fun markdownPreparationCacheCharsForTest(): Int = preparationCache.estimatedCharsForTest()

/** Performs only pure string parsing and normalization; safe to call on Dispatchers.Default. */
internal fun prepareMarkdownSource(source: String): PreparedMarkdown {
    val preparedSegments = splitFencedSegments(source).map { segment ->
        val blocks = if (segment.kind == MarkdownSegmentKind.MARKDOWN) {
            splitTableBlocks(segment.content).map { block ->
                when (block) {
                    is MarkdownBlock.Text -> {
                        val normalized = normalizeLatexDelimiters(block.markdown.trim())
                        PreparedMarkdownBlock(block, normalized, containsLatex(normalized))
                    }
                    is MarkdownBlock.Table -> PreparedMarkdownBlock(
                        MarkdownBlock.Table(
                            block.table.copy(
                                header = block.table.header.toList(),
                                rows = block.table.rows.map { it.toList() },
                                alignments = block.table.alignments.toList()
                            )
                        )
                    )
                }
            }
        } else {
            emptyList()
        }
        PreparedMarkdownSegment(segment, blocks.toList())
    }
    return PreparedMarkdown(preparedSegments.toList())
}

/** Trimming, delimiter normalization and latex detection match NativeMarkdownText's sync path. */
internal fun prepareInlineMarkdown(source: String, inlineOnly: Boolean): PreparedInlineMarkdown {
    val normalized = normalizeLatexDelimiters(source.trim(), inlineOnly)
    return PreparedInlineMarkdown(normalized, containsLatex(normalized))
}
