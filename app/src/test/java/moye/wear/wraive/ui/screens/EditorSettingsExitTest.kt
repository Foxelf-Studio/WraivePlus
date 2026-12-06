package moye.wear.wraive.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.wear.compose.material3.AppScaffold
import moye.wear.wraive.model.QuickPhrase
import moye.wear.wraive.model.SpeechConfig
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Real settings entry points must keep their edited fields throughout the exit transition. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h480dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorSettingsExitTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test(timeout = 60_000)
    fun quickPhraseSaveAndCancelRetainTheDraftThenReinitializeOnReopen() {
        val original = QuickPhrase(id = "phrase-exit", title = "原始短语", content = "原始内容", sortOrder = 7)
        var phrases by mutableStateOf(listOf(original))
        var saved: QuickPhrase? = null
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    QuickPhrasesScreen(
                        phrases = phrases,
                        assistants = emptyList(),
                        onSave = { value -> saved = value; phrases = listOf(value) },
                        onDelete = {}
                    )
                }
            }
        }
        compose.onNodeWithText("原始短语").performClick()
        compose.onNode(hasSetTextAction() and hasText("原始短语"))
            .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("保存后的短语")) }
        compose.onNode(hasSetTextAction() and hasText("原始内容"))
            .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("保存后的内容")) }
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("保存").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(50)
            compose.onNodeWithText("保存").assertExists()
            compose.onNodeWithText("原始短语").assertExists()
            compose.onNode(hasSetTextAction() and hasText("保存后的短语")).assertExists()
            compose.onNode(hasSetTextAction() and hasText("保存后的内容")).assertExists()
            // The delete action is an optional parent callback: it must stay in the
            // exiting editor even after its parent cleared the editing reference.
            compose.onNodeWithText("删除短语").assertExists()
            compose.mainClock.advanceTimeBy(1_000)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        compose.onNodeWithText("保存").assertDoesNotExist()
        assertEquals("phrase-exit", saved?.id)
        assertEquals(7, saved?.sortOrder)
        assertEquals("保存后的内容", saved?.content)

        compose.onNodeWithText("保存后的短语").performClick()
        compose.onNode(hasSetTextAction() and hasText("保存后的内容")).assertExists()
        compose.onNode(hasSetTextAction() and hasText("保存后的短语"))
            .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("取消的草稿")) }
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("取消").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(50)
            compose.onNodeWithText("保存").assertExists()
            compose.onNode(hasSetTextAction() and hasText("取消的草稿")).assertExists()
            compose.onNodeWithText("删除短语").assertExists()
            compose.mainClock.advanceTimeBy(1_000)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        compose.onNodeWithText("保存").assertDoesNotExist()
        compose.onNodeWithText("保存后的短语").performClick()
        compose.onNode(hasSetTextAction() and hasText("保存后的短语")).assertExists()
        compose.onNode(hasSetTextAction() and hasText("取消的草稿")).assertDoesNotExist()
        assertEquals("保存后的短语", phrases.single().title)
    }

    @Test(timeout = 60_000)
    fun speechCancelKeepsUnsavedFieldsDuringExitAndUsesLatestConfigNextTime() {
        var config by mutableStateOf(SpeechConfig(name = "原始语音配置", speed = 1.2f))
        var saves = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    VoiceSettingsScreen(config = config, onSave = { config = it; saves++ }, onTest = {})
                }
            }
        }
        compose.onNodeWithText("原始语音配置").performClick()
        compose.onNode(hasSetTextAction() and hasText("原始语音配置"))
            .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("尚未保存的语音配置")) }
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("取消").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(50)
            compose.onNodeWithText("保存").assertExists()
            compose.onNode(hasSetTextAction() and hasText("尚未保存的语音配置")).assertExists()
            compose.mainClock.advanceTimeBy(1_000)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        compose.onNodeWithText("保存").assertDoesNotExist()
        assertEquals(0, saves)
        assertEquals("原始语音配置", config.name)
        compose.runOnIdle { config = config.copy(name = "外部更新的语音配置", speed = 1.4f) }
        compose.onNodeWithText("外部更新的语音配置").performClick()
        compose.onNode(hasSetTextAction() and hasText("外部更新的语音配置")).assertExists()
        compose.onNode(hasSetTextAction() and hasText("1.4")).assertExists()
        compose.onNode(hasSetTextAction() and hasText("尚未保存的语音配置")).assertDoesNotExist()
        assertTrue(config.speed > 1.3f)
    }
}
