package moye.wear.wraive.ui.screens

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import com.google.gson.Gson
import moye.wear.wraive.data.DraftStore
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.ReasoningEffort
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h240dp-round-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatBottomActionsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun sameConversationTogglesOnThenOffAndImmediatelySendsTheLocalMode() {
        // Do not publish the persisted conversation copy: sending must read local state.
        val conversation = Conversation(id = "mode-snapshot", assistantId = "assistant", quickAsk = true)
        val persisted = mutableListOf<Boolean>()
        val sent = mutableListOf<Pair<String, Boolean>>()
        var legacySends = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    ChatScreen(
                        conversation, emptyList(), emptyList(), false, true, false,
                        autoFocusInput = false, readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(), startRecording = {},
                        stopAndTranscribe = { "" }, cancelRecording = {},
                        onSend = { _, _ -> legacySends++ }, onStop = {}, onMessageActions = {},
                        draftStore = DraftStore(compose.activity, Gson()), initialReasoningEnabled = true,
                        onReasoningOverrideChange = { persisted += it },
                        onSendWithReasoning = { text, _, mode -> sent += text to mode }
                    )
                }
            }
        }
        compose.onNodeWithTag("chat-reasoning-toggle").assertIsOff().performClick()
        compose.onNodeWithTag("chat-reasoning-toggle").assertIsOn()
        send("开启立即发送")
        compose.onNodeWithTag("chat-reasoning-toggle").performClick().assertIsOff()
        send("关闭立即发送")
        assertEquals(listOf(true, false), persisted)
        assertEquals(listOf("开启立即发送" to true, "关闭立即发送" to false), sent)
        assertEquals("The mode-aware callback must take precedence", 0, legacySends)
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-mdpi")
    fun reasoningPillSupportsLongPressAndEffortBadgeInsideRound192Bounds() {
        var toggled = 0
        var longPressed = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ChatBottomActions(
                        visible = true,
                        reasoningEnabled = true,
                        onReasoningToggle = { toggled++ },
                        onInput = {},
                        modifier = Modifier.align(Alignment.BottomCenter),
                        effortLabel = "MAX",
                        onReasoningLongClick = { longPressed++ }
                    )
                }
            }
        }
        val pill = compose.onNodeWithTag("chat-reasoning-toggle").assertIsOn()
        pill.performClick()
        pill.performTouchInput { longClick() }
        compose.waitForIdle()
        assertEquals(1, toggled)
        assertEquals(1, longPressed)
        val density = compose.activity.resources.displayMetrics.density
        val bounds = pill.fetchSemanticsNode().boundsInRoot
        assertEquals(48f * density, bounds.height, 1f)
    }

    @Test
    fun quickActionsShowLastUserEditAndRegenerateOnlyWhenIdle() {
        val generating = mutableStateOf(false)
        var regenerations = 0
        val userMessage = ChatMessage(
            id = "u1",
            conversationId = "quick-actions",
            role = MessageRole.USER,
            content = "你好"
        )
        val assistantMessage = ChatMessage(
            id = "a1",
            conversationId = "quick-actions",
            role = MessageRole.ASSISTANT,
            content = "你好呀"
        )
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    ChatScreen(
                        Conversation(id = "quick-actions", assistantId = "assistant"),
                        listOf(userMessage, assistantMessage),
                        emptyList(),
                        generating.value,
                        true,
                        false,
                        autoFocusInput = false,
                        readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(),
                        startRecording = {},
                        stopAndTranscribe = { "" },
                        cancelRecording = {},
                        onSend = { _, _ -> },
                        onStop = {},
                        onMessageActions = {},
                        draftStore = DraftStore(compose.activity, Gson()),
                        initialReasoningEffort = ReasoningEffort.HIGH,
                        onReasoningEffortChange = {},
                        onEditLastUserMessage = { _, _ -> },
                        onRegenerateLast = { regenerations++ }
                    )
                }
            }
        }
        compose.onNodeWithTag("chat-edit-last-user").assertIsDisplayed()
        compose.onNodeWithTag("chat-regenerate-last").assertIsDisplayed().performClick()
        assertEquals(1, regenerations)
        compose.runOnIdle { generating.value = true }
        compose.onNodeWithTag("chat-quick-actions").assertDoesNotExist()
    }

    @Test
    fun untouchedModeKeepsTheLegacySendPathWhenBothCallbacksAreProvided() {
        val sent = mutableListOf<String>()
        var modeAwareSends = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    ChatScreen(
                        Conversation(id = "untouched-mode", assistantId = "assistant"),
                        emptyList(), emptyList(), false, true, false,
                        autoFocusInput = false, readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(), startRecording = {},
                        stopAndTranscribe = { "" }, cancelRecording = {},
                        onSend = { text, _ -> sent += text }, onStop = {}, onMessageActions = {},
                        draftStore = DraftStore(compose.activity, Gson()), initialReasoningEnabled = true,
                        onSendWithReasoning = { _, _, _ -> modeAwareSends++ }
                    )
                }
            }
        }
        compose.onNodeWithTag("chat-reasoning-toggle").assertIsOn()
        send("继承助手配置")
        assertEquals(listOf("继承助手配置"), sent)
        assertEquals("An untouched mode must retain the nullable override/inheritance path", 0, modeAwareSends)
    }

    @Test
    fun legacyTwoArgumentSendStillWorksAndGeneratingStopRemainsClickable() {
        val generating = mutableStateOf(false)
        var sent = ""
        var stops = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    ChatScreen(
                        Conversation(id = "legacy-send", assistantId = "assistant"), emptyList(), emptyList(),
                        generating.value, true, false, autoFocusInput = false,
                        readAttachment = { emptyList() }, transcriptionConfig = TranscriptionConfig(),
                        startRecording = {}, stopAndTranscribe = { "" }, cancelRecording = {},
                        onSend = { text, _ -> sent = text }, onStop = { stops++ }, onMessageActions = {},
                        draftStore = DraftStore(compose.activity, Gson())
                    )
                }
            }
        }
        send("旧回调")
        assertEquals("旧回调", sent)
        compose.runOnIdle { generating.value = true }
        compose.onNodeWithContentDescription("停止").assertIsDisplayed().performClick()
        assertEquals(1, stops)
        compose.onNodeWithTag("chat-reasoning-toggle").assertDoesNotExist()
    }

    @Test
    fun switchingLegacyQuickAskOffAgainKeepsItsOldReasoningVisible() {
        val conversation = Conversation(id = "legacy-history", assistantId = "assistant", quickAsk = true)
        val message = ChatMessage(id = "old-reply", conversationId = conversation.id,
            role = MessageRole.ASSISTANT, content = "保留正文", reasoning = "保留之前的推理")
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    ChatScreen(conversation, listOf(message), emptyList(), false, true, false,
                        autoFocusInput = false, readAttachment = { emptyList() },
                        transcriptionConfig = TranscriptionConfig(), startRecording = {},
                        stopAndTranscribe = { "" }, cancelRecording = {}, onSend = { _, _ -> },
                        onStop = {}, onMessageActions = {}, draftStore = DraftStore(compose.activity, Gson()))
                }
            }
        }
        compose.onNodeWithTag("reasoning-header-old-reply").assertDoesNotExist()
        compose.onNodeWithTag("chat-reasoning-toggle").performClick()
        compose.onNodeWithTag("reasoning-header-old-reply").assertExists()
        compose.onNodeWithTag("chat-reasoning-toggle").performClick().assertIsOff()
        compose.onNodeWithTag("reasoning-header-old-reply").assertExists()
        val footer = compose.onNodeWithTag("chat-bottom").fetchSemanticsNode().boundsInRoot
        val row = compose.onNodeWithTag("chat-bottom-control-row").fetchSemanticsNode().boundsInRoot
        val density = compose.activity.resources.displayMetrics.density
        assertTrue("Footer and last message must remain above the pills", footer.bottom <= row.top - 4f * density + 1f)
        save("legacy-history-off-with-reserve.png")
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-mdpi")
    fun round192DarkPillsHaveSafeBoundsAndSeparate48DpTargets() = checkLayout(192, "dark")

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-mdpi")
    fun round192LightPillsHaveSafeBoundsAndSeparate48DpTargets() = checkLayout(192, "light")

    @Test
    fun round240DarkPillsHaveSafeBoundsAndSeparate48DpTargets() = checkLayout(240, "dark")

    @Test
    fun round240LightPillsHaveSafeBoundsAndSeparate48DpTargets() = checkLayout(240, "light")

    private fun checkLayout(size: Int, theme: String) {
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = theme) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ChatBottomActions(true, false, {}, {}, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
        val density = compose.activity.resources.displayMetrics.density
        val row = compose.onNodeWithTag("chat-bottom-control-row").fetchSemanticsNode().boundsInRoot
        assertEquals(size * density * 0.7f, row.width, 1f)
        assertEquals(22f * density, size * density - row.bottom, 1f)
        val left = compose.onNodeWithTag("chat-reasoning-toggle").fetchSemanticsNode().boundsInRoot
        val right = compose.onNodeWithTag("chat-input-action").fetchSemanticsNode().boundsInRoot
        assertEquals(48f * density, left.height, 1f)
        assertEquals(48f * density, right.height, 1f)
        assertTrue("Both touch targets must be at least 48dp wide", minOf(left.width, right.width) >= 48f * density)
        assertEquals(8f * density, right.left - left.right, 1f)
        val center = Offset(size * density / 2f, size * density / 2f)
        val radius = size * density / 2f
        listOf(left, right).forEach { bounds ->
            // Pills clip their rectangular corners; test the visible silhouette's extrema.
            listOf(Offset(bounds.left, bounds.center.y), Offset(bounds.right, bounds.center.y),
                Offset(bounds.center.x, bounds.top), Offset(bounds.center.x, bounds.bottom)).forEach {
                assertTrue("Pill must fit inside the round screen: $bounds", (it - center).getDistance() <= radius)
            }
        }
        save("round-$size-$theme.png")
    }

    @Test
    fun returningActionsSpringUpOvershootThenSettleAndExitWithEase() {
        val visible = mutableStateOf(false)
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                CompositionLocalProvider(LocalReduceMotion provides false) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        ChatBottomActions(visible.value, true, {}, {}, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { visible.value = true }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(32)
            compose.waitForIdle()
            val tops = mutableListOf<Float>()
            repeat(28) {
                compose.waitForIdle()
                tops += compose.onNodeWithTag("chat-bottom-control-row").fetchSemanticsNode().boundsInRoot.top
                compose.mainClock.advanceTimeBy(16)
            }
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
            val settled = compose.onNodeWithTag("chat-bottom-control-row").fetchSemanticsNode().boundsInRoot.top
            assertTrue("Entry must start below its final location", tops.first() > settled)
            assertTrue("Spring must briefly pass the final position", tops.min() < settled - 0.5f)
            save("spring-settled.png")
            compose.runOnIdle { visible.value = false }
            compose.mainClock.advanceTimeBy(80)
            compose.waitForIdle()
            save("ease-exit.png")
            compose.mainClock.advanceTimeBy(300)
            compose.waitForIdle()
            compose.onNodeWithTag("chat-bottom-control-row").assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun reduceMotionShowsFinalPositionImmediatelyAndRemovesWithoutAnExitDelay() {
        val visible = mutableStateOf(false)
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                CompositionLocalProvider(LocalReduceMotion provides true) {
                    Box(Modifier.fillMaxSize()) {
                        ChatBottomActions(visible.value, false, {}, {}, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { visible.value = true }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(32)
            compose.waitForIdle()
            val row = compose.onNodeWithTag("chat-bottom-control-row").fetchSemanticsNode().boundsInRoot
            val density = compose.activity.resources.displayMetrics.density
            assertEquals((240f - 22f - 48f) * density, row.top, 1f)
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(32)
            compose.waitForIdle()
            compose.onNodeWithTag("chat-bottom-control-row").assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private fun send(text: String) {
        compose.onNodeWithTag("chat-input-action").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString(text))
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("发送").assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun save(name: String) {
        compose.runOnIdle {
            val root = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            try {
                root.draw(Canvas(bitmap))
                val directory = File("build/reports/chat-bottom-actions").apply { mkdirs() }
                File(directory, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
