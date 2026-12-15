package moye.wear.wraive.data

import com.google.gson.Gson
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Test

class MessageSearchPagingTest {
    @Test
    fun targetWindowRoundsUpToWholeHistoryPages() {
        assertEquals(40, targetPageLimit(totalMessages = 40, targetIndex = 0, pageSize = 40))
        assertEquals(40, targetPageLimit(totalMessages = 41, targetIndex = 1, pageSize = 40))
        assertEquals(80, targetPageLimit(totalMessages = 90, targetIndex = 10, pageSize = 40))
        assertEquals(120, targetPageLimit(totalMessages = 90, targetIndex = 0, pageSize = 40))
    }

    @Test
    fun deletedOrForeignTargetDoesNotProduceAnAnchor() {
        val messages = (0 until 90).map { index ->
            ChatMessage(id = "message-$index", conversationId = "conversation", role = MessageRole.USER, content = "")
        }
        assertEquals(null, targetMessagePageLimit(messages, "missing", 40))
        assertEquals(null, targetMessagePageLimit(emptyList(), "message-0", 40))
    }

    @Test
    fun boundedPageCacheEvictsLeastRecentlyUsedAndOversizedConversation() {
        val cache = MessagePageCache(maxBytes = 1_024, maxConversations = 2)
        cache.put("a", cachedPage("a"))
        cache.put("b", cachedPage("b"))
        assertEquals("a", cache.get("a")?.messages?.single()?.conversationId) // make a MRU
        cache.put("c", cachedPage("c"))
        assertEquals(null, cache.get("b"))
        assertEquals("a", cache.get("a")?.messages?.single()?.conversationId)
        assertEquals("c", cache.get("c")?.messages?.single()?.conversationId)

        cache.put("huge", cachedPage("huge", contentLength = 2_000))
        assertEquals(null, cache.get("huge"))
        assertEquals(2, cache.statsForTest().first)
        assert(cache.statsForTest().second <= 1_024)
    }

    @Test
    fun timelineReaderSkipsLargeSubtreesAndAcceptsCompactLegacyFields() {
        val content = "timeline text"
        val fields = readTimelineFields(
            """{"a":"id","b":"conversation","c":"USER","d":"$content","f":[{"uri":"${"x".repeat(250_000)}"}],"e":"reasoning"}""",
            Gson()
        )
        assertEquals(MessageRole.USER, fields.first)
        assertEquals(content, fields.second)
    }

    @Test(expected = Exception::class)
    fun timelineReaderRejectsBrokenJsonRow() {
        readTimelineFields("{broken", Gson())
    }

    private fun cachedPage(conversationId: String, contentLength: Int = 20) = CachedMessagePage(
        limit = 1,
        rowCount = 1,
        cursor = MessageCursor(1, "id"),
        exhausted = false,
        messages = listOf(
            ChatMessage(
                id = "id",
                conversationId = conversationId,
                role = MessageRole.USER,
                content = "x".repeat(contentLength),
                createdAt = 1
            )
        )
    )
}

private fun targetPageLimit(totalMessages: Int, targetIndex: Int, pageSize: Int): Int? {
    val messages = (0 until totalMessages).map { index ->
        ChatMessage(id = "message-$index", conversationId = "conversation", role = MessageRole.USER, content = "")
    }
    return targetMessagePageLimit(messages, "message-$targetIndex", pageSize)
}
