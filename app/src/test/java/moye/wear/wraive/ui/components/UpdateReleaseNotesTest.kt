package moye.wear.wraive.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.wear.compose.material3.AppScaffold
import moye.wear.wraive.network.UpdateInfo
import moye.wear.wraive.network.UpdateRelease
import moye.wear.wraive.network.UpdateSource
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
@Config(sdk = [33], application = Application::class, qualifiers = "w192dp-h192dp-round-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UpdateReleaseNotesTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun automaticNoticeScrollsPastFourLinesAndFiveHundredCharactersToEveryAction() {
        val lines = List(12) { index -> "release line ${index + 1}: ${"完整更新说明".repeat(6)}" }
        val notes = lines.joinToString("\n")
        assertTrue(notes.length > 500)
        var opened = 0
        var ignored = 0
        var dismissed = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    UpdateNoticeDialog(
                        version = "9.9.9",
                        notes = notes,
                        onOpenAbout = { opened++ },
                        onIgnore = { ignored++ },
                        onDismiss = { dismissed++ }
                    )
                }
            }
        }
        settleOpen()

        // Only the WearListScreen owns vertical scrolling; note Texts must not nest scrollers.
        compose.onAllNodes(hasScrollAction()).assertCountEquals(1)
        lines.forEach { line -> scrollToText(line).assertIsDisplayed() }
        scrollToText("前往关于页更新").performClick()
        scrollToText("忽略此版本").performClick()
        scrollToText("稍后").performClick()
        assertEquals(1, opened)
        assertEquals(1, ignored)
        assertEquals(1, dismissed)
    }

    @Test
    fun downloadDialogScrollsThroughLongUnbrokenNotesToBothDownloadChannelsAndLater() {
        val notes = "开始说明" + "长说明😀".repeat(180) + "发布说明最后一段"
        assertTrue(notes.length > 500)
        val blocks = updateReleaseNoteBlocks(notes)
        val downloaded = mutableListOf<UpdateSource>()
        var dismissed = 0
        val info = UpdateInfo(
            version = "9.9.9",
            notes = notes,
            releases = UpdateSource.entries.associateWith { source ->
                UpdateRelease(
                    source = source,
                    version = "9.9.9",
                    notes = notes,
                    pageUrl = "https://example.invalid/${source.name}/release",
                    apkUrl = "https://example.invalid/${source.name}/app.apk"
                )
            }
        )
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    UpdateDownloadDialog(
                        info = info,
                        downloading = null,
                        progress = 0,
                        error = null,
                        onDownload = { downloaded += it },
                        onOpenPage = {},
                        onDismiss = { dismissed++ }
                    )
                }
            }
        }
        settleOpen()

        compose.onAllNodes(hasScrollAction()).assertCountEquals(1)
        scrollToText(blocks.first()).assertIsDisplayed()
        scrollToText(blocks.last()).assertIsDisplayed()
        UpdateSource.entries.forEach { source -> scrollToText("${source.label} 下载").performClick() }
        scrollToText("稍后").performClick()
        assertEquals(UpdateSource.entries, downloaded)
        assertEquals(1, dismissed)
    }

    @Test
    fun chunkingPreservesAllWhitespaceLineEndingsAndUnicodeWithoutSplittingSurrogatePairs() {
        val notes = "  开头\r\n\r\n" + "😀".repeat(99) + "\n\t继续说明\r结尾  \n"
        val blocks = updateReleaseNoteBlocks(notes)
        assertEquals(notes, blocks.joinToString(""))
        assertTrue(blocks.size > 4)
        blocks.forEach { block ->
            assertTrue(block.codePointCount(0, block.length) <= 80)
            assertFalse(Character.isLowSurrogate(block.first()))
            assertFalse(Character.isHighSurrogate(block.last()))
        }
        assertTrue(updateReleaseNoteBlocks("").isEmpty())
    }

    @Test
    fun releaseNotesRetainTheirPublishedLanguageWhenAppLanguageChanges() {
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "en", themeMode = "dark") {
                AppScaffold {
                    UpdateNoticeDialog(
                        version = "9.9.9",
                        // This matches a UI dictionary entry, but is remote release content.
                        notes = "保存",
                        onOpenAbout = {},
                        onIgnore = {},
                        onDismiss = {}
                    )
                }
            }
        }
        settleOpen()
        scrollToText("保存").assertIsDisplayed()
        compose.onNodeWithText("Save").assertDoesNotExist()
    }

    private fun settleOpen() {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
    }

    private fun scrollToText(text: String): SemanticsNodeInteraction {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true))
        return compose.onNodeWithText(text, substring = true)
    }
}
