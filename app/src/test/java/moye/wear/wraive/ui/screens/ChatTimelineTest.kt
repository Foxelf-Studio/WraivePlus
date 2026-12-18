package moye.wear.wraive.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollToNode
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
import org.junit.Assert.assertNull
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
class ChatTimelineTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val conversation = Conversation(id = "timeline-test", assistantId = "assistant", temporary = true)
    private val firstPrompt = prompt("first", 1_765_152_000_000)
    private val secondPrompt = prompt("second", firstPrompt.createdAt + 86_400_000)
    private val stream = secondPrompt.copy(
        id = "stream", role = MessageRole.ASSISTANT, status = MessageStatus.STREAMING,
        content = "A long reply keeping the chat scrollable and the last prompt away from the bottom.\n".repeat(44)
    )

    @Test
    fun indexCountsTitleAndLoaderWithoutExpandingReasoning() {
        val assistant = stream.copy(id = "split", reasoning = "thinking\n".repeat(210))
        val messages = listOf(firstPrompt, assistant, secondPrompt, stream)
        val items = chatMessageItems(messages)
        val renderedIndex = items.indexOfFirst { it.key == secondPrompt.id }
        assertEquals(2, renderedIndex)
        assertEquals(renderedIndex + 2, chatTimelineIndex(items, secondPrompt.id, hasOlder = true))
        assertEquals(renderedIndex + 1, chatTimelineIndex(items, secondPrompt.id, hasOlder = false))
        assertNull(chatTimelineIndex(items, "missing", hasOlder = true))
        assertEquals(listOf(firstPrompt, secondPrompt), chatTimelineRounds(messages.asReversed()))
        assertTrue(chatTimelineRounds(listOf(stream)).isEmpty())
    }

    @Test
    @Config(qualifiers = "w240dp-h240dp-round-mdpi")
    fun overlayUsesCenteredInscribedPanelAndHasNoCloseButton() {
        compose.runOnIdle {
            assertTrue("This regression check must exercise a round display",
                compose.activity.resources.configuration.isScreenRound)
        }
        compose.setContent {
            TimelineFixture(
                messages = listOf(secondPrompt, firstPrompt),
                hasOlderMessages = true
            )
        }
        val panel = compose.onNodeWithTag("chat-timeline")
        panel.assertIsDisplayed()
        compose.onNodeWithTag("chat-timeline-title").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close").assertDoesNotExist()

        val panelBounds = panel.fetchSemanticsNode().boundsInRoot
        val rootBounds = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val center = rootBounds.center
        val panelCornerRadius = listOf(
            panelBounds.topLeft, panelBounds.topRight, panelBounds.bottomLeft, panelBounds.bottomRight
        ).maxOf { (it - center).getDistance() }
        val circularRadius = minOf(rootBounds.width, rootBounds.height) / 2f
        assertTrue("Timeline panel must fit inside the circular display: $panelBounds vs $rootBounds",
            panelCornerRadius <= circularRadius)
        assertTrue("Timeline panel should be centered", (panelBounds.center - center).getDistance() <= 1f)
        val titleBounds = compose.onNodeWithTag("chat-timeline-title").fetchSemanticsNode().boundsInRoot
        assertTrue("Title should be horizontally centered in the panel",
            kotlin.math.abs(titleBounds.center.x - panelBounds.center.x) <= 1f)
    }

    @Test
    fun timelineShowsOldestRoundAtTopAndLoadOlderEntryBeforeIt() {
        compose.setContent {
            TimelineFixture(
                messages = listOf(secondPrompt, firstPrompt),
                hasOlderMessages = true
            )
        }
        val list = compose.onNodeWithTag("chat-timeline-list")
        list.assertIsDisplayed()
        compose.onNodeWithTag("chat-timeline-round-second").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("chat-timeline-load-older"))
        // Use semantics geometry rather than viewport-dependent lazy-list indices.
        val olderBounds = compose.onNodeWithTag("chat-timeline-load-older")
            .fetchSemanticsNode().boundsInRoot
        val firstBounds = compose.onNodeWithTag("chat-timeline-round-first")
            .fetchSemanticsNode().boundsInRoot
        assertTrue("Older-history entry should precede the oldest loaded prompt", olderBounds.top < firstBounds.top)
        assertTrue("Timeline header belongs above its scrolling content", compose.onNodeWithTag("chat-timeline-title")
            .fetchSemanticsNode().boundsInRoot.bottom <= olderBounds.top)
    }

    @Test
    fun actualIndicatorOpensOnHoldButNotTapOrDrag_outsideTapRunsExitAnimation() {
        lateinit var list: LazyListState
        compose.setContent { ChatFixture(listOf(firstPrompt, stream), listReady = { list = it }) }
        val indicator = compose.onNodeWithTag("chat-timeline-indicator")
        indicator.assertIsDisplayed()
        indicator.performTouchInput { click() }
        compose.onNodeWithTag("chat-timeline").assertDoesNotExist()
        indicator.performTouchInput {
            down(center)
            moveTo(center + Offset(0f, 60f), delayMillis = 64)
            advanceEventTime(700)
            up()
        }
        compose.onNodeWithTag("chat-timeline").assertDoesNotExist()
        compose.runOnIdle { assertTrue("A drag beginning on the track still scrolls chat", list.canScrollForward) }
        indicator.performTouchInput { longClick() }
        compose.onNodeWithTag("chat-timeline").assertIsDisplayed()
        compose.onNodeWithTag("chat-timeline-round-first").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithTag("chat-timeline-scrim").performTouchInput {
                click(Offset(center.x, height / 20f))
            }
            compose.mainClock.advanceTimeBy(64)
            compose.onNodeWithTag("chat-timeline").assertIsDisplayed()
            compose.mainClock.advanceTimeBy(350)
            compose.onNodeWithTag("chat-timeline").assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun olderHistoryLoadsOnlyOnRequest_thenSelectUsesLatestIndexAndBackNeverPopsChat() {
        val messages = mutableStateOf(listOf(secondPrompt, stream))
        val hasOlder = mutableStateOf(true)
        var loadCalls = 0
        var routeBackCalls = 0
        lateinit var list: LazyListState
        compose.setContent {
            BackHandler { routeBackCalls++ }
            ChatFixture(
                messages.value,
                hasOlderMessages = hasOlder.value,
                onLoadOlderMessages = {
                    loadCalls++
                    messages.value = listOf(firstPrompt) + messages.value
                    hasOlder.value = false
                },
                listReady = { list = it }
            )
        }
        compose.onNodeWithTag("chat-timeline-indicator").performTouchInput { longClick() }
        compose.runOnIdle { assertEquals(0, loadCalls) }
        compose.onNodeWithTag("chat-timeline-list")
            .performScrollToNode(hasTestTag("chat-timeline-load-older"))
        compose.onNodeWithTag("chat-timeline-load-older").performClick()
        compose.runOnIdle { assertEquals(1, loadCalls) }
        compose.onNodeWithTag("chat-timeline-round-first").performClick()
        compose.onNodeWithTag("chat-timeline").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, list.firstVisibleItemIndex)
            assertEquals("first", list.layoutInfo.visibleItemsInfo.first { it.index == 1 }.key)
        }
        compose.onNodeWithTag("chat-timeline-indicator").performTouchInput { longClick() }
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("chat-timeline").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, routeBackCalls) }
        compose.onNodeWithTag("chat-list").assertIsDisplayed()
    }

    @Test
    fun completeTimelineListsOldestRoundWithoutLoadingEveryBubbleUntilSelection() {
        val all = (0 until 50).flatMap { index ->
            val question = prompt("round-$index", firstPrompt.createdAt + index * 60_000L)
            listOf(question, question.copy(id = "answer-$index", role = MessageRole.ASSISTANT,
                content = "Reply $index " + "A full answer. ".repeat(15)))
        }
        var messages by mutableStateOf(all.takeLast(15))
        var limit by mutableStateOf(15)
        var target by mutableStateOf<String?>(null)
        var timelineLoads = 0
        val handled = mutableListOf<String>()
        lateinit var list: LazyListState
        compose.setContent {
            val drafts = remember { DraftStore(compose.activity, Gson()) }
            WraiveTheme(dynamicColor = false, localeTag = "en", themeMode = "dark") {
                AppScaffold {
                    list = rememberLazyListState()
                    ChatScreen(
                        conversation = conversation, messages = messages, quickPhrases = emptyList(),
                        generating = false, showReasoning = true, markdownEnabled = false,
                        autoFocusInput = false, readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(), startRecording = {},
                        stopAndTranscribe = { "" }, cancelRecording = {}, onSend = { _, _ -> },
                        onStop = {}, onMessageActions = {}, draftStore = drafts, listState = list,
                        hasOlderMessages = limit < all.size,
                        onLoadOlderMessages = { limit += 40; messages = all.takeLast(limit) },
                        searchTargetMessageId = target,
                        onSearchTargetHandled = { handled += it; target = null },
                        loadTimelineMessages = { timelineLoads++; all },
                        onNavigateToTimelineMessage = { target = it }
                    )
                }
            }
        }
        compose.runOnIdle { assertEquals(0, timelineLoads); assertEquals(15, messages.size) }
        compose.onNodeWithTag("chat-timeline-indicator").performTouchInput { longClick() }
        compose.onNodeWithTag("chat-timeline-round-round-49").assertIsDisplayed()
        compose.onNodeWithTag("chat-timeline-list")
            .performScrollToNode(hasTestTag("chat-timeline-round-round-0"))
        compose.runOnIdle {
            assertEquals(1, timelineLoads)
            assertEquals("Opening the navigator does not expand the rendered chat page", 15, messages.size)
        }
        compose.onNodeWithTag("chat-timeline-round-round-0").performClick()
        compose.onNodeWithTag("chat-timeline").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf("round-0"), handled)
            assertEquals("round-0", list.layoutInfo.visibleItemsInfo.first { it.index == 1 }.key)
        }
    }

    @Composable
    private fun ChatFixture(
        messages: List<ChatMessage>,
        hasOlderMessages: Boolean = false,
        onLoadOlderMessages: () -> Unit = {},
        listReady: (LazyListState) -> Unit = {}
    ) {
        val drafts = remember { DraftStore(compose.activity, Gson()) }
        WraiveTheme(dynamicColor = false, localeTag = "en", themeMode = "dark") {
            AppScaffold {
                val list = rememberLazyListState()
                listReady(list)
                ChatScreen(
                    conversation = conversation, messages = messages, quickPhrases = emptyList(),
                    generating = true, showReasoning = true, markdownEnabled = false,
                    autoFocusInput = false, readAttachment = { emptyList() },
                    transcriptionConfig = TranscriptionConfig(), startRecording = {},
                    stopAndTranscribe = { "" }, cancelRecording = {}, onSend = { _, _ -> },
                    onStop = {}, onMessageActions = { error("Indicator presses must not open message actions") },
                    draftStore = drafts, listState = list, hasOlderMessages = hasOlderMessages,
                    onLoadOlderMessages = onLoadOlderMessages
                )
            }
        }
    }

    @Composable
    private fun TimelineFixture(
        messages: List<ChatMessage>,
        hasOlderMessages: Boolean
    ) {
        WraiveTheme(dynamicColor = false, localeTag = "en", themeMode = "dark") {
            ChatTimelineOverlay(
                visibility = remember { MutableTransitionState(true) },
                messages = messages,
                hasOlderMessages = hasOlderMessages,
                onLoadOlderMessages = {},
                onSelect = {},
                onDismiss = {}
            )
        }
    }

    private fun prompt(id: String, createdAt: Long) = ChatMessage(
        id = id, conversationId = conversation.id, role = MessageRole.USER, content = "Prompt $id", createdAt = createdAt
    )
}
