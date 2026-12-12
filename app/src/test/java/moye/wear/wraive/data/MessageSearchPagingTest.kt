package moye.wear.wraive.data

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
}

private fun targetPageLimit(totalMessages: Int, targetIndex: Int, pageSize: Int): Int? {
    val messages = (0 until totalMessages).map { index ->
        ChatMessage(id = "message-$index", conversationId = "conversation", role = MessageRole.USER, content = "")
    }
    return targetMessagePageLimit(messages, "message-$targetIndex", pageSize)
}
