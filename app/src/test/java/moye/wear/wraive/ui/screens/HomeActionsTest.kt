package moye.wear.wraive.ui.screens

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.wear.compose.material3.AppScaffold
import java.io.File
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.ui.components.LocalWearBackAction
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
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h240dp-round-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeActionsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun round240HomeKeepsTextAndOrderedCircularActions() {
        assertHomeActionsFitAndKeepTheirCallbacks()
        saveScreenshot("home-actions-round-240.png")
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-mdpi")
    fun round192HomeKeepsTextAndOrderedCircularActions() {
        assertHomeActionsFitAndKeepTheirCallbacks()
        saveScreenshot("home-actions-round-192.png")
    }

    @Test
    fun plusAndNewConversationLabelAreCenteredWithoutAnAssistantHint() {
        showHome(hint = null)
        val button = compose.onNodeWithText("新对话").fetchSemanticsNode().boundsInRoot
        val group = compose.onNodeWithTag("home-new-conversation-label", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val plus = compose.onNodeWithTag("home-new-conversation-add", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val label = compose.onNodeWithText("新对话", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals("The plus and label must be horizontally centered as a group", button.center.x, group.center.x, 1f)
        assertEquals("The plus and label must be vertically centered", button.center.y, group.center.y, 1f)
        assertTrue("The plus must precede the label", plus.right <= label.left)
        assertTextFits("新对话")
        saveScreenshot("home-actions-round-240-no-hint.png")
    }

    @Test
    fun homeEdgeScrollsToTopWithoutOpeningMenuOrPoppingRoute() {
        var menuCalls = 0
        var routeBackCalls = 0
        val conversations = List(16) { index ->
            Conversation(
                id = "home-$index",
                assistantId = "assistant",
                title = "今日会话 $index",
                updatedAt = System.currentTimeMillis() - index * 1_000L
            )
        }
        showHome(
            conversations = conversations,
            onMenu = { menuCalls++ },
            onBack = { routeBackCalls++ }
        )
        scrollBy(10_000f)
        compose.onNodeWithText("今日会话 15").assertIsDisplayed()
        compose.onNodeWithText("新对话").assertDoesNotExist()
        compose.onNodeWithContentDescription("返回").assertDoesNotExist()

        compose.onNodeWithContentDescription("回到顶部").assertIsDisplayed().performClick()
        compose.waitForIdle()

        compose.onNodeWithText("新对话").assertIsDisplayed()
        compose.onNodeWithContentDescription("打开菜单").assertIsDisplayed()
        compose.onNodeWithContentDescription("全局搜索").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals("Scroll-to-top must not open the menu", 0, menuCalls)
            assertEquals("Scroll-to-top must not pop the host route", 0, routeBackCalls)
        }
    }

    @Test
    fun archivedConversationsKeepTheRouteBackButton() {
        var routeBackCalls = 0
        showHome(archived = true, onBack = { routeBackCalls++ })
        scrollBy(10_000f)

        compose.onNodeWithContentDescription("回到顶部").assertDoesNotExist()
        compose.onNodeWithContentDescription("返回").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, routeBackCalls) }
    }

    private fun assertHomeActionsFitAndKeepTheirCallbacks() {
        var newCalls = 0
        var menuCalls = 0
        var searchCalls = 0
        showHome(
            onNew = { newCalls++ },
            onMenu = { menuCalls++ },
            onSearch = { searchCalls++ }
        )
        compose.onNodeWithText("新对话").assertIsDisplayed()
        compose.onNodeWithText("默认助手").assertIsDisplayed()
        assertTextFits("新对话")
        assertTextFits("默认助手")

        val newButton = compose.onNodeWithText("新对话").fetchSemanticsNode().boundsInRoot
        val menuButton = compose.onNodeWithContentDescription("打开菜单").fetchSemanticsNode().boundsInRoot
        val searchButton = compose.onNodeWithContentDescription("全局搜索").fetchSemanticsNode().boundsInRoot
        assertTrue("New conversation must precede the menu", newButton.right <= menuButton.left + 1f)
        assertTrue("The menu must precede global search", menuButton.right <= searchButton.left + 1f)
        assertEquals("The menu container must be square", menuButton.width, menuButton.height, 1f)
        assertEquals("The search container must be square", searchButton.width, searchButton.height, 1f)
        assertEquals("The menu circle must match the new conversation button height", newButton.height, menuButton.height, 1f)
        assertEquals("The search circle must match the new conversation button height", newButton.height, searchButton.height, 1f)
        val group = compose.onNodeWithTag("home-new-conversation-label", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("home-new-conversation-add", useUnmergedTree = true).assertIsDisplayed()
        assertEquals("The plus and label group must be centered within the button", newButton.center.x, group.center.x, 1f)
        listOf("打开菜单", "全局搜索").forEach { description ->
            val button = compose.onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot
            val icon = compose.onNodeWithContentDescription(description, useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            assertTrue("The icon must fit in $description", icon.width < button.width && icon.height < button.height)
            assertEquals("The icon must be horizontally centered in $description", button.center.x, icon.center.x, 1f)
            assertEquals("The icon must be vertically centered in $description", button.center.y, icon.center.y, 1f)
        }

        compose.onNodeWithText("新对话").performClick()
        compose.onNodeWithContentDescription("打开菜单").performClick()
        compose.onNodeWithContentDescription("全局搜索").performClick()
        compose.runOnIdle {
            assertEquals(1, newCalls)
            assertEquals(1, menuCalls)
            assertEquals(1, searchCalls)
        }
    }

    private fun assertTextFits(text: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("Text layout must be available for $text", layouts.isNotEmpty())
        assertFalse("The complete $text label must fit", layouts.any { it.hasVisualOverflow })
    }

    private fun showHome(
        conversations: List<Conversation> = emptyList(),
        archived: Boolean = false,
        onNew: () -> Unit = {},
        onMenu: () -> Unit = {},
        onSearch: () -> Unit = {},
        onBack: () -> Unit = {},
        hint: String? = "默认助手"
    ) {
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    CompositionLocalProvider(LocalWearBackAction provides onBack) {
                        ConversationsScreen(
                            conversations = conversations,
                            generating = emptySet(),
                            onOpen = {},
                            onActions = {},
                            onDelete = {},
                            archived = archived,
                            onMenu = onMenu,
                            onNewConversation = onNew,
                            newConversationHint = hint,
                            onSearch = onSearch
                        )
                    }
                }
            }
        }
    }

    private fun scrollBy(distance: Float) {
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) {
            it(0f, distance)
        }
        compose.waitForIdle()
    }

    private fun saveScreenshot(name: String) {
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val output = File("build/reports/home-actions").apply { mkdirs() }
            File(output, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}
