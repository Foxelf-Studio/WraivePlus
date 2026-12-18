package moye.wear.wraive.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import moye.wear.wraive.data.appReleaseNotes
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.wear.compose.material3.AppScaffold
import moye.wear.wraive.ui.theme.WraiveTheme
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AboutScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun historyActionOmitsVersionListButStillOpensReleaseNotes() {
        rule.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh-CN") {
                AppScaffold { AboutScreen(httpClient = OkHttpClient()) }
            }
        }
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("查看更新历史"))
        rule.onNodeWithText(appReleaseNotes.joinToString(" · ") { "v${it.version}" }).assertDoesNotExist()
        rule.onNodeWithText("查看更新历史").performClick()
        rule.onNodeWithText("更新历史").assertIsDisplayed()
    }

    @Test
    fun repositoriesListUpstreamAboveFork() {
        rule.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh-CN") {
                AppScaffold { AboutScreen(httpClient = OkHttpClient()) }
            }
        }
        rule.waitForIdle()

        val upstream = rule.onNodeWithText("原仓库地址").fetchSemanticsNode().boundsInRoot
        val fork = rule.onNodeWithText("本仓库地址").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "upstream repo (top=${upstream.top}) should sit above fork (top=${fork.top})",
            upstream.top < fork.top
        )
        rule.onNodeWithText("github.com/youshen2/Wraive").assertIsDisplayed()
        rule.onNodeWithText("github.com/Foxelf-Studio/WraivePlus").assertIsDisplayed()
    }
}
