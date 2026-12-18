package moye.wear.wraive.ui.screens

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.wear.compose.material3.AppScaffold
import com.google.gson.Gson
import moye.wear.wraive.data.DraftStore
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.MessageStatus
import moye.wear.wraive.model.TranscriptionConfig
import moye.wear.wraive.ui.components.chatMessageItems
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h240dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatBottomControlsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun inputPillsMustCompletelyExitBeforeJumpAppearsAndReturnWithoutOverlap() {
        checkControlTransition(generating = false)
    }

    @Test
    fun floatingStopStaysVisibleAndNewTokensDoNotInterruptReading() {
        checkControlTransition(generating = true)
    }

    @Test
    @Config(qualifiers = "w224dp-h224dp-round-mdpi")
    fun roundWaitingAndThinkingAreCentredAboveControls() = checkThinkingPosition(true)

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-mdpi")
    fun smallRoundDisplayKeepsPreviewClearOfStop() = checkThinkingPosition(true)

    @Test
    @Config(qualifiers = "w220dp-h220dp-notround-mdpi")
    fun squareWatchReasoningUsesMostOfTheScreen() = checkThinkingPosition(false)

    @Test
    @Config(qualifiers = "w360dp-h800dp-notround-mdpi")
    fun rectangularWaitingAndThinkingAlignWithBottomControls() = checkThinkingPosition(false)

    private fun checkThinkingPosition(round: Boolean) {
        val conversation = Conversation(id = "position", assistantId = "assistant")
        val prompt = ChatMessage(id = "prompt", conversationId = conversation.id, role = MessageRole.USER,
            content = "解释一下这个公式")
        val history = prompt.copy(id = "older", content = "之前的提问。".repeat(260))
        val reply = mutableStateOf(ChatMessage(id = "reply", conversationId = conversation.id,
            role = MessageRole.ASSISTANT, content = "", status = MessageStatus.STREAMING))
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    ChatScreen(conversation, listOf(history, prompt, reply.value), emptyList(), true, true, false,
                        autoFocusInput = false, readAttachment = { emptyList() }, transcriptionConfig = TranscriptionConfig(),
                        startRecording = {}, stopAndTranscribe = { "" }, cancelRecording = {}, onSend = { _, _ -> },
                        onStop = {}, onMessageActions = {}, draftStore = DraftStore(compose.activity, Gson()))
                }
            }
        }
        val width = compose.activity.resources.configuration.screenWidthDp
        fun checkPosition(stage: String) {
            compose.waitForIdle()
            save("$width-$stage.png")
            val viewport = compose.onNodeWithTag("chat-list").fetchSemanticsNode().boundsInRoot
            val stop = compose.onNodeWithTag("chat-floating-stop").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val bubble = compose.onNodeWithTag("message-reply").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$stage: $stop overlaps $bubble", bubble.bottom <= stop.top)
            if (round) {
                assertEquals("$stage: $bubble vs $viewport", viewport.center.y, bubble.center.y, 12f)
                assertTrue((stop.center - viewport.center).getDistance() + stop.width / 2 <= viewport.width / 2)
            } else {
                assertTrue(stop.right >= viewport.right - 20f)
                assertTrue(stop.bottom >= viewport.bottom - 36f)
                assertTrue(stop.top - bubble.bottom <= 10f)
            }
        }
        checkPosition("waiting")
        compose.runOnIdle { reply.value = reply.value.copy(reasoning = "先确定三角形三个顶点的位置，再检查边长和面积之间的关系。".repeat(80)) }
        checkPosition("thinking")
        compose.onNodeWithTag("reasoning-header-reply").performClick()
        val panel = compose.onNodeWithTag("reasoning-scroll", useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        save("$width-expanded.png")
        assertTrue("Opening the panel should reveal it above the controls",
            panel.bottom <= compose.onNodeWithTag("chat-floating-stop").fetchSemanticsNode().boundsInRoot.top)
        val viewport = compose.onNodeWithTag("chat-list").fetchSemanticsNode().boundsInRoot
        assertEquals("Long reasoning must scale with available screen height",
            viewport.height * (if (width == 360) 0.55f else 0.8f), panel.height, 2f)
        // Drag outside the large inner list to scroll the conversation.
        drag(65f, atEdge = true)
        save("$width-scrolled.png")
        val stop = compose.onNodeWithTag("chat-floating-stop").fetchSemanticsNode().boundsInRoot
        val bubble = compose.onNodeWithTag("message-reply").fetchSemanticsNode().boundsInRoot
        assertTrue("The bubble should scroll through the button area: $bubble vs $stop",
            bubble.bottom > stop.center.y)
    }

    private fun checkControlTransition(generating: Boolean) {
        val conversation = Conversation(id = "bottom-controls-$generating", assistantId = "assistant", title = "按钮回归")
        val message = mutableStateOf(ChatMessage(
            id = "reply", conversationId = conversation.id, role = MessageRole.ASSISTANT,
            content = "阅读这条消息时，底部控件应自然收起。\n".repeat(80),
            status = if (generating) MessageStatus.STREAMING else MessageStatus.COMPLETE
        ))
        var stops = 0
        lateinit var list: LazyListState
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    list = rememberLazyListState()
                    ChatScreen(
                        conversation, listOf(message.value), emptyList(), generating, true, false,
                        autoFocusInput = false, readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(), startRecording = {},
                        stopAndTranscribe = { "" }, cancelRecording = {}, onSend = { _, _ -> },
                        onStop = { stops++ }, onMessageActions = {},
                        draftStore = DraftStore(compose.activity, Gson()), listState = list
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
        save("$generating-at-bottom.png")
        if (generating) {
            val stop = compose.onNodeWithTag("chat-floating-stop")
            val bounds = stop.assertIsDisplayed().assertIsEnabled().fetchSemanticsNode().boundsInRoot
            assertPillsAbsent()
            repeat(2) {
                val before = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
                compose.runOnIdle { message.value = message.value.copy(content = message.value.content + "新增内容。\n".repeat(8)) }
                compose.waitForIdle()
                assertEquals(before, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
                drag(100f)
                assertEquals(bounds, stop.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
                val jump = compose.onNodeWithTag("chat-jump-to-bottom").assertIsDisplayed()
                assertTrue(!bounds.overlaps(jump.fetchSemanticsNode().boundsInRoot))
                save("true-reading.png")
                jump.performClick()
                compose.waitForIdle()
                assertTrue(!list.canScrollForward)
                assertEquals(bounds, stop.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
            }
            stop.performClick()
            compose.runOnIdle { assertEquals(1, stops) }
            return
        }
        compose.onNodeWithTag("chat-floating-stop").assertDoesNotExist()
        assertPillsAboveLatest(message.value)
        drag(25f)
        compose.runOnIdle { assertTrue(list.canScrollForward) }
        assertPillsVisible()
        compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
        save("false-partial-scroll.png")
        compose.mainClock.autoAdvance = false
        try {
            drag(110f)
            repeat(40) {
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
                assertPillsAndJumpDoNotCoexist()
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertPillsAbsent()
        compose.onNodeWithTag("chat-jump-to-bottom").assertIsDisplayed()
        save("${generating}-jump-visible.png")
        val index = list.firstVisibleItemIndex
        val offset = list.firstVisibleItemScrollOffset
        compose.runOnIdle { message.value = message.value.copy(content = message.value.content + "新增内容。\n".repeat(8)) }
        compose.waitForIdle()
        assertEquals("New tokens must preserve the reading item", index, list.firstVisibleItemIndex)
        assertEquals("New tokens must preserve the reading offset", offset, list.firstVisibleItemScrollOffset)
        compose.onNodeWithTag("chat-jump-to-bottom").assertIsDisplayed()

        compose.onNodeWithTag("chat-jump-to-bottom").performClick()
        compose.waitForIdle()
        assertPillsAboveLatest(message.value)
        compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
        compose.runOnIdle { assertTrue("Jump must reach the latest content", !list.canScrollForward) }

        // Repeat in reverse: returning controls must remove the old jump hit area.
        drag(110f)
        compose.onNodeWithTag("chat-jump-to-bottom").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        try {
            drag(-100f)
            // Inspect before the 140ms fade-out can finish. The old jump hit area
            // must disappear as soon as the edge control starts coming back.
            compose.mainClock.advanceTimeBy(32)
            compose.waitForIdle()
            compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
            compose.onNodeWithTag("chat-bottom-control-row").assertExists()
            assertPillsAndJumpDoNotCoexist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private fun drag(distance: Float, atEdge: Boolean = false) {
        compose.onNodeWithTag("chat-list").performTouchInput {
            val start = Offset(if (atEdge) 20f else center.x, if (distance >= 0) height * 0.25f else height * 0.8f)
            down(start)
            moveTo(start + Offset(0f, distance), delayMillis = 64)
            advanceEventTime(250)
            up()
        }
        compose.waitForIdle()
    }

    private fun assertPillsVisible() {
        val density = compose.activity.resources.displayMetrics.density
        listOf("chat-reasoning-toggle", "chat-input-action").forEach { tag ->
            val pill = compose.onNodeWithTag(tag).assertIsDisplayed().assertIsEnabled()
                .fetchSemanticsNode().boundsInRoot
            assertEquals("Actual pills must retain their 48dp touch height", 48f * density, pill.height, 1f)
        }
    }

    private fun assertPillsAbsent() {
        listOf("chat-bottom-control-row", "chat-reasoning-toggle", "chat-input-action").forEach { tag ->
            compose.onNodeWithTag(tag).assertDoesNotExist()
        }
    }

    private fun assertPillsAndJumpDoNotCoexist() {
        if (compose.onAllNodes(androidx.compose.ui.test.hasTestTag("chat-bottom-control-row"))
                .fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
        } else if (compose.onAllNodes(androidx.compose.ui.test.hasTestTag("chat-jump-to-bottom"))
                .fetchSemanticsNodes().isNotEmpty()) {
            assertPillsAbsent()
        }
    }

    private fun assertPillsAboveLatest(message: ChatMessage) {
        assertPillsVisible()
        val row = compose.onNodeWithTag("chat-bottom-control-row").fetchSemanticsNode().boundsInRoot
        val footer = compose.onNodeWithTag("chat-bottom").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val lastItem = chatMessageItems(listOf(message), markdownEnabled = false).last()
        val body = compose.onNodeWithTag("message-${lastItem.key}").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val density = compose.activity.resources.displayMetrics.density
        assertTrue("The latest body must end before the footer", body.bottom <= footer.top + 1f)
        assertTrue("The body and footer must clear the overlay by at least 4dp", footer.bottom <= row.top - 4f * density + 1f)
    }

    private fun save(filename: String) {
        compose.runOnIdle {
            val root = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            val output = File("build/reports/chat-controls").apply { mkdirs() }
            File(output, filename).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
