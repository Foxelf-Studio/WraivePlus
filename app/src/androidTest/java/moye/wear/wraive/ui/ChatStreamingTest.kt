package moye.wear.wraive.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.swipeDown
import androidx.wear.compose.material3.AppScaffold
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import moye.wear.wraive.data.DraftStore
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.MessageStatus
import moye.wear.wraive.model.TranscriptionConfig
import moye.wear.wraive.ui.components.WearListScreen
import moye.wear.wraive.ui.components.chatMessageItems
import moye.wear.wraive.ui.screens.ChatScreen
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ChatStreamingTest {
    @get:Rule val compose = createComposeRule()

    private val draftStore = DraftStore(
        InstrumentationRegistry.getInstrumentation().targetContext,
        Gson()
    )

    @Test
    fun inputTipCanBeDismissedAndIsHiddenInMinimalMode() {
        val minimal = mutableStateOf(false)
        val dismissed = mutableStateOf(false)
        val conversation = Conversation(id = "tip", assistantId = "assistant", temporary = true)
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    ChatScreen(conversation, emptyList(), emptyList(), false, true, false,
                        autoFocusInput = false, readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(), startRecording = {}, stopAndTranscribe = { "" },
                        cancelRecording = {}, onSend = { _, _ -> }, onStop = {}, onMessageActions = {},
                        draftStore = draftStore, minimalInputButtons = minimal.value,
                        onDismissInputButtonsTip = if (dismissed.value) null else ({ dismissed.value = true }))
                }
            }
        }
        compose.onNodeWithTag("chat-input-action").performClick()
        compose.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        compose.waitForIdle()
        captureComposer("input-placeholder")
        compose.onNodeWithText("输入内容", useUnmergedTree = true).assertIsDisplayed()
        val text = "喜欢极简样式吗？在外观设置里打开按钮极简化！"
        val list = compose.onNodeWithTag("composer-list")
        list.performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
        captureComposer("input-tip")
        compose.runOnIdle { minimal.value = true }
        compose.onNodeWithText(text).assertDoesNotExist()
        compose.runOnIdle { minimal.value = false }
        list.performScrollToNode(hasText(text))
        compose.onNodeWithContentDescription("关闭提示").performClick()
        compose.runOnIdle { assertTrue(dismissed.value) }
        compose.onNodeWithText(text).assertDoesNotExist()
    }

    private fun captureComposer(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        java.io.File(instrumentation.targetContext.getExternalFilesDir(null), "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun jumpButtonFadesOutDuringRealScrollingAndReturnsAfterScrollingStops() {
        val (state, scope) = openChatWithJumpButton("jump-scroll-chat")
        val finishScroll = CompletableDeferred<Unit>()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle {
                scope.launch {
                    state.scroll {
                        scrollBy(-24f)
                        finishScroll.await()
                    }
                }
            }
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle {
                assertTrue("The test must hold a real list scroll in progress", state.isScrollInProgress)
                assertTrue("Older content must still have newer messages below it", state.canScrollForward)
            }
            // 1.1.1 keeps the outgoing node for its 140ms fade and scale animation.
            compose.onNodeWithTag("chat-jump-to-bottom").assertExists()
            compose.mainClock.advanceTimeBy(200)
            compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
            compose.runOnIdle {
                assertTrue("The button must disappear before the scroll finishes", state.isScrollInProgress)
                finishScroll.complete(Unit)
            }
            compose.mainClock.advanceTimeBy(200)
            compose.runOnIdle { assertTrue("The scroll must have finished", !state.isScrollInProgress) }
            compose.onNodeWithTag("chat-jump-to-bottom").assertIsDisplayed()
        } finally {
            finishScroll.complete(Unit)
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun tappingJumpButtonReturnsToLatestAndRestoresBothBottomPills() {
        val (state, _) = openChatWithJumpButton("jump-tap-chat")
        compose.onNodeWithTag("chat-jump-to-bottom").performTouchInput { click() }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue("A short press must reach the latest message", !state.canScrollForward) }
        compose.onNodeWithTag("chat-bottom").assertIsDisplayed()
        compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
        compose.onNodeWithContentDescription("输入").assertIsDisplayed()
        assertBottomPillsClearLatest("message-jump-tap-chat-30")
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithTag("chat-input-action").performClick()
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
    }

    @Test
    fun holdingJumpButtonOpensInputWithoutJumpingToLatest() {
        val (state, _) = openChatWithJumpButton("jump-hold-chat")
        val before = compose.runOnIdle { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }
        compose.onNodeWithTag("chat-jump-to-bottom").performTouchInput { down(center) }
        try {
            // The button uses a coroutine delay, so keep the pointer down while
            // the UI clock and dispatcher run instead of only advancing event time.
            compose.mainClock.advanceTimeBy(600)
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            compose.onNodeWithTag("chat-jump-to-bottom").performTouchInput { up() }
        }
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals("Holding the button must retain the reading position", before,
                state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset)
            assertTrue("Holding the button must leave newer messages below", state.canScrollForward)
        }
    }

    private fun openChatWithJumpButton(conversationId: String): Pair<LazyListState, CoroutineScope> {
        val conversation = Conversation(id = conversationId, assistantId = "assistant")
        val messages = (1..30).map { index ->
            ChatMessage(id = "$conversationId-$index", conversationId = conversation.id,
                role = MessageRole.ASSISTANT, content = "第 $index 条消息。\n继续阅读历史消息。")
        }
        val state = LazyListState()
        lateinit var scope: CoroutineScope
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    scope = rememberCoroutineScope()
                    ChatScreen(conversation, messages, emptyList(), false, true, false,
                        autoFocusInput = false,
                        readAttachment = { emptyList() }, transcriptionConfig = TranscriptionConfig(),
                        startRecording = {}, stopAndTranscribe = { "" }, cancelRecording = {},
                        onSend = { _, _ -> }, onStop = {}, onMessageActions = {}, draftStore = draftStore,
                        listState = state)
                }
            }
        }
        compose.waitUntil(30_000) { state.layoutInfo.totalItemsCount > messages.size && !state.canScrollForward }
        compose.waitForIdle()
        compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
        compose.onNodeWithContentDescription("输入").assertIsDisplayed()
        assertBottomPillsClearLatest("message-$conversationId-30")
        compose.onNodeWithTag("chat-list").performRotaryScrollInput {
            repeat(10) {
                rotateToScrollVertically(-48f)
                advanceEventTime(16)
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithTag("chat-jump-to-bottom").assertIsDisplayed()
        assertBottomPillsAbsent()
        return state to scope
    }

    private fun assertBottomPillsAbsent() {
        listOf("chat-bottom-control-row", "chat-reasoning-toggle", "chat-input-action").forEach { tag ->
            compose.onNodeWithTag(tag).assertDoesNotExist()
        }
    }

    private fun assertBottomPillsClearLatest(lastMessageTag: String) {
        val row = compose.onNodeWithTag("chat-bottom-control-row").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("chat-reasoning-toggle").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag("chat-input-action").assertIsDisplayed().assertIsEnabled()
        val footer = compose.onNodeWithTag("chat-bottom").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val lastMessage = compose.onNodeWithTag(lastMessageTag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        assertTrue("The latest body must end before the footer", lastMessage.bottom <= footer.top + 1f)
        assertTrue("The latest body and footer must clear the pills by at least 4dp", footer.bottom <= row.top - 4f * density + 1f)
    }

    @Test
    fun rotaryScrollSurvivesStreamedRecompositions() {
        val conversation = Conversation(id = "rotary-chat", assistantId = "assistant")
        val reply = mutableStateOf(ChatMessage(
            id = "rotary-reply", conversationId = conversation.id, role = MessageRole.ASSISTANT,
            content = "表冠滚动时继续生成内容。\n".repeat(80), status = MessageStatus.STREAMING
        ))
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    ChatScreen(conversation, listOf(reply.value), emptyList(), true, true, false,
                        readAttachment = { emptyList() }, transcriptionConfig = TranscriptionConfig(),
                        startRecording = {}, stopAndTranscribe = { "" }, cancelRecording = {},
                        onSend = { _, _ -> }, onStop = {}, onMessageActions = {}, draftStore = draftStore)
                }
            }
        }
        compose.waitForIdle()
        fun position() = compose.onNodeWithTag("chat-list").fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()

        var previous = position()
        repeat(3) {
            compose.runOnIdle { reply.value = reply.value.copy(content = reply.value.content + "追加内容。\n") }
            compose.onNodeWithTag("chat-list").performRotaryScrollInput {
                repeat(6) {
                    rotateToScrollVertically(-48f)
                    advanceEventTime(16)
                }
            }
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
            val current = position()
            assertTrue("The crown must keep scrolling toward older messages after recomposition", current < previous)
            previous = current
        }
        // Reading-position restoration is independent of whether the scroll
        // distance has crossed the compact jump-button threshold.
    }

    @Test
    fun returningFromMessageActionsKeepsTheReadingPosition() {
        val conversation = Conversation(id = "actions-chat", assistantId = "assistant")
        val message = ChatMessage(
            id = "actions-reply", conversationId = conversation.id, role = MessageRole.ASSISTANT,
            content = "从消息操作返回后，应停留在原来的阅读位置。\n".repeat(120)
        )
        val renderedItems = chatMessageItems(listOf(message), markdownEnabled = false)
        lateinit var state: LazyListState
        val showActions = mutableStateOf(false)
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    val stateHolder = rememberSaveableStateHolder()
                    if (showActions.value) {
                        WearListScreen("消息操作") {}
                    } else {
                        stateHolder.SaveableStateProvider("chat") {
                            state = rememberLazyListState()
                            ChatScreen(
                                conversation, listOf(message), emptyList(), false, true, false,
                                readAttachment = { emptyList() }, transcriptionConfig = TranscriptionConfig(),
                                startRecording = {}, stopAndTranscribe = { "" }, cancelRecording = {},
                                onSend = { _, _ -> }, onStop = {}, onMessageActions = { showActions.value = true },
                                draftStore = draftStore, listState = state
                            )
                        }
                    }
                }
            }
        }
        compose.waitUntil(30_000) {
            state.layoutInfo.totalItemsCount == renderedItems.size + 2 && !state.isScrollInProgress &&
                !state.canScrollForward &&
                compose.onAllNodes(androidx.compose.ui.test.hasTestTag("chat-bottom")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithTag("chat-list").performRotaryScrollInput {
            repeat(10) {
                rotateToScrollVertically(-48f)
                advanceEventTime(16)
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val before = compose.runOnIdle {
            assertTrue("The test must start from an older reading position", state.canScrollForward)
            state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset
        }

        compose.runOnIdle { showActions.value = true }
        compose.onNodeWithText("消息操作").assertIsDisplayed()
        compose.runOnIdle { showActions.value = false }
        compose.waitForIdle()
        compose.waitUntil(30_000) {
            state.layoutInfo.totalItemsCount == renderedItems.size + 2 && !state.isScrollInProgress
        }
        compose.runOnIdle {
            assertTrue("Returning must retain newer messages below the reading position", state.canScrollForward)
            assertEquals("Returning from message actions must retain the visible item", before.first, state.firstVisibleItemIndex)
            assertEquals("Returning from message actions must retain its scroll offset", before.second.toFloat(),
                state.firstVisibleItemScrollOffset.toFloat(), 1f)
        }
        compose.onNodeWithTag("chat-jump-to-bottom").assertIsDisplayed()
    }

    @Test
    fun rotaryScrollResumesAfterClosingInput() {
        val conversation = Conversation(id = "input-chat", assistantId = "assistant")
        val reply = ChatMessage(
            conversationId = conversation.id, role = MessageRole.ASSISTANT,
            content = "关闭输入窗口后继续阅读历史消息。\n".repeat(80)
        )
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    ChatScreen(conversation, listOf(reply), emptyList(), false, true, false,
                        readAttachment = { emptyList() }, transcriptionConfig = TranscriptionConfig(),
                        startRecording = {}, stopAndTranscribe = { "" }, cancelRecording = {},
                        onSend = { _, _ -> }, onStop = {}, onMessageActions = {}, draftStore = draftStore)
                }
            }
        }
        compose.onNodeWithContentDescription("输入").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("继续")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.waitForIdle()
        val before = compose.onNodeWithTag("chat-list").fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()
        compose.onNodeWithTag("chat-list").performRotaryScrollInput {
            repeat(6) {
                rotateToScrollVertically(-48f)
                advanceEventTime(16)
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val after = compose.onNodeWithTag("chat-list").fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue("The chat must regain crown focus after closing input", after < before)
    }

    @Test
    fun longMarkdownReplyCanBeOpened() = openLongReply(markdownEnabled = true)

    @Test
    fun longPlainTextReplyCanBeOpened() = openLongReply(markdownEnabled = false)

    @Test
    fun longCodeReplyCanBeOpened() = openLongReply(
        markdownEnabled = true,
        content = "```kotlin\nval text = \"" + "长文本".repeat(5_000) + "\"\n```"
    )

    @Test
    fun veryTallReplyCanBeOpened() = openLongReply(
        markdownEnabled = true,
        content = "这是一条需要完整保留的回复。\n".repeat(6_000)
    )

    @Test
    fun longChunkedMarkdownReplyCanBeOpenedWithTheFirstAndLastBodyChunks() = openChunkedReply(
        markdownEnabled = true,
        content = (1..300).joinToString("\n\n") { "段落 $it：公式 $${"\\frac{x^2}{$it}"}$，保留段落及排序。" }
    )

    @Test
    fun longChunkedPlainReplyCanBeSelectedAndJumpedByTheOriginalMessage() = openChunkedReply(
        markdownEnabled = false,
        content = (1..500).joinToString("\n") { "第 $it 段长文本内容保持原始顺序。".repeat(3) }
    )

    @Test
    fun longProtectedHtmlMessageWithExpandedReasoningStillRendersItsSingleBodyChunk() {
        val conversation = Conversation(id = "protected-long-chat", assistantId = "assistant")
        val message = ChatMessage(id = "protected-long", conversationId = conversation.id,
            role = MessageRole.ASSISTANT,
            reasoning = "分步思考。\n".repeat(100),
            content = "<span>" + "HTML需要保持完整且不能在标记内部切块。".repeat(1_000) + "</span>")
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    ChatScreen(conversation, listOf(message), emptyList(), false, true, true,
                        readAttachment = { emptyList() }, transcriptionConfig = TranscriptionConfig(),
                        startRecording = {}, stopAndTranscribe = { "" }, cancelRecording = {},
                        onSend = { _, _ -> }, onStop = {}, onMessageActions = {}, draftStore = draftStore)
                }
            }
        }
        compose.waitUntil(30_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("message-protected-long")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("chat-list").performScrollToIndex(1)
        compose.onNodeWithTag("message-protected-long").assertIsDisplayed()
        compose.onNodeWithTag("message-protected-long").assertIsDisplayed()
    }

    private fun openChunkedReply(markdownEnabled: Boolean, content: String) {
        val conversation = Conversation(id = "chunked-chat", assistantId = "assistant")
        val message = ChatMessage(id = "chunked-reply", conversationId = conversation.id,
            role = MessageRole.ASSISTANT, content = content)
        val renderedItems = chatMessageItems(listOf(message), markdownEnabled)
        assertTrue("The fixture must produce multiple outer body chunks", renderedItems.size > 1)
        val state = LazyListState()
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    ChatScreen(conversation, listOf(message), emptyList(), false, true, markdownEnabled,
                        readAttachment = { emptyList() }, transcriptionConfig = TranscriptionConfig(),
                        startRecording = {}, stopAndTranscribe = { "" }, cancelRecording = {},
                        onSend = { _, _ -> }, onStop = {}, onMessageActions = {}, draftStore = draftStore,
                        listState = state)
                }
            }
        }
        compose.waitUntil(30_000) {
            state.layoutInfo.totalItemsCount == renderedItems.size + 2 && !state.isScrollInProgress &&
                !state.canScrollForward &&
                compose.onAllNodes(androidx.compose.ui.test.hasTestTag("chat-bottom")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chat-bottom").assertIsDisplayed()
        // User input leaves latest-message following before explicit index jumps.
        compose.onNodeWithTag("chat-list").performRotaryScrollInput {
            rotateToScrollVertically(-48f)
            advanceEventTime(16)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("chat-list").performScrollToIndex(1)
        compose.onNodeWithTag("message-${message.id}").assertIsDisplayed()
        compose.onNodeWithTag("chat-list").performScrollToIndex(renderedItems.lastIndex + 1)
        compose.onNodeWithTag("message-${renderedItems.last().key}").assertIsDisplayed()
        compose.onNodeWithTag("chat-list").performScrollToIndex(renderedItems.size + 1)
        compose.onNodeWithTag("chat-bottom").assertIsDisplayed()
    }

    private fun openLongReply(
        markdownEnabled: Boolean,
        content: String = "这是一条较长的回复，包含需要完整保留的会话内容。\n".repeat(1_000)
    ) {
        val conversation = Conversation(id = "long-chat", assistantId = "assistant")
        val message = ChatMessage(
            id = "long-reply", conversationId = conversation.id, role = MessageRole.ASSISTANT,
            content = content
        )
        val renderedItems = chatMessageItems(listOf(message), markdownEnabled)
        val state = LazyListState()
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    ChatScreen(conversation, listOf(message), emptyList(), false, true, markdownEnabled,
                        readAttachment = { emptyList() }, transcriptionConfig = TranscriptionConfig(),
                        startRecording = {}, stopAndTranscribe = { "" }, cancelRecording = {},
                        onSend = { _, _ -> }, onStop = {}, onMessageActions = {}, draftStore = draftStore,
                        listState = state)
                }
            }
        }
        compose.waitUntil(30_000) {
            state.layoutInfo.totalItemsCount == renderedItems.size + 2 && !state.isScrollInProgress &&
                !state.canScrollForward &&
                compose.onAllNodes(androidx.compose.ui.test.hasTestTag("chat-bottom")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("chat-bottom").assertIsDisplayed()
        compose.onNodeWithTag("chat-list").performRotaryScrollInput {
            rotateToScrollVertically(-48f)
            advanceEventTime(16)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("chat-list").performScrollToIndex(1)
        compose.onNodeWithTag("message-${message.id}").assertIsDisplayed()
        compose.onNodeWithTag("chat-list").performScrollToIndex(renderedItems.lastIndex + 1)
        compose.onNodeWithTag("message-${renderedItems.last().key}").assertIsDisplayed()
    }

    private fun textViews(view: android.view.View): List<android.widget.TextView> = buildList {
        if (view is android.widget.TextView) add(view)
        if (view is android.view.ViewGroup) repeat(view.childCount) { addAll(textViews(view.getChildAt(it))) }
    }

    @Test
    fun streamedGrowthDoesNotPinReadingPositionAndStopRemainsAvailable() {
        val conversation = Conversation(id = "test-chat", assistantId = "assistant", title = "流式回复")
        val generating = mutableStateOf(true)
        val reply = mutableStateOf(ChatMessage(
            id = "reply", conversationId = conversation.id, role = MessageRole.ASSISTANT,
            content = "这是持续生成的回复。\n".repeat(30), status = MessageStatus.STREAMING
        ))
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    ChatScreen(conversation, listOf(reply.value), emptyList(), generating.value, true, true,
                        readAttachment = { emptyList() }, transcriptionConfig = TranscriptionConfig(),
                        startRecording = {}, stopAndTranscribe = { "" }, cancelRecording = {},
                        onSend = { _, _ -> }, onStop = {}, onMessageActions = {}, draftStore = draftStore)
                }
            }
        }
        compose.waitForIdle()
        val stop = compose.onNodeWithTag("chat-floating-stop")
        val stopBounds = stop.assertIsDisplayed().assertIsEnabled().fetchSemanticsNode().boundsInRoot
        val before = compose.onNodeWithTag("message-reply").fetchSemanticsNode().positionInRoot.y
        compose.runOnIdle { reply.value = reply.value.copy(content = reply.value.content + "追加内容。\n".repeat(10)) }
        compose.waitForIdle()
        assertEquals(before, compose.onNodeWithTag("message-reply").fetchSemanticsNode().positionInRoot.y, 1f)
        compose.onNodeWithTag("chat-jump-to-bottom").assertIsDisplayed()
        compose.onNodeWithTag("chat-list").performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertEquals(stopBounds, stop.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription("回到最新消息").assertIsDisplayed()
        val viewport = compose.onNodeWithTag("chat-list").fetchSemanticsNode().boundsInRoot
        val jump = compose.onNodeWithTag("chat-jump-to-bottom").fetchSemanticsNode().boundsInRoot
        assertTrue("Jump and stop controls must stay separate", !jump.overlaps(stopBounds))
        assertTrue("Jump button must be near the bottom of the viewport", jump.top > viewport.center.y)
        assertTrue("Jump button must remain above the bottom input control", jump.bottom < viewport.bottom)
        val readingPosition = compose.onNodeWithTag("message-reply").fetchSemanticsNode().positionInRoot.y
        compose.runOnIdle { reply.value = reply.value.copy(content = reply.value.content + "继续生成。\n".repeat(12)) }
        compose.waitForIdle()
        assertEquals("Reading older content must not be interrupted by new tokens",
            readingPosition, compose.onNodeWithTag("message-reply").fetchSemanticsNode().positionInRoot.y, 1f)

        compose.runOnIdle {
            reply.value = reply.value.copy(status = MessageStatus.COMPLETE)
            generating.value = false
        }
        compose.waitForIdle()
        assertEquals("Finishing must retain the visible reading position", readingPosition,
            compose.onNodeWithTag("message-reply").fetchSemanticsNode().positionInRoot.y, 1f)
        compose.onNodeWithTag("chat-jump-to-bottom").performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithTag("chat-bottom").assertIsDisplayed()
        val lastItem = chatMessageItems(listOf(reply.value), markdownEnabled = true).last()
        assertBottomPillsClearLatest("message-${lastItem.key}")
        compose.onNodeWithContentDescription("停止").assertDoesNotExist()
    }
}
