package moye.wear.wraive.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.wear.compose.material3.AppScaffold
import moye.wear.wraive.model.AppPreferences
import moye.wear.wraive.model.AssistantProfile
import moye.wear.wraive.model.ModelRef
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h480dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TranslationWorkbenchTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test(timeout = 60_000)
    fun addingAPresetWaitsForThePickerExitAndKeepsTheChosenLanguageAfterSave() {
        var presets by mutableStateOf(AppPreferences.DEFAULT_TRANSLATION_TARGET_LANGUAGES)
        var saveVersion by mutableStateOf(0)
        val saves = mutableListOf<Pair<Int, List<String>>>()
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    val version = saveVersion
                    TranslationScreen(
                        assistants = emptyList(),
                        targetLanguagePresets = presets,
                        onSaveTargetLanguagePresets = { saved -> saves += version to saved; presets = saved },
                        translate = { _, _, _ -> error("Not expected") }
                    )
                }
            }
        }
        compose.onNodeWithTag("translation-target-language").performClick()
        compose.onAllNodes(hasScrollAction()).onLast()
            .performScrollToNode(hasTestTag("translation-add-language"))
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithTag("translation-add-language").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(50)
            compose.onNodeWithTag("translation-add-language").assertExists()
            compose.onNodeWithTag("translation-new-language").assertDoesNotExist()
            compose.mainClock.advanceTimeBy(1_000)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithTag("translation-add-language").assertDoesNotExist()
        compose.onNodeWithTag("translation-new-language").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("  Esperanto  "))
        }
        compose.runOnIdle {
            saveVersion = 1
            presets = presets + "Arabic"
        }
        // Let the editor receive the updated callback before freezing exit animation.
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("保存").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(50)
            compose.onNodeWithTag("translation-new-language").assertTextContains("  Esperanto  ")
            compose.mainClock.advanceTimeBy(1_000)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithTag("translation-new-language").assertDoesNotExist()
        compose.onNodeWithTag("translation-target-language").assertTextContains("Esperanto")
        assertEquals(listOf(1 to (AppPreferences.DEFAULT_TRANSLATION_TARGET_LANGUAGES + listOf("Arabic", "Esperanto"))), saves)
    }

    @Test(timeout = 60_000)
    fun selectionsSurviveListRefreshAndTranslationUsesTheLatestCallbackWithEditableResult() {
        val first = AssistantProfile(id = "first", name = "First model", model = ModelRef("provider", "model"))
        val second = first.copy(id = "second", name = "Second model")
        var assistants by mutableStateOf(listOf(first, second))
        var presets by mutableStateOf(AppPreferences.DEFAULT_TRANSLATION_TARGET_LANGUAGES)
        var requestVersion by mutableStateOf(0)
        val requests = mutableListOf<List<Any?>>()
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    val version = requestVersion
                    TranslationScreen(assistants, presets) { source, target, assistant ->
                        requests += listOf(version, source, target, assistant)
                        "Bonjour"
                    }
                }
            }
        }
        compose.onNodeWithTag("translation-target-language").performClick()
        compose.onNodeWithText("English").performClick()
        compose.onNodeWithTag("translation-assistant-picker").performClick()
        compose.onNodeWithText("Second model").performClick()
        compose.runOnIdle {
            assistants = listOf(first, second.copy(name = "Renamed model"))
            presets = presets + "Arabic"
            requestVersion = 1
        }
        compose.onNodeWithTag("translation-target-language").assertTextContains("English")
        compose.onNodeWithTag("translation-assistant-picker").assertTextContains("Renamed model")
        compose.onNodeWithTag("translation-source").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("Hello"))
        }
        compose.onNodeWithTag("translation-submit").performClick()
        compose.onNodeWithTag("translation-result").assertTextContains("Bonjour")
        compose.onNodeWithTag("translation-result").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("Hello!"))
        }
        compose.onNodeWithTag("translation-result").assertTextContains("Hello!")
        assertEquals(listOf(listOf(1, "Hello", "English", "second")), requests)
    }
}
