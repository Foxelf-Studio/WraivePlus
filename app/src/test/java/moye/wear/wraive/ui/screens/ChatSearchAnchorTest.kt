package moye.wear.wraive.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.wear.compose.material3.AppScaffold
import com.google.gson.Gson
import moye.wear.wraive.data.DraftStore
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.MessageStatus
import moye.wear.wraive.model.TranscriptionConfig
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h240dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatSearchAnchorTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun searchTargetScrollsToStableMessageIdAndDoesNotFollowNewest() {
        val conversation = Conversation(id = "search-anchor", assistantId = "assistant", title = "搜索定位")
        val messages = mutableStateOf((0 until 90).map { index ->
            ChatMessage(
                id = "message-$index", conversationId = conversation.id,
                role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
                content = "消息编号 $index " + "内容。\n".repeat(2)
            )
        })
        val targetId = "message-11"
        val handled = mutableStateOf<List<String>>(emptyList())
        lateinit var list: LazyListState
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    list = rememberLazyListState()
                    ChatScreen(
                        conversation = conversation, messages = messages.value, quickPhrases = emptyList(),
                        generating = false, showReasoning = true, markdownEnabled = false,
                        autoFocusInput = false, readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(), startRecording = {},
                        stopAndTranscribe = { "" }, cancelRecording = {}, onSend = { _, _ -> },
                        onStop = {}, onMessageActions = {},
                        draftStore = DraftStore(compose.activity, Gson()),
                        hasOlderMessages = false, listState = list,
                        searchTargetMessageId = targetId, searchTargetReady = true,
                        onSearchTargetHandled = { handled.value = handled.value + it }
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(listOf(targetId), handled.value)
            val targetIndex = list.layoutInfo.visibleItemsInfo.single { it.key == targetId }.index
            assertEquals("Search must scroll to the exact stable row key", targetIndex, list.firstVisibleItemIndex)
            assertTrue("Must stop near requested chronological row rather than newest", list.firstVisibleItemIndex < 25)
        }
        // Incoming streaming updates must not steal the explicit search reading position.
        compose.runOnIdle {
            messages.value = messages.value + ChatMessage(
                id = "new-streaming", conversationId = conversation.id,
                role = MessageRole.ASSISTANT, content = "后续内容。".repeat(120)
            )
        }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(list.firstVisibleItemIndex < 25) }
    }

    @Test
    fun olderHistoryPagesCanBeRequestedUntilStableTargetIsPresent() {
        val conversation = Conversation(id = "search-paging", assistantId = "assistant")
        val all = (0 until 90).map { index ->
            ChatMessage(
                id = "page-$index", conversationId = conversation.id,
                role = MessageRole.USER, content = "历史消息 $index"
            )
        }
        val messages = mutableStateOf(all.takeLast(15))
        var pageLimit = 15
        var handled by mutableStateOf(false)
        lateinit var list: LazyListState
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    list = rememberLazyListState()
                    ChatScreen(
                        conversation = conversation, messages = messages.value, quickPhrases = emptyList(),
                        generating = false, showReasoning = true, markdownEnabled = false,
                        autoFocusInput = false, readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(), startRecording = {},
                        stopAndTranscribe = { "" }, cancelRecording = {}, onSend = { _, _ -> },
                        onStop = {}, onMessageActions = {},
                        draftStore = DraftStore(compose.activity, Gson()),
                        hasOlderMessages = pageLimit < all.size,
                        onLoadOlderMessages = {
                            pageLimit += 40
                            messages.value = all.takeLast(pageLimit)
                        },
                        listState = list,
                        searchTargetMessageId = "page-7", searchTargetReady = true,
                        onSearchTargetHandled = { handled = true }
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue("More than one older page must load for this target", pageLimit >= 95)
            assertTrue(handled)
            assertTrue("Target should be near beginning, not latest page", list.firstVisibleItemIndex < 15)
        }
    }

    @Test
    fun stalePriorPageDoesNotHandleTargetUntilPageIsReady() {
        val conversation = Conversation(id = "search-page-ready", assistantId = "assistant", title = "页面就绪")
        val priorPage = (0 until 12).map { index ->
            ChatMessage(
                id = "old-$index", conversationId = conversation.id,
                role = MessageRole.USER, content = "旧页消息 $index"
            )
        }
        val target = ChatMessage(
            id = "requested-target", conversationId = conversation.id,
            role = MessageRole.ASSISTANT, content = "定位到此处。".repeat(40)
        )
        val staleTarget = ChatMessage(
            id = target.id, conversationId = conversation.id,
            role = MessageRole.ASSISTANT, content = "旧页面的过期结果。"
        )
        val stalePage = priorPage.take(8) + staleTarget + priorPage.drop(8)
        val messages = mutableStateOf(stalePage)
        var ready by mutableStateOf(false)
        var loadRequests = 0
        val handled = mutableStateOf<List<String>>(emptyList())
        lateinit var list: LazyListState
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    list = rememberLazyListState(initialFirstVisibleItemIndex = 15)
                    ChatScreen(
                        conversation = conversation, messages = messages.value, quickPhrases = emptyList(),
                        generating = false, showReasoning = true, markdownEnabled = false,
                        autoFocusInput = false, readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(), startRecording = {},
                        stopAndTranscribe = { "" }, cancelRecording = {}, onSend = { _, _ -> },
                        onStop = {}, onMessageActions = {},
                        draftStore = DraftStore(compose.activity, Gson()),
                        hasOlderMessages = true, onLoadOlderMessages = { loadRequests++ }, listState = list,
                        searchTargetMessageId = target.id, searchTargetReady = ready,
                        onSearchTargetHandled = { handled.value = handled.value + it }
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue("A stale prior page must not consume a pending search target", handled.value.isEmpty())
            assertEquals("Do not request another page until this result page is ready", 0, loadRequests)
            assertTrue("The stale page contains the requested id", messages.value.any { it.id == target.id })
        }

        compose.runOnIdle {
            messages.value = priorPage + target
            ready = true
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(listOf(target.id), handled.value)
            val targetIndex = list.layoutInfo.visibleItemsInfo.single { it.key == target.id }.index
            assertEquals("Ready search must land on the requested row key", targetIndex, list.firstVisibleItemIndex)
        }
    }

    @Test
    fun emptyReadyPageWithMissingTargetHandlesRequestOnce() {
        val conversation = Conversation(id = "search-empty-ready", assistantId = "assistant")
        var handled by mutableStateOf<List<String>>(emptyList())
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    ChatScreen(
                        conversation = conversation, messages = emptyList(), quickPhrases = emptyList(),
                        generating = false, showReasoning = true, markdownEnabled = false,
                        autoFocusInput = false, readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(), startRecording = {},
                        stopAndTranscribe = { "" }, cancelRecording = {}, onSend = { _, _ -> },
                        onStop = {}, onMessageActions = {},
                        draftStore = DraftStore(compose.activity, Gson()),
                        hasOlderMessages = false, searchTargetMessageId = "deleted-result",
                        searchTargetReady = true,
                        onSearchTargetHandled = { handled = handled + it }
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(listOf("deleted-result"), handled) }
    }

    @Test
    fun consumedSearchTargetDoesNotRestoreAnObsoleteReadingAnchor() {
        val conversation = Conversation(id = "obsolete-anchor", assistantId = "assistant")
        val messages = (0 until 60).map { index ->
            ChatMessage(
                id = "anchor-$index", conversationId = conversation.id,
                role = MessageRole.USER, content = "Message $index " + "text ".repeat(15)
            )
        }
        var target by mutableStateOf<String?>("anchor-4")
        var anchor by mutableStateOf<Pair<Int, Int>?>(40 to 0)
        var anchorConsumed = 0
        lateinit var list: LazyListState
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    list = rememberLazyListState()
                    ChatScreen(
                        conversation = conversation, messages = messages, quickPhrases = emptyList(),
                        generating = false, showReasoning = true, markdownEnabled = false,
                        autoFocusInput = false, readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(), startRecording = {},
                        stopAndTranscribe = { "" }, cancelRecording = {}, onSend = { _, _ -> },
                        onStop = {}, onMessageActions = {}, draftStore = DraftStore(compose.activity, Gson()),
                        listState = list, scrollAnchor = anchor,
                        onScrollAnchorHandled = { anchorConsumed++; anchor = null },
                        searchTargetMessageId = target, onSearchTargetHandled = { target = null }
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, anchorConsumed)
            assertEquals(null, target)
            assertTrue("Search target must remain visible after its request is consumed",
                list.layoutInfo.visibleItemsInfo.any { it.key == "anchor-4" })
        }
    }

    @Test
    fun handledSearchCanJumpToBottomAndResumeFollowingStreamingGrowth() {
        val conversation = Conversation(id = "search-jump-bottom", assistantId = "assistant", title = "继续跟随")
        val messages = mutableStateOf((0 until 35).map { index ->
            ChatMessage(
                id = "stream-$index", conversationId = conversation.id,
                role = if (index == 34) MessageRole.ASSISTANT else MessageRole.USER,
                content = "消息 $index。\n".repeat(if (index == 34) 100 else 5),
                status = if (index == 34) MessageStatus.STREAMING else MessageStatus.COMPLETE
            )
        })
        val targetId = "stream-3"
        var activeTarget by mutableStateOf<String?>(targetId)
        val handled = mutableStateOf<List<String>>(emptyList())
        lateinit var list: LazyListState
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    list = rememberLazyListState()
                    ChatScreen(
                        conversation = conversation, messages = messages.value, quickPhrases = emptyList(),
                        generating = true, showReasoning = true, markdownEnabled = false,
                        autoFocusInput = false, readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(), startRecording = {},
                        stopAndTranscribe = { "" }, cancelRecording = {}, onSend = { _, _ -> },
                        onStop = {}, onMessageActions = {},
                        draftStore = DraftStore(compose.activity, Gson()), listState = list,
                        searchTargetMessageId = activeTarget, searchTargetReady = true,
                        onSearchTargetHandled = {
                            handled.value = handled.value + it
                            activeTarget = null
                        }
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(listOf(targetId), handled.value)
            assertTrue("Search navigation must leave the list away from bottom", list.canScrollForward)
        }
        val jumpButton = compose.onNodeWithTag("chat-jump-to-bottom")
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        jumpButton.assertIsDisplayed().performTouchInput { click() }
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue("Jump-to-bottom must reach the latest content", !list.canScrollForward)
        }
        compose.runOnIdle {
            val latest = messages.value.last()
            messages.value = messages.value.dropLast(1) + latest.copy(content = latest.content + "\n继续生成。".repeat(80))
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue("After jumping, streaming growth must keep following the bottom", !list.canScrollForward)
        }
    }
}
