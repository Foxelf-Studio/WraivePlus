package moye.wear.wraive.ui.components

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.wear.compose.material3.AppScaffold
import moye.wear.wraive.network.UpdateInfo
import moye.wear.wraive.network.UpdateRelease
import moye.wear.wraive.network.UpdateSource
import moye.wear.wraive.ui.screens.AboutScreen
import moye.wear.wraive.ui.theme.WraiveTheme
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowEnvironment
import java.io.File
import java.nio.file.Files

/** Frozen-frame checks: closing keeps the leaf's original content until Wear Dialog exits. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h480dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UpdateAndPickerExitTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun updateDownloadUsesLocalBackAndRetainsTheOriginalPayloadDuringExit() {
        val visible = mutableStateOf(true)
        val info = mutableStateOf(update("9.9.9", "original release notes"))
        var routeBackCalls = 0
        var localBackCalls = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    CompositionLocalProvider(LocalWearBackAction provides { routeBackCalls++ }) {
                        UpdateDownloadDialog(
                            info = info.value,
                            downloading = null,
                            progress = 0,
                            error = null,
                            onDownload = {},
                            onOpenPage = {},
                            onDismiss = {
                                localBackCalls++
                                visible.value = false
                                info.value = update("0.0.0", "reset notes")
                            },
                            visible = visible.value
                        )
                    }
                }
            }
        }
        settleOpen()
        compose.onNodeWithText("更新 v9.9.9").assertExists()
        scrollDialogToEnd()
        compose.mainClock.autoAdvance = false
        compose.onAllNodesWithContentDescription("返回").onLast().performClick()
        compose.mainClock.advanceTimeBy(50)
        compose.waitForIdle()
        assertEquals(1, localBackCalls)
        assertEquals("The dialog back must not pop the host screen", 0, routeBackCalls)
        compose.onNodeWithText("GitHub 暂无 v9.9.9").assertExists()
        compose.onNodeWithText("GitHub 暂无 v0.0.0").assertDoesNotExist()
        finishExit()
        compose.onNodeWithText("GitHub 暂无 v9.9.9").assertDoesNotExist()

        compose.runOnIdle {
            info.value = update("10.0.0", "new release notes")
            visible.value = true
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        compose.onNodeWithText("更新 v10.0.0").assertExists()
    }

    @Test
    fun updateNoticeKeepsVersionAndNotesForExit() {
        val visible = mutableStateOf(true)
        val version = mutableStateOf("9.9.9")
        var routeBackCalls = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    CompositionLocalProvider(LocalWearBackAction provides { routeBackCalls++ }) {
                        UpdateNoticeDialog(
                            version = version.value,
                            notes = "original notice notes",
                            onOpenAbout = {},
                            onIgnore = {},
                            onDismiss = {
                                visible.value = false
                                version.value = "0.0.0"
                            },
                            visible = visible.value
                        )
                    }
                }
            }
        }
        settleOpen()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle {
            visible.value = false
            version.value = "0.0.0"
        }
        compose.mainClock.advanceTimeBy(50)
        compose.waitForIdle()
        assertEquals(0, routeBackCalls)
        compose.onNodeWithText("发现新版本 v9.9.9").assertExists()
        compose.onNodeWithText("original notice notes").assertExists()
        compose.onNodeWithText("发现新版本 v0.0.0").assertDoesNotExist()
        finishExit()
        compose.onNodeWithText("发现新版本 v9.9.9").assertDoesNotExist()
    }

    @Test
    fun aboutKeepsTheUpdateDownloadDialogComposedWhileClosing() {
        val release = """{"tag_name":"v99.0.0","body":"retained update notes","html_url":"https://example.invalid/release","assets":[]}"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val body = if (chain.request().url.host == "api.github.com") "[$release]" else release
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold { AboutScreen(httpClient = http) }
            }
        }
        compose.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText("检查更新"))
        compose.onNodeWithText("检查更新").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("更新 v99.0.0").fetchSemanticsNodes().isNotEmpty()
        }
        settleOpen()
        scrollDialogToEnd()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("稍后").performClick()
        compose.mainClock.advanceTimeBy(50)
        compose.waitForIdle()
        compose.onNodeWithText("稍后").assertExists()
        finishExit()
        compose.onNodeWithText("稍后").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [28], qualifiers = "w240dp-h480dp-mdpi")
    fun phonePickerRetainsFilesForExitDeliversOnceAndRefreshesMimeOnNextSession() {
        val root = Files.createTempDirectory("picker-exit-").toFile()
        val text = File(root, "original.txt").apply { writeText("test fixture") }
        val image = File(root, "next.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        ShadowEnvironment.setExternalStorageDirectory(root.toPath())
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)
        shadowOf(compose.activity.packageManager).setSystemFeature(PackageManager.FEATURE_WATCH, false)
        lateinit var launcher: WearFilePickerLauncher
        var callbacks = 0
        var selected = emptyList<Uri>()
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    launcher = rememberWearMultiFilePicker {
                        callbacks++
                        selected = it
                    }
                }
            }
        }
        compose.runOnIdle { launcher.launch(arrayOf("text/plain")) }
        settleOpen()
        awaitFile(text.name)
        compose.onNodeWithText(image.name).assertDoesNotExist()
        compose.onNodeWithText(text.name).performClick()
        scrollDialogToEnd()
        compose.mainClock.autoAdvance = false
        // Dispatch the same already-captured click twice before recomposition. A
        // retained outgoing dialog must not deliver the selection callback twice.
        compose.onNodeWithText("选择 (1)").performSemanticsAction(SemanticsActions.OnClick) { click ->
            click()
            click()
        }
        compose.mainClock.advanceTimeBy(50)
        compose.waitForIdle()
        assertEquals(1, callbacks)
        assertEquals(listOf(Uri.fromFile(text)), selected)
        compose.onNodeWithText("选择 (1)").assertExists()
        finishExit()
        compose.onNodeWithText("选择 (1)").assertDoesNotExist()

        compose.runOnIdle { launcher.launch(arrayOf("image/*")) }
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        awaitFile(image.name)
        compose.onNodeWithText(text.name).assertDoesNotExist()
        scrollDialogToEnd()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("取消").performClick()
        compose.mainClock.advanceTimeBy(50)
        compose.waitForIdle()
        compose.onNodeWithText("取消").assertExists()
        finishExit()
        compose.onNodeWithText("取消").assertDoesNotExist()
        assertEquals("Cancel must not produce another selected-file callback", 1, callbacks)
    }

    private fun update(version: String, notes: String) = UpdateInfo(
        version = version,
        notes = notes,
        releases = emptyMap<UpdateSource, UpdateRelease>()
    )

    private fun settleOpen() {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
    }

    private fun finishExit() {
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = true
    }

    private fun scrollDialogToEnd() {
        compose.onAllNodes(hasScrollAction()).onLast().performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            scroll(0f, 10_000f)
        }
        compose.waitForIdle()
    }

    private fun awaitFile(name: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty())
    }
}
