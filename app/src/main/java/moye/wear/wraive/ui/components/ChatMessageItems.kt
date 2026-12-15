package moye.wear.wraive.ui.components

import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.MessageRole

internal enum class MessagePart {
    FULL, HEADER, REASONING, FOOTER,
    BODY_FIRST, BODY, BODY_LAST,
    TABLE_FIRST, TABLE, TABLE_LAST
}

internal data class ChatMessageItem(
    val message: ChatMessage,
    val part: MessagePart,
    val reasoningText: String = "",
    val offset: Int = 0,
    val bodyText: String? = null,
    val bodyHasHeader: Boolean = false,
    val bodyHasFooter: Boolean = false,
    val tablePage: LargeTablePage? = null
) {
    val key: String
        get() = if (tablePage != null) "${message.id}:TABLE:$offset" else when (part) {
            MessagePart.FULL, MessagePart.HEADER -> message.id
            MessagePart.BODY_FIRST -> if (bodyHasHeader) "${message.id}:BODY:$offset" else message.id
            MessagePart.BODY, MessagePart.BODY_LAST -> "${message.id}:BODY:$offset"
            else -> "${message.id}:${part.name}:$offset:${tablePage?.sourceRow ?: 0}"
        }
}

internal fun chatMessageItems(
    messages: List<ChatMessage>,
    expandedIds: List<String>,
    showReasoning: Boolean,
    markdownEnabled: Boolean = true,
    materializeAllBodyChunks: Boolean = false
): List<ChatMessageItem> = buildList {
    messages.forEach { message ->
        val hasMultiRowTable = markdownEnabled && message.content.count { it == '\n' } >= 14 &&
            message.content.contains('|') && message.content.contains("---")
        val shouldPrepareBody = materializeAllBodyChunks || message.content.length >= 4_000 || hasMultiRowTable
        val chunks = if (message.role == MessageRole.ASSISTANT && shouldPrepareBody
        ) {
            cachedMessageBodyChunks(message.content, markdownEnabled)
        } else emptyList()
        val expanded = showReasoning && message.role == MessageRole.ASSISTANT &&
            message.id in expandedIds && message.reasoning.isNotBlank()
        if (expanded) {
            add(ChatMessageItem(message, MessagePart.HEADER))
            var offset = 0
            splitReasoning(message.reasoning).forEach { chunk ->
                add(ChatMessageItem(message, MessagePart.REASONING, chunk, offset))
                offset += chunk.length
            }
        }
        if (chunks.size > 1 || (shouldPrepareBody && markdownEnabled && chunks.isNotEmpty()) ||
            (shouldPrepareBody && expanded && chunks.isNotEmpty())) {
            val parts = chunks.flatMap { chunk -> splitBodyChunkForRendering(chunk, markdownEnabled) }
            parts.forEachIndexed { index, body ->
                val first = index == 0
                val last = index == parts.lastIndex
                if (parts.size == 1 && body.tablePage == null && !expanded) {
                    add(ChatMessageItem(message, MessagePart.FULL, bodyText = body.text, offset = body.offset))
                    return@forEachIndexed
                }
                val bodyPart = when {
                    body.tablePage != null && body.tablePage.first -> MessagePart.TABLE_FIRST
                    body.tablePage != null && body.tablePage.last -> MessagePart.TABLE_LAST
                    body.tablePage != null -> MessagePart.TABLE
                    first -> MessagePart.BODY_FIRST
                    last -> if (parts.size > 1) MessagePart.BODY_LAST else MessagePart.FULL
                    else -> MessagePart.BODY
                }
                add(ChatMessageItem(message, bodyPart, offset = body.offset, bodyText = body.text,
                    bodyHasHeader = expanded || !first, bodyHasFooter = !last, tablePage = body.tablePage))
            }
        } else if (expanded) {
            add(ChatMessageItem(message, MessagePart.FOOTER))
        } else {
            add(ChatMessageItem(message, MessagePart.FULL))
        }
    }
}

private data class RenderBodyPart(val offset: Int, val text: String? = null, val tablePage: LargeTablePage? = null)

/** Turn a table block protected by the body chunker into a set of outer LazyColumn items. */
private fun splitBodyChunkForRendering(chunk: MessageBodyChunk, markdownEnabled: Boolean): List<RenderBodyPart> {
    if (!markdownEnabled) return listOf(RenderBodyPart(chunk.offset, text = chunk.source))
    val source = chunk.source
    val lines = source.splitToSequence('\n').toList()
    val starts = IntArray(lines.size)
    var cursor = 0
    lines.forEachIndexed { index, line ->
        starts[index] = cursor
        cursor += line.length + if (index < lines.lastIndex) 1 else 0
    }
    val parts = ArrayList<RenderBodyPart>()
    var textStart = 0
    var lineIndex = 0
    while (lineIndex + 1 < lines.size) {
        val pairIsTable = splitTableBlocks("${lines[lineIndex]}\n${lines[lineIndex + 1]}")
            .singleOrNull() is MarkdownBlock.Table
        if (pairIsTable) {
            var after = lineIndex + 2
            while (after < lines.size && lines[after].isNotBlank() && lines[after].contains('|')) after++
            val start = starts[lineIndex]
            val end = if (after < lines.size) starts[after] else source.length
            if (start > textStart) {
                val before = source.substring(textStart, start)
                if (before.isNotBlank()) parts += RenderBodyPart(chunk.offset + textStart, text = before)
            }
            val tableSource = source.substring(start, end).trimEnd()
            val table = (splitTableBlocks(tableSource).singleOrNull() as? MarkdownBlock.Table)?.table
            val pages = table?.let(::paginateLargeTable)
            if (pages != null && pages.size > 1) {
                pages.forEach { page ->
                    parts += RenderBodyPart(chunk.offset + start, tablePage = page)
                }
            } else {
                parts += RenderBodyPart(chunk.offset + start, text = source.substring(start, end))
            }
            textStart = end
            lineIndex = after
        } else {
            lineIndex++
        }
    }
    if (textStart < source.length) {
        val trailing = source.substring(textStart)
        if (trailing.isNotBlank()) parts += RenderBodyPart(chunk.offset + textStart, text = trailing)
    }
    return parts.ifEmpty { listOf(RenderBodyPart(chunk.offset, text = chunk.source)) }
}

internal fun splitReasoning(text: String): List<String> = buildList {
    var start = 0
    while (start < text.length) {
        var end = (start + 768).coerceAtMost(text.length)
        if (end < text.length) {
            var lineEnd = end
            while (lineEnd > start && text[lineEnd - 1] != '\n') lineEnd--
            if (lineEnd > start) {
                end = lineEnd
            } else if (text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) {
                end--
            }
        }
        add(text.substring(start, end))
        start = end
    }
}
