package moye.wear.wraive.ui.screens

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.wear.compose.material3.AppScaffold
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class NavigationFeaturesUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun menuExposesTemporaryConversationManagementAndTools() {
        var temporaryConversation = false
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    MainMenuScreen(
                        onNewTemporaryConversation = { temporaryConversation = true },
                        onOpenArchive = {},
                        onOpenModelsAndAssistants = {},
                        onOpenSettings = {},
                        onOpenGlobalSearch = {},
                        onOpenTranslate = {}
                    )
                }
            }
        }
        assertTrue(compose.onAllNodes(hasText("新对话")).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("临时对话").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(temporaryConversation)
        compose.onNodeWithText("快速问答模式").assertDoesNotExist()
        compose.onNodeWithText("管理助手").assertDoesNotExist()
        listOf("模型与助手", "全局搜索", "翻译工作台", "归档会话", "设置").forEach { label ->
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(label))
            compose.onNodeWithText(label).assertIsDisplayed()
        }
    }

    @Test
    fun homeExposesGlobalSearchNextToNewConversation() {
        var searchOpened = false
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    ConversationsScreen(
                        conversations = emptyList(),
                        generating = emptySet(),
                        onOpen = {},
                        onActions = {},
                        onDelete = {},
                        onNewConversation = {},
                        onSearch = { searchOpened = true }
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("全局搜索").assertIsDisplayed().performClick()
        assertTrue(searchOpened)
    }
}
