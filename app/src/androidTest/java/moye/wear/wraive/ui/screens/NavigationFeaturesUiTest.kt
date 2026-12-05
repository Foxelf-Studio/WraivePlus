package moye.wear.wraive.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.wear.compose.material3.AppScaffold
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class NavigationFeaturesUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun menuExposesCategoriesAndQuickAsk() {
        var quickAsk = false
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    MainMenuScreen(
                        onNewConversation = {},
                        onQuickAsk = { quickAsk = true },
                        newConversationHint = null,
                        onOpenArchive = {},
                        onOpenAssistants = {},
                        onOpenSettings = {},
                        onOpenGlobalSearch = {},
                        onOpenTranslate = {}
                    )
                }
            }
        }
        compose.onNodeWithText("快速问答模式").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("快速问答模式").performScrollTo().performClick()
        assertTrue(quickAsk)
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
