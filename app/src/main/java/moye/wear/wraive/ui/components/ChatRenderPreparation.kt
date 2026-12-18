package moye.wear.wraive.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moye.wear.wraive.model.ChatMessage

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
    val markdown: Boolean, val items: List<ChatMessageItem>
) {
    fun matches(messages: List<ChatMessage>, expanded: List<String>, showReasoning: Boolean, markdown: Boolean): Boolean =
        this.messages == messages && this.expanded == expanded &&
            this.showReasoning == showReasoning && this.markdown == markdown
}

@Composable
internal fun rememberPreparedChatItems(
    conversationId: String, messages: List<ChatMessage>, expanded: List<String>, showReasoning: Boolean, markdown: Boolean,
    materializeAllBodyChunks: Boolean = false
): PreparedChatItems {
    // Compare immutable input lists directly. A same-length replacement or status
    // transition in the same millisecond is still a different render.
    val needsWorker = remember(messages, expanded, showReasoning, materializeAllBodyChunks) {
        materializeAllBodyChunks || messages.any {
            it.content.length >= 4_000 || (showReasoning && it.id in expanded && it.reasoning.length >= 8_000)
        }
    }
    fun prepare() = PreparedChatItems(conversationId, messages, expanded, showReasoning, markdown,
        chatMessageItems(messages, expanded, showReasoning, markdown, materializeAllBodyChunks))
    val immediate = remember(conversationId, messages, expanded, showReasoning, markdown, materializeAllBodyChunks) {
        if (needsWorker) null else prepare()
    }
    val empty = remember(conversationId) {
        PreparedChatItems(conversationId, emptyList(), emptyList(), false, markdown, emptyList())
    }
    val prepared by produceState(immediate ?: empty, conversationId, messages, expanded, showReasoning, markdown, materializeAllBodyChunks) {
        value = immediate ?: withContext(Dispatchers.Default) { prepare() }
    }
    // A growing reply can cross the worker threshold mid-stream. Keep the previous
    // rows mounted until the next plan is ready, without exposing a different chat.
    return immediate ?: prepared.takeIf { it.conversationId == conversationId && messages.isNotEmpty() &&
        it.showReasoning == showReasoning && it.markdown == markdown } ?: empty
}
