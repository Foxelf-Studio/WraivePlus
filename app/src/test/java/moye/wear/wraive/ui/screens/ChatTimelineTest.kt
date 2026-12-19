package moye.wear.wraive.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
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
    fun timelineIncludesOnlyPromptsInChronologicalOrder() {
        assertEquals(listOf(firstPrompt, secondPrompt), chatTimelineRounds(listOf(secondPrompt, stream, firstPrompt)))
        assertTrue(chatTimelineRounds(listOf(stream)).isEmpty())
    }

    @Test
    @Config(qualifiers = "w240dp-h240dp-round-mdpi")
    fun timelineUsesFullRoundScreenWithCompactRows() {
        val prompts = List(20) { prompt("round-$it", firstPrompt.createdAt + 60_000 * it) }
        compose.setContent { TimelineFixture(load = { prompts }) }
        val panel = compose.onNodeWithTag("chat-timeline").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(compose.onRoot().fetchSemanticsNode().boundsInRoot, panel)
        val newest = compose.onNodeWithTag("chat-timeline-round-round-19").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue("The compact row must be shorter than the former 48dp card", newest.height < 40f)
        compose.onNodeWithTag("chat-timeline-scrim").assertDoesNotExist()
    }

    @Test
    fun aFailedTimelineLoadCanBeRetried() {
        var attempts = 0
        compose.setContent {
            TimelineFixture(load = {
                if (++attempts == 1) error("Fixture")
                listOf(firstPrompt)
            })
        }
        compose.onNodeWithTag("chat-timeline-retry").performClick()
        compose.onNodeWithTag("chat-timeline-round-first").assertIsDisplayed()
        assertEquals(2, attempts)
    }

    @Test
    fun actualIndicatorOpensOnHoldButNotTapOrDrag() {
        lateinit var list: LazyListState
        var opens = 0
        compose.setContent { ChatFixture(listOf(firstPrompt, stream), { opens++ }) { list = it } }
        val indicator = compose.onNodeWithTag("chat-timeline-indicator")
        indicator.assertIsDisplayed()
        indicator.performTouchInput { click() }
        indicator.performTouchInput {
            down(center)
            moveTo(center + Offset(0f, 60f), delayMillis = 64)
            advanceEventTime(700)
            up()
        }
        compose.runOnIdle {
            assertEquals(0, opens)
            assertTrue("A drag beginning on the track still scrolls chat", list.canScrollForward)
        }
        indicator.performTouchInput { longClick() }
        compose.runOnIdle { assertEquals(1, opens) }
    }

    @Test
    fun timelineOpensAtNewestAndSelectsOlderPromptById() {
        val prompts = List(50) { prompt("round-$it", firstPrompt.createdAt + 60_000 * it) }
        var selection: String? = null
        var loads = 0
        compose.setContent {
            TimelineFixture(load = { loads++; prompts }, onSelect = { selection = it })
        }
        compose.onNodeWithTag("chat-timeline-round-round-49").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasTestTag("chat-timeline-round-round-0"))
        compose.onNodeWithTag("chat-timeline-round-round-0").performClick()
        compose.runOnIdle {
            assertEquals("round-0", selection)
            assertEquals(1, loads)
        }
    }

    @Composable
    private fun ChatFixture(
        messages: List<ChatMessage>,
        onOpen: () -> Unit,
        listReady: (LazyListState) -> Unit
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
                    draftStore = drafts, listState = list, onOpenTimeline = onOpen
                )
            }
        }
    }

    @Composable
    private fun TimelineFixture(load: suspend () -> List<ChatMessage>, onSelect: (String) -> Unit = {}) {
        WraiveTheme(dynamicColor = false, localeTag = "en", themeMode = "dark") {
            AppScaffold { ChatTimelineScreen(load, onSelect) }
        }
    }

    private fun prompt(id: String, createdAt: Long) = ChatMessage(
        id = id, conversationId = conversation.id, role = MessageRole.USER, content = "Prompt $id", createdAt = createdAt
    )
}
