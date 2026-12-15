package moye.wear.wraive.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.AnnotatedString
import androidx.wear.compose.material3.AppScaffold
import moye.wear.wraive.model.AppPreferences
import moye.wear.wraive.model.AssistantProfile
import moye.wear.wraive.model.ModelRef
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.MessageSearchHit
import moye.wear.wraive.ui.theme.WraiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import moye.wear.wraive.ui.components.LocalWearBackAction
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
    fun fixedClassicalTargetIsSelectableAndNeverPersistedAsAUserPreset() {
        val defaultLanguages = AppPreferences.DEFAULT_TRANSLATION_TARGET_LANGUAGES
        val assistant = AssistantProfile(id = "classical", name = "Classical", model = ModelRef("provider", "model"))
        var presets by mutableStateOf(defaultLanguages)
        val saves = mutableListOf<List<String>>()
        val submittedTargets = mutableListOf<String>()
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    TranslationScreen(listOf(assistant), presets, { saves += it; presets = it }) { _, target, _ ->
                        submittedTargets += target
                        "释义样例"
                    }
                }
            }
        }
        compose.onNodeWithTag("translation-target-language").performClick()
        compose.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasTestTag("translation-classical-target"))
        compose.onNodeWithTag("translation-classical-target").assertIsDisplayed().performClick()
        compose.onNodeWithTag("translation-target-language").assertTextContains("文言文→白话文")
        compose.onNodeWithTag("translation-source").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("然"))
        }
        compose.onNodeWithTag("translation-submit").performClick()
        compose.onNodeWithTag("translation-result").assertTextContains("释义样例")
        assertEquals(listOf(AppPreferences.CLASSICAL_TO_VERNACULAR_TARGET), submittedTargets)
        compose.onNodeWithTag("translation-target-language").performClick()
        compose.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasTestTag("translation-classical-target"))
        compose.onNodeWithTag("translation-classical-target").assertIsDisplayed()
        compose.onNodeWithTag("translation-preset:文言文→白话文").assertDoesNotExist()
        assertEquals(emptyList<List<String>>(), saves)
        assertEquals(defaultLanguages, presets)
    }

    @Test(timeout = 60_000)
    fun fixedClassicalTargetCannotBeAddedAsACustomPreset() {
        var presets by mutableStateOf(AppPreferences.DEFAULT_TRANSLATION_TARGET_LANGUAGES)
        val saves = mutableListOf<List<String>>()
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    TranslationScreen(emptyList(), presets, { saves += it; presets = it }) { _, _, _ -> "" }
                }
            }
        }
        compose.onNodeWithTag("translation-target-language").performClick()
        compose.onAllNodes(hasScrollAction()).onLast()
            .performScrollToNode(hasTestTag("translation-classical-target"))
        compose.onAllNodes(hasScrollAction()).onLast()
            .performScrollToNode(hasTestTag("translation-add-language"))
        compose.onNodeWithTag("translation-add-language").performClick()
        compose.onNodeWithTag("translation-new-language").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString(AppPreferences.CLASSICAL_TO_VERNACULAR_TARGET))
        }
        compose.onNodeWithText("保存").assertIsNotEnabled()
        compose.onNodeWithText("取消").performClick()
        assertEquals(emptyList<List<String>>(), saves)
        assertEquals(AppPreferences.DEFAULT_TRANSLATION_TARGET_LANGUAGES, presets)
    }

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

    @Test(timeout = 60_000)
    fun swipingTheSelectedCustomPresetDeletesItAndKeepsTheDraft() {
        var presets by mutableStateOf(AppPreferences.DEFAULT_TRANSLATION_TARGET_LANGUAGES + "Esperanto")
        val saves = mutableListOf<List<String>>()
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    TranslationScreen(emptyList(), presets, { saves += it; presets = it }) { _, _, _ -> "" }
                }
            }
        }
        compose.onNodeWithTag("translation-source").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("Keep this draft"))
        }
        compose.onNodeWithTag("translation-target-language").performClick()
        compose.onAllNodes(hasScrollAction()).onLast()
            .performScrollToNode(hasTestTag("translation-preset:Esperanto"))
        compose.onNodeWithText("Esperanto").performClick()
        compose.onNodeWithTag("translation-target-language").assertTextContains("Esperanto").performClick()
        compose.onAllNodes(hasScrollAction()).onLast()
            .performScrollToNode(hasTestTag("translation-preset:Esperanto"))
        // A slow drag must reach the reveal threshold before the enclosing
        // Wear Dialog claims it as a dismissal gesture.
        compose.onNodeWithTag("translation-preset:Esperanto").performTouchInput {
            val start = Offset(width * 0.85f, center.y)
            down(start)
            moveTo(start - Offset(9f, 0f), delayMillis = 80)
            moveTo(Offset(width * 0.08f, center.y), delayMillis = 350)
            up()
        }
        compose.waitForIdle()
        if (compose.onAllNodes(hasTestTag("translation-preset:Esperanto")).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("删除语言预设").performClick()
        }
        compose.onNodeWithTag("translation-preset:Esperanto").assertDoesNotExist()
        assertEquals(listOf(AppPreferences.DEFAULT_TRANSLATION_TARGET_LANGUAGES), saves)
        compose.onNodeWithText("取消").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("translation-target-language").assertTextContains("中文")
        compose.onNodeWithTag("translation-source").assertTextContains("Keep this draft")
    }

    @Test(timeout = 60_000)
    fun consecutiveDeletesUseLatestCallbackWithoutResurrectingPendingRemovals() {
        val builtIns = AppPreferences.DEFAULT_TRANSLATION_TARGET_LANGUAGES
        var presets by mutableStateOf(builtIns + listOf("Esperanto", "Italiano"))
        var version by mutableStateOf(0)
        val saves = mutableListOf<Pair<Int, List<String>>>()
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    val callbackVersion = version
                    TranslationScreen(emptyList(), presets, { saves += callbackVersion to it }) { _, _, _ -> "" }
                }
            }
        }
        compose.onNodeWithTag("translation-target-language").performClick()
        fun delete(language: String) {
            compose.onAllNodes(hasScrollAction()).onLast()
                .performScrollToNode(hasTestTag("translation-preset:$language"))
            val action = compose.onNodeWithText(language).fetchSemanticsNode()
                .config[SemanticsActions.CustomActions].single { it.label == "删除语言预设" }
            compose.runOnIdle { action.action() }
            compose.onNodeWithTag("translation-preset:$language").assertDoesNotExist()
        }
        delete("Esperanto")
        compose.runOnIdle {
            // A preferences refresh may arrive before the prior save is acknowledged.
            presets = presets + "Arabic"
            version = 1
        }
        delete("Italiano")
        assertEquals(listOf(0 to (builtIns + "Italiano"), 1 to (builtIns + "Arabic")), saves)
        compose.onNodeWithText("取消").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("translation-target-language").performClick()
        compose.onAllNodes(hasScrollAction()).onLast()
            .performScrollToNode(hasTestTag("translation-add-language"))
        compose.onNodeWithTag("translation-preset:Esperanto").assertDoesNotExist()
        compose.onNodeWithTag("translation-preset:Italiano").assertDoesNotExist()
    }

    @Test(timeout = 60_000)
    fun translationBottomArrowReturnsToTheTopWithoutLeavingTheScreen() {
        var backs = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                CompositionLocalProvider(LocalWearBackAction provides { backs++ }) {
                    AppScaffold { TranslationScreen(emptyList()) { _, _, _ -> "" } }
                }
            }
        }
        compose.onNodeWithTag("translation-result").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("Long translated text\n".repeat(20)))
        }
        compose.onAllNodes(hasScrollAction()).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) {
            it(0f, 10_000f)
        }
        compose.onNodeWithContentDescription("回到顶部").assertIsDisplayed().performClick()
        compose.onNodeWithTag("translation-target-language").assertIsDisplayed()
        assertEquals(0, backs)
    }

    @Test(timeout = 60_000)
    fun searchBottomArrowReturnsToSearchControlsAndKeepsResults() {
        var backs = 0
        val conversation = Conversation(id = "search", assistantId = "assistant")
        val hits = (1..12).map { index ->
            MessageSearchHit(
                conversation.copy(title = "Result $index"),
                ChatMessage(id = "result-$index", conversationId = conversation.id,
                    role = MessageRole.USER, content = "Search result $index")
            )
        }
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                CompositionLocalProvider(LocalWearBackAction provides { backs++ }) {
                    AppScaffold { GlobalSearchScreen(search = { hits }, onOpen = {}) }
                }
            }
        }
        compose.onNodeWithText("搜索").performClick()
        compose.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText("Result 12"))
        compose.onNodeWithText("Result 12").assertIsDisplayed()
        compose.onNodeWithContentDescription("回到顶部").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("搜索").assertIsDisplayed()
        assertEquals(0, backs)
        compose.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText("Result 12"))
        compose.onNodeWithText("Result 12").assertIsDisplayed()
    }
}
