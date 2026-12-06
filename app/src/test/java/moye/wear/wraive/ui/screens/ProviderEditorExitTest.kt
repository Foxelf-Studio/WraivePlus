package moye.wear.wraive.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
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
import com.google.gson.Gson
import moye.wear.wraive.data.ProviderShareCodec
import moye.wear.wraive.model.KeyRotationStrategy
import moye.wear.wraive.model.ModelCapability
import moye.wear.wraive.model.ModelConfig
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.model.ProviderProtocol
import moye.wear.wraive.ui.components.LocalWearBackAction
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Exercise the production entry points; an exiting editor must retain the edited values. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h480dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProviderEditorExitTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val gson = Gson()
    private val codec = ProviderShareCodec(gson)

    @Test(timeout = 60_000)
    fun modelSaveWaitsForExitAndCancelKeepsDraftUntilTheNextOpen() {
        val provider = providerFixture()
        val original = ModelConfig(
            id = "model-exit-id", providerId = provider.id, displayName = "原始模型名称",
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.VISION, ModelCapability.TOOLS),
            maxContextTokens = 65_536, maxOutputTokens = 4_096, sortOrder = 17
        )
        var models by mutableStateOf(listOf(original))
        var saved: ModelConfig? = null
        var saveCount = 0
        var routeBack = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                CompositionLocalProvider(LocalWearBackAction provides { routeBack++ }) {
                    AppScaffold {
                        ProviderDetailsScreen(
                            provider = provider, models = models, fetchingModels = false,
                            gson = gson, shareCodec = codec, onSave = {}, onDelete = {},
                            onFetchModels = {},
                            onSaveModel = { value -> saved = value; models = listOf(value); saveCount++ },
                            onDeleteModel = {}
                        )
                    }
                }
            }
        }
        compose.onNodeWithText(original.displayName).performClick()
        replaceField(original.displayName, "已编辑模型名称")
        closeWithDraftRetained("保存") {
            assertField("model-exit-id")
            assertField("已编辑模型名称")
            compose.onNodeWithText("删除模型").assertExists()
            assertEquals("Model save must not navigate before the dialog exits", 0, saveCount)
            assertEquals(0, routeBack)
        }
        assertEquals(1, saveCount)
        assertEquals(original.copy(displayName = "已编辑模型名称"), saved)
        assertEquals(0, routeBack)

        compose.onNodeWithText("已编辑模型名称").performClick()
        assertField("model-exit-id")
        replaceField("已编辑模型名称", "取消中的模型草稿")
        closeWithDraftRetained("取消") {
            assertField("model-exit-id")
            assertField("取消中的模型草稿")
            compose.onNodeWithText("删除模型").assertExists()
            assertEquals(1, saveCount)
            assertEquals(0, routeBack)
        }
        assertEquals(1, saveCount)
        compose.onNodeWithText("已编辑模型名称").performClick()
        assertField("已编辑模型名称")
        compose.onNode(hasSetTextAction() and hasText("取消中的模型草稿")).assertDoesNotExist()
        assertEquals(original.copy(displayName = "已编辑模型名称"), models.single())
        assertEquals(0, routeBack)
    }

    @Test(timeout = 60_000)
    fun providerSaveKeepsEditedValuesDuringExitAndCancelDoesNotChangeSavedConfiguration() {
        val original = providerFixture()
        var provider by mutableStateOf(original)
        var saved: ProviderConfig? = null
        var saves = 0
        var routeBack = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                CompositionLocalProvider(LocalWearBackAction provides { routeBack++ }) {
                    AppScaffold {
                        ProviderDetailsScreen(
                            provider = provider, models = emptyList(), fetchingModels = false,
                            gson = gson, shareCodec = codec,
                            onSave = { value -> saved = value; provider = value; saves++ },
                            onDelete = {}, onFetchModels = {}, onSaveModel = {}, onDeleteModel = {}
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("供应商配置").performClick()
        replaceField(original.baseUrl, "https://saved-provider.example/v1/")
        closeWithDraftRetained("保存") {
            // The parent has already accepted the normalized URL. The exiting
            // field must still show the user's exact draft, including its slash.
            assertField("https://saved-provider.example/v1/")
            assertEquals(1, saves)
            assertEquals(0, routeBack)
        }
        val expected = original.copy(baseUrl = "https://saved-provider.example/v1")
        assertEquals(expected, saved)
        assertEquals(expected, provider)
        assertEquals(0, routeBack)

        compose.onNodeWithText("供应商配置").performClick()
        assertField(expected.baseUrl)
        replaceField(expected.baseUrl, "https://unsaved-provider.example/anthropic")
        closeWithDraftRetained("取消") {
            assertField("https://unsaved-provider.example/anthropic")
            assertEquals(1, saves)
            assertEquals(0, routeBack)
        }
        compose.onNodeWithText("供应商配置").performClick()
        assertField(expected.baseUrl)
        compose.onNode(hasSetTextAction() and hasText("https://unsaved-provider.example/anthropic")).assertDoesNotExist()
        assertEquals(1, saves)
        assertEquals(expected, provider)
        assertEquals(0, routeBack)
    }

    @Test(timeout = 60_000)
    fun providerCreationCallbackRunsAfterExitAndCancelledCreationStartsFreshNextTime() {
        var created: ProviderConfig? = null
        var creates = 0
        var opened = 0
        var routeBack = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                CompositionLocalProvider(LocalWearBackAction provides { routeBack++ }) {
                    AppScaffold {
                        ProvidersScreen(
                            providers = emptyList(), models = emptyList(), gson = gson, shareCodec = codec,
                            onCreate = { created = it; creates++ }, onOpen = { opened++ }
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("添加供应商").performClick()
        replaceField("https://api.openai.com/v1", "https://new-provider.example/v1/")
        closeWithDraftRetained("保存") {
            assertField("https://new-provider.example/v1/")
            assertEquals("Creating may change the route, so it must wait for exit", 0, creates)
            assertEquals(0, routeBack)
            assertEquals(0, opened)
        }
        assertEquals(1, creates)
        assertNotNull(created)
        assertEquals("https://new-provider.example/v1", created?.baseUrl)
        assertEquals(ProviderProtocol.OPENAI_CHAT, created?.protocol)
        assertTrue(created?.id?.isNotBlank() == true)
        assertEquals(0, opened)

        compose.onNodeWithText("添加供应商").performClick()
        assertField("https://api.openai.com/v1")
        replaceField("https://api.openai.com/v1", "https://cancelled-creation.example/v1")
        closeWithDraftRetained("取消") {
            assertField("https://cancelled-creation.example/v1")
            assertEquals(1, creates)
            assertEquals(0, routeBack)
        }
        compose.onNodeWithText("添加供应商").performClick()
        assertField("https://api.openai.com/v1")
        compose.onNode(hasSetTextAction() and hasText("https://cancelled-creation.example/v1")).assertDoesNotExist()
        assertEquals(1, creates)
        assertEquals(0, routeBack)
    }

    @Test(timeout = 60_000)
    fun providerImportRetainsTheShareDraftAndDefersCreationUntilItsDialogExits() {
        val imported = providerFixture().copy(id = "shared-original-id", name = "分享配置")
        val encoded = codec.encode(imported)
        var created: ProviderConfig? = null
        var creates = 0
        var opened = 0
        var routeBack = 0
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                CompositionLocalProvider(LocalWearBackAction provides { routeBack++ }) {
                    AppScaffold {
                        ProvidersScreen(
                            providers = emptyList(), models = emptyList(), gson = gson, shareCodec = codec,
                            onCreate = { created = it; creates++ }, onOpen = { opened++ }
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("导入分享配置").performClick()
        compose.onNode(hasSetTextAction() and hasText("粘贴 Wraive+ 分享文本"))
            .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(encoded)) }
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("导入").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(50)
            assertField(encoded)
            compose.onNodeWithText("导入").assertExists()
            assertEquals("Import may navigate to the new provider; wait for its exit", 0, creates)
            assertEquals(0, opened)
            assertEquals(0, routeBack)
            compose.mainClock.advanceTimeBy(1_000)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        compose.onNodeWithText("导入").assertDoesNotExist()
        compose.onNode(hasSetTextAction() and hasText(encoded)).assertDoesNotExist()
        assertEquals(1, creates)
        assertNotNull(created)
        assertNotEquals(imported.id, created?.id)
        assertEquals(imported, created?.copy(id = imported.id))
        assertEquals(0, opened)
        assertEquals(0, routeBack)
    }

    private fun replaceField(oldValue: String, newValue: String) {
        compose.onNode(hasSetTextAction() and hasText(oldValue))
            .performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(newValue)) }
    }

    private fun assertField(value: String) {
        compose.onNode(hasSetTextAction() and hasText(value)).assertExists()
    }

    private fun closeWithDraftRetained(action: String, duringExit: () -> Unit) {
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText(action).performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(50)
            compose.onNodeWithText("保存").assertExists()
            duringExit()
            compose.mainClock.advanceTimeBy(1_000)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        compose.onNodeWithText("保存").assertDoesNotExist()
    }

    private fun providerFixture() = ProviderConfig(
        id = "provider-exit-id", name = "退出测试供应商", protocol = ProviderProtocol.ANTHROPIC,
        baseUrl = "https://original-provider.example/anthropic/v1", apiKey = "fixture-key-one",
        apiKeys = listOf("fixture-key-two"), keyRotation = KeyRotationStrategy.RANDOM,
        group = "fixture-group", enabled = false, customHeaders = mapOf("X-Fixture" to "header-value"),
        customBody = mapOf("thinking" to mapOf("type" to "disabled")),
        usePromptCaching = true, sortOrder = 23
    )
}
