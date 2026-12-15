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
    fun streamingStopCollapsesNaturallyAndNewTokensDoNotInterruptReading() {
        checkControlTransition(generating = true)
    }

    private fun checkControlTransition(generating: Boolean) {
        val conversation = Conversation(id = "bottom-controls-$generating", assistantId = "assistant", title = "按钮回归")
        val message = mutableStateOf(ChatMessage(
            id = "reply", conversationId = conversation.id, role = MessageRole.ASSISTANT,
            content = "阅读这条消息时，底部控件应自然收起。\n".repeat(80),
            status = if (generating) MessageStatus.STREAMING else MessageStatus.COMPLETE
        ))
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
                        onStop = {}, onMessageActions = {},
                        draftStore = DraftStore(compose.activity, Gson()), listState = list
                    )
                }
            }
        }
        compose.waitForIdle()
        val initialHeight = controlHeight()
        assertTrue("The fixture must begin with a visible bottom control", initialHeight > 20f)
        if (!generating) assertPillsAboveLatest(message.value)
        compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
        save("${generating}-at-bottom.png")
        if (generating) {
            compose.runOnIdle { message.value = message.value.copy(content = message.value.content + "跟随生成。\n".repeat(8)) }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
            save("true-follow-growth.png")
            assertTrue("Following token growth must keep the stop control visible: forward=${list.canScrollForward}, index=${list.firstVisibleItemIndex}, offset=${list.firstVisibleItemScrollOffset}, items=${list.layoutInfo.visibleItemsInfo.map { Triple(it.index, it.offset, it.size) }}, viewport=${list.layoutInfo.viewportEndOffset}", controlHeight() > 0f)
            compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
        }

        // Exceed touch slop while the scaffold's edge slot remains partly open.
        // The stop button shrinks; the overlay pills keep their full touch height.
        drag(25f)
        compose.runOnIdle { assertTrue("The fixture must have actually scrolled away from the precise bottom", list.canScrollForward) }
        val partialHeight = controlHeight()
        assertTrue("Small scroll must leave some bottom control visible: initial=$initialHeight, current=$partialHeight", partialHeight > 0f)
        if (generating) {
            assertTrue("The stop control must shrink naturally with scrolling", partialHeight < initialHeight)
        } else {
            assertPillsVisible()
        }
        compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
        save("${generating}-partial-scroll.png")

        if (generating) {
            drag(110f)
        } else {
            compose.mainClock.autoAdvance = false
            try {
                drag(110f)
                // Sample the real exit and following jump fade frame by frame.
                // Even an outgoing pill must prevent a second visible/hittable control.
                repeat(40) {
                    compose.mainClock.advanceTimeByFrame()
                    compose.waitForIdle()
                    assertPillsAndJumpDoNotCoexist()
                }
            } finally {
                compose.mainClock.autoAdvance = true
            }
            assertPillsAbsent()
        }
        assertEquals("The bottom control must fully collapse", 0f, controlHeight(), 0.1f)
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
        assertTrue("Jump must restore the bottom control", controlHeight() > 0f)
        if (!generating) assertPillsAboveLatest(message.value)
        compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
        compose.runOnIdle { assertTrue("Jump must reach the latest content", !list.canScrollForward) }
        if (generating) {
            compose.runOnIdle { message.value = message.value.copy(content = message.value.content + "恢复跟随。\n".repeat(8)) }
            compose.waitForIdle()
            assertTrue("Jump must restore following new token growth", controlHeight() > 0f)
            compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
            compose.runOnIdle { assertTrue("Following must reach the new bottom", !list.canScrollForward) }
        }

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
            assertTrue("Returning toward the bottom must reveal the edge button", controlHeight() > 0f)
            compose.onNodeWithTag("chat-jump-to-bottom").assertDoesNotExist()
            if (!generating) {
                compose.onNodeWithTag("chat-bottom-control-row").assertExists()
                assertPillsAndJumpDoNotCoexist()
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private fun drag(distance: Float) {
        compose.onNodeWithTag("chat-list").performTouchInput {
            val start = Offset(center.x, if (distance >= 0) height * 0.25f else height * 0.8f)
            down(start)
            moveTo(start + Offset(0f, distance), delayMillis = 64)
            advanceEventTime(250)
            up()
        }
        compose.waitForIdle()
    }

    private fun controlHeight(): Float = compose.onNodeWithTag("chat-bottom-control", useUnmergedTree = true)
        .fetchSemanticsNode().boundsInRoot.height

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
        val lastItem = chatMessageItems(listOf(message), emptyList(), true, markdownEnabled = false).last()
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
