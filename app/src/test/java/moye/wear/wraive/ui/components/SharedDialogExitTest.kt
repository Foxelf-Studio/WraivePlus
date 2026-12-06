package moye.wear.wraive.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.wear.compose.material3.AppScaffold
import com.google.gson.Gson
import moye.wear.wraive.model.AssistantProfile
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.ModelConfig
import moye.wear.wraive.model.ModelRef
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.model.ProviderProtocol
import moye.wear.wraive.ui.screens.AssistantsScreen
import moye.wear.wraive.ui.screens.MessageActionsScreen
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

/** Shared dialogs must finish their own exit before actions can remove the host route. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h480dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SharedDialogExitTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test(timeout = 60_000)
    fun confirmationRetainsItsPayloadAndDeliversTheDestructiveActionOnlyAfterExit() {
        val visible = mutableStateOf(true)
        var confirmations = 0
        var dismissals = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    ConfirmActionDialog(
                        visible = visible.value,
                        title = if (visible.value) "删除当前消息？" else "父级已重置标题",
                        message = if (visible.value) "确认后删除原始消息。" else "父级已重置内容。",
                        confirmLabel = "执行删除",
                        onDismiss = { dismissals++; visible.value = false },
                        onConfirm = { confirmations++; visible.value = false }
                    )
                }
            }
        }
        settleOpen()
        scrollToConfirmationActions()
        compose.mainClock.autoAdvance = false
        try {
            // Dispatch the same captured click twice. The outgoing confirmation
            // remains composed, but must still deliver its destructive action once.
            compose.onNodeWithContentDescription("执行删除")
                .performSemanticsAction(SemanticsActions.OnClick) { click ->
                    click()
                    click()
                }
            compose.mainClock.advanceTimeBy(50)
            compose.waitForIdle()
            assertEquals("Confirmation must not remove its host before the exit", 0, confirmations)
            assertEquals(0, dismissals)
            assertTrue("Only the confirmation's own visible state should start its exit", visible.value)
            compose.onNodeWithContentDescription("执行删除").assertExists()
            compose.onNodeWithContentDescription("取消").assertExists()
            // A retained outgoing cancel button must not override a pending
            // destructive confirmation or dismiss its parent while exiting.
            compose.onNodeWithContentDescription("取消")
                .performSemanticsAction(SemanticsActions.OnClick)
            assertEquals("Cancel during a committed confirmation must be ignored", 0, dismissals)
            assertEquals(0, confirmations)
            assertTrue(visible.value)

            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
            assertEquals("The destructive callback must run exactly once after closing", 1, confirmations)
            assertEquals(0, dismissals)
            assertFalse(visible.value)
            compose.onNodeWithContentDescription("执行删除").assertDoesNotExist()
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
            assertEquals(1, confirmations)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test(timeout = 60_000)
    fun cancellingRetainsTheOriginalConfirmationDuringExitAndNeverConfirms() {
        val visible = mutableStateOf(true)
        var confirmations = 0
        var dismissals = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    ConfirmActionDialog(
                        visible = visible.value,
                        title = if (visible.value) "取消删除测试" else "重置标题",
                        message = if (visible.value) "这是关闭时必须保留的原始说明。" else "重置说明。",
                        confirmLabel = if (visible.value) "确认原始删除" else "重置删除",
                        onDismiss = { dismissals++; visible.value = false },
                        onConfirm = { confirmations++; visible.value = false }
                    )
                }
            }
        }
        settleOpen()
        scrollToConfirmationActions("确认原始删除")
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithContentDescription("取消").performClick()
            compose.mainClock.advanceTimeBy(50)
            compose.waitForIdle()
            assertEquals("Cancel immediately informs the parent to close", 1, dismissals)
            assertFalse(visible.value)
            assertEquals(0, confirmations)
            compose.onNodeWithContentDescription("确认原始删除").assertExists()
            compose.onNodeWithContentDescription("重置删除").assertDoesNotExist()
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
            compose.onNodeWithContentDescription("确认原始删除").assertDoesNotExist()
            assertEquals("Cancel must never invoke the destructive callback", 0, confirmations)
            assertEquals(1, dismissals)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test(timeout = 60_000)
    fun deniedImagePickerKeepsThePermissionScreenUntilItsClosingAnimationFinishes() {
        val state = WearImagePickerState().apply { stage = ImagePickerStage.DENIED }
        var selections = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold { WearImagePickerDialog(state) { selections++ } }
            }
        }
        settleOpen()
        compose.onNodeWithText("需要图片访问权限").assertExists()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { state.dismiss() }
            compose.mainClock.advanceTimeBy(50)
            compose.waitForIdle()
            assertFalse(state.isActive)
            compose.onNodeWithText("需要图片访问权限").assertExists()
            compose.onNodeWithText("无法读取相册").assertExists()
            assertEquals(0, selections)
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
            compose.onNodeWithText("需要图片访问权限").assertDoesNotExist()
            compose.onNodeWithText("无法读取相册").assertDoesNotExist()
            assertEquals(0, selections)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test(timeout = 60_000)
    fun messageEditSaveWaitsForExitAndRetainsTheEditedTextInTheOutgoingDialog() {
        val original = ChatMessage(
            id = "message-exit", conversationId = "chat-exit", role = MessageRole.USER,
            content = "原始用户消息"
        )
        var edits = 0
        var edited: String? = null
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    MessageActionsScreen(
                        message = original,
                        showProvider = false,
                        onCopy = {}, onSpeak = {},
                        onEdit = { text -> edits++; edited = text },
                        onBranch = {}, onRegenerate = {}, onShareImages = null, onDelete = {}
                    )
                }
            }
        }
        compose.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText("编辑"))
        compose.onNodeWithText("编辑").performClick()
        settleOpen()
        // SetText semantics edits the real field without requesting focus/IME.
        compose.onNode(hasSetTextAction() and hasText(original.content))
            .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("保留在退出动画中的新消息")) }
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("保存").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(50)
            compose.waitForIdle()
            assertEquals("Message editing may pop the route, so it must wait for exit", 0, edits)
            compose.onNodeWithText("编辑消息").assertExists()
            compose.onNode(hasSetTextAction() and hasText("保留在退出动画中的新消息")).assertExists()
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
            compose.onNodeWithText("编辑消息").assertDoesNotExist()
            compose.onNode(hasSetTextAction() and hasText("保留在退出动画中的新消息")).assertDoesNotExist()
            assertEquals(1, edits)
            assertEquals("保留在退出动画中的新消息", edited)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test(timeout = 60_000)
    fun assistantSaveIsDeferredUntilTheEditorHasActuallyClosed() {
        val provider = ProviderConfig(
            id = "assistant-exit-provider", name = "测试供应商", protocol = ProviderProtocol.OPENAI_CHAT,
            baseUrl = "https://example.invalid/v1"
        )
        val model = ModelConfig(id = "assistant-exit-model", providerId = provider.id)
        val original = AssistantProfile(
            id = "assistant-exit", name = "原始助手名称", model = ModelRef(provider.id, model.id)
        )
        var saves = 0
        var saved: AssistantProfile? = null
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    AssistantsScreen(
                        assistants = listOf(original), providers = listOf(provider), models = listOf(model),
                        searchProviders = emptyList(), mcpServers = emptyList(), worldBookEntries = emptyList(),
                        gson = Gson(), onSave = { saves++; saved = it }, onDelete = {}, onOpenProviders = {},
                        autoOpenSetup = false, onAutoOpenSetupHandled = {}
                    )
                }
            }
        }
        compose.onNodeWithText(original.name).performClick()
        settleOpen()
        compose.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText("个性与高级设置"))
        compose.onNodeWithText("个性与高级设置").performClick()
        compose.onAllNodes(hasScrollAction()).onLast()
            .performScrollToNode(hasSetTextAction() and hasText(original.name))
        compose.onNode(hasSetTextAction() and hasText(original.name))
            .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("退出后才保存的助手")) }
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("保存").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(50)
            compose.waitForIdle()
            assertEquals("Assistant save must not navigate before its editor exits", 0, saves)
            compose.onNode(hasSetTextAction() and hasText("退出后才保存的助手")).assertExists()
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
            compose.onNode(hasSetTextAction() and hasText("退出后才保存的助手")).assertDoesNotExist()
            assertEquals(1, saves)
            assertEquals(original.id, saved?.id)
            assertEquals("退出后才保存的助手", saved?.name)
            assertEquals(original.model, saved?.model)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private fun settleOpen() {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun scrollToConfirmationActions(label: String = "执行删除") {
        // Short alerts use a fixed, non-scroll layout. Longer messages may
        // expose a scroll action, so only scroll when that container exists.
        val scrollContainers = compose.onAllNodes(hasScrollAction())
        if (scrollContainers.fetchSemanticsNodes().isNotEmpty()) {
            scrollContainers.onLast().performScrollToNode(hasContentDescription(label))
            compose.waitForIdle()
        }
        compose.onNodeWithContentDescription(label).assertExists()
    }
}
