package moye.wear.wraive.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.wear.compose.material3.AppScaffold
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import moye.wear.wraive.data.DraftStore
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.MessageStatus
import moye.wear.wraive.model.TranscriptionConfig
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import moye.wear.wraive.ui.screens.ChatScreen
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MessageReasoningUiTest {
    @get:Rule val compose = createComposeRule()

    private val draftStore = DraftStore(
        InstrumentationRegistry.getInstrumentation().targetContext,
        Gson()
    )

    private val reply = mutableStateOf(ChatMessage(
        id = "reply", conversationId = "chat", role = MessageRole.ASSISTANT,
        content = "出门前看看天气。", reasoning = "先确认天气，再决定出行安排。"
    ))
    private val showReasoning = mutableStateOf(true)
    private val list = LazyListState()

    private fun showChat(quickAsk: Boolean = false) {
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    ChatScreen(
                        conversation = Conversation(id = "chat", assistantId = "assistant", title = "出行建议", quickAsk = quickAsk),
                        messages = listOf(reply.value), quickPhrases = emptyList(),
                        generating = reply.value.status == MessageStatus.STREAMING,
                        showReasoning = showReasoning.value, markdownEnabled = false,
                        autoFocusInput = false,
                        readAttachment = { emptyList() }, transcriptionConfig = TranscriptionConfig(),
                        startRecording = {}, stopAndTranscribe = { "" }, cancelRecording = {},
                        onSend = { _, _ -> }, onStop = {}, onMessageActions = {},
                        draftStore = draftStore, listState = list
                    )
                }
            }
        }
    }

    @Test
    fun reasoningHasItsOwnTouchTargetAndRespectsTheVisibilitySetting() {
        showChat()
        compose.onNodeWithText(reply.value.reasoning).assertDoesNotExist()
        compose.onNodeWithText(reply.value.content, useUnmergedTree = true).performClick()
        compose.onNodeWithText(reply.value.reasoning).assertDoesNotExist()
        header().assertTextContains("已思考").assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已收起"))
            .performClick()
        compose.onNodeWithText(reply.value.reasoning).assertIsDisplayed()
        header().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已展开"))
            .performClick()
        compose.onNodeWithText(reply.value.reasoning).assertDoesNotExist()
        compose.runOnIdle { showReasoning.value = false }
        header().assertDoesNotExist()
    }

    @Test
    fun expandingStreamingReasoningKeepsTheReadingPosition() {
        reply.value = reply.value.copy(
            content = "", reasoning = "先确认目的地的天气。\n".repeat(30), status = MessageStatus.STREAMING
        )
        showChat()
        header().assertTextContains("正在思考").performClick()
        compose.onNodeWithTag("chat-list").performScrollToIndex(1)
        compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true).assertDoesNotExist()
        val readingPosition = compose.runOnIdle { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }
        compose.runOnIdle { reply.value = reply.value.copy(reasoning = reply.value.reasoning + "再安排路线。\n".repeat(20)) }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals("Expanding disables automatic following while reading", readingPosition,
                list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
            assertTrue("The expanded reasoning still has newer content below", list.canScrollForward)
        }
        header().performClick()
        compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true).assertExists()
    }

    @Test
    fun longReasoningStreamsInOneFullItemWithoutReplacingThePreviewWithAPlaceholder() {
        reply.value = reply.value.copy(
            content = "", reasoning = "先核对已有信息，再逐步分析每一种可能的情况。\n".repeat(1_500),
            status = MessageStatus.STREAMING
        )
        showChat()
        assertTrue("Exercise the asynchronous preparation threshold", reply.value.reasoning.length >= 8_000)
        val initialHeight = compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.height
        val bottom = compose.onNodeWithTag("chat-bottom").fetchSemanticsNode().boundsInRoot.top
        repeat(10) {
            compose.runOnIdle { reply.value = reply.value.copy(reasoning = reply.value.reasoning + "\n继续核对第 $it 行。") }
            compose.waitForIdle()
            compose.onNodeWithTag("chat-preparing-body").assertDoesNotExist()
            compose.onNodeWithTag("chat-preparing-bottom").assertDoesNotExist()
            compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true)
                .assertIsDisplayed()
                .assert(hasAnyAncestor(hasTestTag("message-reply")))
            assertEquals("New lines must keep the capped preview height stable", initialHeight,
                compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true)
                    .fetchSemanticsNode().boundsInRoot.height, 1f)
            assertEquals("A capped preview must keep the footer stable", bottom,
                compose.onNodeWithTag("chat-bottom").fetchSemanticsNode().boundsInRoot.top, 1f)
            compose.runOnIdle {
                assertEquals("Title, the existing FULL bubble, and bottom are the only list items", 3,
                    list.layoutInfo.totalItemsCount)
                assertTrue("Appending to a capped preview must not grow the list", !list.canScrollForward)
            }
        }
    }

    @Test
    fun longReasoningScrollsInsideBoundedPanelAndKeepsOuterListStable() {
        reply.value = reply.value.copy(
            content = "", reasoning = "先核对信息。\n".repeat(1_500) + "思考末尾标记", status = MessageStatus.STREAMING
        )
        showChat()
        header().performClick()
        compose.onNodeWithTag("chat-list").performScrollToIndex(1)
        compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true).assertDoesNotExist()
        val panel = compose.onNodeWithTag("reasoning-scroll", useUnmergedTree = true)
        val bounds = panel.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("reasoning-scrollbar", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { assertEquals(3, list.layoutInfo.totalItemsCount) }
        compose.onNodeWithText("思考末尾标记", substring = true, useUnmergedTree = true).assertDoesNotExist()
        val before = compose.runOnIdle { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }
        panel.performScrollToNode(hasText("思考末尾标记", substring = true))
        assertTrue(panel.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() > 0)
        compose.runOnIdle { reply.value = reply.value.copy(reasoning = reply.value.reasoning + "\n继续分析。".repeat(100)) }
        compose.waitForIdle()
        assertEquals(bounds, panel.fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle { assertEquals(before, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset) }
        compose.onNodeWithTag("chat-floating-stop").assertIsDisplayed()
        header().performClick()
        compose.runOnIdle { assertEquals("Collapsing restores one FULL item", 3, list.layoutInfo.totalItemsCount) }
    }

    @Test
    fun flingReachingAnEdgeDoesNotMoveTheChat() {
        reply.value = reply.value.copy(content = "", reasoning = "推理\n".repeat(256) + "最后一行",
            status = MessageStatus.STREAMING)
        showChat()
        header().performClick()
        val panel = compose.onNodeWithTag("reasoning-scroll", useUnmergedTree = true)
        val start = compose.runOnIdle { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }
        fun checkEdge(bottom: Boolean) {
            compose.waitForIdle()
            val range = panel.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            assertEquals(if (bottom) range.maxValue() else 0f, range.value(), 1f)
            compose.runOnIdle {
                assertEquals("Fling escaped into chat", start, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
            }
        }
        val height = panel.fetchSemanticsNode().boundsInRoot.height
        panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, height * 0.55f) }
        compose.waitForIdle()
        panel.performTouchInput { swipeDown(startY = height * 0.25f, endY = height * 0.62f, durationMillis = 75) }
        checkEdge(false)
        panel.performScrollToIndex(1)
        panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -height * 0.55f) }
        compose.waitForIdle()
        panel.performTouchInput { swipeUp(startY = height * 0.72f, endY = height * 0.35f, durationMillis = 75) }
        checkEdge(true)
    }

    @Test
    fun scrollingBeyondReasoningEdgesRespectsScreenShape() {
        val config = InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration
        if (!config.isScreenRound && config.screenWidthDp.toFloat() / config.screenHeightDp !in 0.8f..1.25f) {
            checkIndependentPhoneScrolling()
            return
        }
        reply.value = reply.value.copy(content = "", reasoning = "推理\n".repeat(256) + "最后一行",
            status = MessageStatus.STREAMING)
        showChat()
        header().performClick()
        val panel = compose.onNodeWithTag("reasoning-scroll", useUnmergedTree = true)
        val viewport = compose.onNodeWithTag("chat-list").fetchSemanticsNode().boundsInRoot
        assertTrue(panel.fetchSemanticsNode().boundsInRoot.height >= viewport.height * 0.75f)
        fun position() = compose.runOnIdle { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }
        val start = position()
        panel.performTouchInput { swipeDown(durationMillis = 240) }
        compose.waitForIdle()
        val earlier = position()
        assertTrue("Dragging past the start should reveal older chat", earlier != start)
        panel.performTouchInput { swipeUp(durationMillis = 240) }
        compose.waitForIdle()
        assertTrue(panel.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() > 0)
        assertEquals("An inner swipe should stay in the panel until its boundary", earlier, position())
        panel.performScrollToIndex(1)
        panel.performTouchInput { swipeUp(durationMillis = 150) }
        compose.waitForIdle()
        assertTrue("Dragging past the end should reveal newer chat", earlier != position())
        // The outer list may carry the last line past the viewport after the fling.
        val scroll = panel.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals(scroll.maxValue(), scroll.value(), 1f)
    }

    private fun checkIndependentPhoneScrolling() {
        reply.value = reply.value.copy(content = "正文仍然可以单独滚动。\n".repeat(100),
            reasoning = "推理\n".repeat(256) + "最后一行", status = MessageStatus.STREAMING)
        showChat()
        val chat = compose.onNodeWithTag("chat-list")
        chat.performScrollToIndex(1)
        header().performClick()
        val panel = compose.onNodeWithTag("reasoning-scroll", useUnmergedTree = true).assertIsDisplayed()
        fun chatPosition() = compose.runOnIdle { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }
        fun innerPosition() = panel.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        val start = chatPosition()
        assertTrue("Outer chat must be able to move in both directions", list.canScrollBackward && list.canScrollForward)
        panel.performTouchInput { swipeDown(durationMillis = 200) }
        assertEquals("Top edge must keep chat still", start, chatPosition())
        panel.performTouchInput { swipeUp(durationMillis = 240) }
        compose.waitForIdle()
        assertTrue("Inner scrolling must still work", innerPosition().value() > 0f)
        assertEquals(start, chatPosition())
        panel.performScrollToIndex(1)
        panel.performTouchInput { swipeUp(durationMillis = 100) }
        assertEquals("Bottom fling must keep chat still", start, chatPosition())
        assertEquals(innerPosition().maxValue(), innerPosition().value(), 1f)
        chat.performTouchInput { swipeUp(startY = height * 0.90f, endY = height * 0.78f) }
        assertTrue("Dragging outside the panel must scroll the chat", start != chatPosition())
    }

    @Test
    fun progressDistinguishesWaitingThinkingReplyingAndFailure() {
        reply.value = reply.value.copy(content = "", reasoning = "", status = MessageStatus.STREAMING)
        showChat()
        compose.onNodeWithText("等待回复").assertIsDisplayed()
        compose.runOnIdle { reply.value = reply.value.copy(reasoning = "先了解天气。") }
        header().assertTextContains("正在思考")
        compose.onNodeWithText("思考中").assertDoesNotExist()
        compose.onNodeWithText("等待回复").assertDoesNotExist()
        compose.runOnIdle { reply.value = reply.value.copy(content = "带一把伞。") }
        compose.onNodeWithText("回复中").assertIsDisplayed()
        header().assertTextContains("已思考")
        compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true).assertDoesNotExist()
        compose.runOnIdle { reply.value = reply.value.copy(status = MessageStatus.COMPLETE, updatedAt = reply.value.updatedAt + 1) }
        compose.onNodeWithText("回复中").assertDoesNotExist()
        compose.onNodeWithText("带一把伞。").assertIsDisplayed()
        compose.runOnIdle { reply.value = reply.value.copy(status = MessageStatus.FAILED, error = "连接中断", updatedAt = reply.value.updatedAt + 1) }
        compose.onNodeWithText("回复失败").assertIsDisplayed()
        compose.onNodeWithText("连接中断").assertIsDisplayed()
        compose.runOnIdle { reply.value = reply.value.copy(status = MessageStatus.CANCELLED, error = null, updatedAt = reply.value.updatedAt + 1) }
        compose.onNodeWithText("已停止").assertIsDisplayed()
        compose.runOnIdle { reply.value = reply.value.copy(status = MessageStatus.COMPLETE, updatedAt = reply.value.updatedAt + 1) }
        compose.onNodeWithTag("chat-list").performScrollToIndex(1)
        compose.onNodeWithText("已停止").assertDoesNotExist()
        compose.onNodeWithText(reply.value.content).assertIsDisplayed()
    }

    @Test
    fun firstBodyDeltaImmediatelyCollapsesThePreviewAndRetainsTheDuration() {
        reply.value = reply.value.copy(content = "", reasoning = "", reasoningMs = 0,
            status = MessageStatus.STREAMING)
        showChat()
        compose.runOnIdle { reply.value = reply.value.copy(reasoning = "先查天候，再排路线。\n") }
        header().assertTextContains("正在思考")
        compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { reply.value = reply.value.copy(content = "建议带伞。", reasoningMs = 63_000) }
        compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true).assertDoesNotExist()
        header().assertTextContains("已思考 1 分 3 秒").performClick()
        compose.onNodeWithText(reply.value.reasoning.trimEnd()).assertIsDisplayed()
        header().performClick()
        compose.onNodeWithText(reply.value.reasoning.trimEnd()).assertDoesNotExist()
    }

    @Test
    fun disablingReasoningHidesBothTheHeaderAndAutomaticWindow() {
        reply.value = reply.value.copy(content = "", reasoning = "分析过程\n".repeat(20), status = MessageStatus.STREAMING)
        showChat()
        compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { showReasoning.value = false }
        compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true).assertDoesNotExist()
        header().assertDoesNotExist()
    }

    @Test
    fun quickAskExplicitlyNeverShowsAutomaticReasoningPreview() {
        reply.value = reply.value.copy(content = "", reasoning = "快速问答忽略该思考字段。", status = MessageStatus.STREAMING)
        showChat(quickAsk = true)
        compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true).assertDoesNotExist()
        header().assertDoesNotExist()
    }

    @Test
    fun terminalStatusesImmediatelyCollapseThePreviewEvenWithoutBodyText() {
        reply.value = reply.value.copy(content = "", reasoning = "思考内容。", status = MessageStatus.STREAMING)
        showChat()
        listOf(MessageStatus.COMPLETE, MessageStatus.FAILED, MessageStatus.CANCELLED).forEach { status ->
            compose.runOnIdle {
                reply.value = reply.value.copy(status = MessageStatus.STREAMING, reasoningMs = 0, updatedAt = reply.value.updatedAt + 1)
            }
            compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true).assertExists()
            compose.runOnIdle {
                reply.value = reply.value.copy(status = status, reasoningMs = 61_000L, updatedAt = reply.value.updatedAt + 1)
            }
            compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true).assertDoesNotExist()
            header().assertTextContains("已思考 1 分 1 秒")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已收起"))
        }
    }

    private fun header() = compose.onNodeWithTag("reasoning-header-reply")
}
