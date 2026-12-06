package moye.wear.wraive.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.wear.compose.material3.AppScaffold
import com.google.gson.Gson
import moye.wear.wraive.data.DraftStore
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.TranscriptionConfig
import moye.wear.wraive.ui.navigation.SwipeBackGuard
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h480dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatInputExitTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test(timeout = 60_000)
    fun sendingRetainsTextAndSwipeGuardUntilTheInputExitCompletes() {
        val conversation = Conversation(id = "composer-exit", assistantId = "assistant")
        val store = DraftStore(compose.activity, Gson())
        var sends = 0
        var sent = ""
        val initialLocks = SwipeBackGuard.locks
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    ChatScreen(
                        conversation, emptyList(), emptyList(), false, true, false,
                        autoFocusInput = false,
                        readAttachment = { emptyList() }, transcriptionConfig = TranscriptionConfig(),
                        startRecording = {}, stopAndTranscribe = { "" }, cancelRecording = {},
                        onSend = { text, _ -> sends++; sent = text }, onStop = {}, onMessageActions = {},
                        draftStore = store
                    )
                }
            }
        }
        compose.runOnIdle { assertEquals("A hidden composer must not lock navigation", initialLocks, SwipeBackGuard.locks) }
        compose.onNodeWithContentDescription("输入").performClick()
        compose.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("保留到动画结束")) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertTrue(SwipeBackGuard.isBlocked)
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithContentDescription("发送").performSemanticsAction(SemanticsActions.OnClick) { click ->
                click()
                click()
            }
            compose.mainClock.advanceTimeBy(50)
            compose.onNode(hasSetTextAction() and hasText("保留到动画结束")).assertExists()
            assertEquals(1, sends)
            assertEquals("保留到动画结束", sent)
            assertEquals("Sent text must not be persisted as a draft during exit", "", store.load(conversation.id).text)
            assertTrue("The outgoing input still owns its gesture guard", SwipeBackGuard.isBlocked)
            compose.mainClock.advanceTimeBy(1_000)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        compose.onNodeWithText("输入消息").assertDoesNotExist()
        assertEquals("The gesture guard must be released after exit", initialLocks, SwipeBackGuard.locks)
        compose.onNodeWithContentDescription("输入").performClick()
        compose.onNode(hasSetTextAction() and hasText("保留到动画结束")).assertDoesNotExist()
        assertEquals("Reopening must not send the old draft twice", 1, sends)
    }
}
