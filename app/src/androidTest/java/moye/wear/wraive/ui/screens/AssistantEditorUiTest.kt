package moye.wear.wraive.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.wear.compose.material3.AppScaffold
import com.google.gson.Gson
import moye.wear.wraive.model.AssistantProfile
import moye.wear.wraive.model.ModelConfig
import moye.wear.wraive.model.ModelRef
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.model.ProviderProtocol
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AssistantEditorUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun saveKeepsEditorAliveLongEnoughForTheExitAnimation() {
        val provider = ProviderConfig(
            name = "测试供应商",
            protocol = ProviderProtocol.OPENAI_CHAT,
            baseUrl = "https://example.invalid/v1"
        )
        val model = ModelConfig(
            id = "test-model",
            providerId = provider.id,
            displayName = "测试模型"
        )
        val assistant = AssistantProfile(
            name = "动画测试助手",
            model = ModelRef(provider.id, model.id)
        )
        var saved = false
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    AssistantsScreen(
                        assistants = listOf(assistant),
                        providers = listOf(provider),
                        models = listOf(model),
                        searchProviders = emptyList(),
                        mcpServers = emptyList(),
                        worldBookEntries = emptyList(),
                        gson = Gson(),
                        onSave = { saved = true },
                        onDelete = {},
                        onOpenProviders = {},
                        autoOpenSetup = false,
                        onAutoOpenSetupHandled = {}
                    )
                }
            }
        }
        compose.onNodeWithText(assistant.name).performClick()
        compose.onNodeWithText("保存").assertExists()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("保存").performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(50)
        // Removing the dialog from composition on the click frame skips the exit animation.
        compose.onNodeWithText("保存").assertExists()
        compose.mainClock.advanceTimeBy(1_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText("保存").assertDoesNotExist()
        assertTrue(saved)
    }
}
