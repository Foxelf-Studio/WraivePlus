package moye.wear.wraive.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.MessageStatus

private data class BodyChunkCacheEntry(val source: String, val markdown: Boolean, val chunks: List<MessageBodyChunk>)
private val bodyChunkCache = ArrayDeque<BodyChunkCacheEntry>()
private const val BODY_CACHE_CHAR_BUDGET = 512_000

/** Immutable source chunks only: no Context, Views, Drawables or attached mutable spans. */
internal fun cachedMessageBodyChunks(source: String, markdown: Boolean): List<MessageBodyChunk> {
    synchronized(bodyChunkCache) {
        bodyChunkCache.firstOrNull { it.markdown == markdown && it.source === source }?.let { return it.chunks }
    }
    val chunks = splitMessageBody(source, markdown)
    if (source.length <= BODY_CACHE_CHAR_BUDGET) synchronized(bodyChunkCache) {
        bodyChunkCache.addFirst(BodyChunkCacheEntry(source, markdown, chunks))
        while (bodyChunkCache.size > 12 || bodyChunkCache.sumOf { it.source.length } > BODY_CACHE_CHAR_BUDGET) bodyChunkCache.removeLast()
    }
    return chunks
}

internal data class PreparedChatItems(
    val conversationId: String, val messages: List<ChatMessage>, val expanded: List<String>, val showReasoning: Boolean,
    val markdown: Boolean, val messageKey: String, val items: List<ChatMessageItem>
) {
    fun matches(messages: List<ChatMessage>, expanded: List<String>, showReasoning: Boolean, markdown: Boolean): Boolean =
        this.messageKey == messageIdentityKey(messages) &&
            this.expanded == expanded && this.showReasoning == showReasoning && this.markdown == markdown
}

internal fun messageIdentityKey(messages: List<ChatMessage>): String = buildString {
    messages.forEach { message ->
        append(message.id).append(':').append(message.updatedAt).append(':')
            .append(message.content.length).append(':').append(message.reasoning.length).append(';')
    }
}

@Composable
internal fun rememberPreparedChatItems(
    conversationId: String, messages: List<ChatMessage>, expanded: List<String>, showReasoning: Boolean, markdown: Boolean,
    materializeAllBodyChunks: Boolean = false
): PreparedChatItems {
    val needsWorker = remember(messageIdentityKey(messages), materializeAllBodyChunks) {
        materializeAllBodyChunks || messages.any {
            it.content.length >= 4_000 ||
                (it.reasoning.length >= 8_000 && (it.content.isNotBlank() || it.status != MessageStatus.STREAMING))
        }
    }
    val messagesKey = messageIdentityKey(messages)
    val immediate = remember(messagesKey, expanded, showReasoning, markdown, materializeAllBodyChunks) {
        if (needsWorker) null else PreparedChatItems(conversationId, messages, expanded, showReasoning, markdown, messagesKey,
            chatMessageItems(messages, expanded, showReasoning, markdown, materializeAllBodyChunks))
    }
    val empty = remember(conversationId) { PreparedChatItems(conversationId, emptyList(), emptyList(), false, markdown, "", emptyList()) }
    val prepared by produceState(immediate ?: empty, conversationId, messagesKey, expanded, showReasoning, markdown, materializeAllBodyChunks) {
        value = immediate ?: withContext(Dispatchers.Default) {
            PreparedChatItems(conversationId, messages, expanded, showReasoning, markdown, messagesKey,
                chatMessageItems(messages, expanded, showReasoning, markdown, materializeAllBodyChunks))
        }
    }
    // Streaming retains the last completed version until the next immutable plan is ready.
    val candidate = immediate ?: prepared.takeIf { it.conversationId == conversationId } ?: empty
    return if (candidate.matches(messages, expanded, showReasoning, markdown)) candidate else empty
}
