package moye.wear.wraive.ui

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.longClick
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.MessageRole
import com.google.gson.Gson
import moye.wear.wraive.data.ProviderShareCodec
import moye.wear.wraive.ui.screens.ProviderDetailsScreen
import moye.wear.wraive.model.ModelCapability
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.compose.material3.AppScaffold
import kotlinx.coroutines.runBlocking
import moye.wear.wraive.WraiveApplication
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.model.ProviderProtocol
import moye.wear.wraive.model.ModelConfig
import moye.wear.wraive.network.BalanceState
import moye.wear.wraive.ui.components.LocalWearBackAction
import moye.wear.wraive.ui.navigation.AppNavigation
import moye.wear.wraive.ui.screens.MainMenuScreen
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class NavigationUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun homeMenuAndNestedSettingsNavigateWithEdgeButtons() {
        val application = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as WraiveApplication
        val graph = application.graph
        val originalPreferences = graph.preferences.preferences.value
        val conversations = List(6) { index ->
            Conversation(assistantId = "navigation-preview", title = "会话 ${index + 1}",
                lastMessagePreview = "继续上次的对话", pinned = index == 0,
                updatedAt = System.currentTimeMillis() - index * 1000)
        }
        val archived = Conversation(assistantId = "navigation-preview", title = "归档示例", archived = true)
        val providerA = ProviderConfig(name = "界面预览 A", protocol = ProviderProtocol.OPENAI_CHAT,
            baseUrl = "https://example.invalid/v1")
        val providerB = providerA.copy(id = java.util.UUID.randomUUID().toString(), name = "界面预览 B")
        val modelA = ModelConfig(id = "preview-model", providerId = providerA.id, displayName = "预览模型 A")
        val modelB = modelA.copy(providerId = providerB.id, displayName = "预览模型 B")
        runBlocking {
            (conversations + archived).forEach { graph.repository.upsertConversation(it) }
            listOf(providerA, providerB).forEach { graph.repository.upsertProvider(it) }
            listOf(modelA, modelB).forEach { graph.repository.upsertModel(it) }
        }
        graph.preferences.update { it.copy(localeTag = "zh", dynamicColor = false) }
        try {
            compose.setContent {
                WraiveTheme(dynamicColor = false, localeTag = "zh") {
                    AppScaffold { AppNavigation(graph) }
                }
            }
            compose.onNodeWithText("新对话").assertIsDisplayed()
            capture("home")
            scrollToText("会话 1")
            compose.onNodeWithText("会话 1").assertIsDisplayed()
            scrollToText("会话 6")
            compose.onNodeWithText("会话 6").assertIsDisplayed()
            scrollToEdge("打开菜单")
            capture("home-menu-edge")
            compose.onNodeWithContentDescription("打开菜单").performClick()
            assertEquals(0, compose.onAllNodes(hasText("新对话")).fetchSemanticsNodes().size)
            compose.onNodeWithText("临时对话").assertIsDisplayed()
            compose.onNodeWithText("快速问答模式").assertDoesNotExist()
            capture("menu")
            scrollToText("归档会话")
            compose.onNodeWithText("归档会话").performClick()
            compose.onNodeWithText("归档示例").assertIsDisplayed()
            compose.onNodeWithText("会话 1").assertDoesNotExist()
            goBack()
            scrollToText("设置")
            compose.onNodeWithText("设置").performClick()
            capture("settings")
            scrollToText("模型与助手")
            compose.onNodeWithText("模型与助手").performClick()
            scrollToEdge("返回")
            capture("settings-section-back")
            scrollToText("模型供应商")
            compose.onNodeWithText("模型供应商").performClick()
            scrollToEdge("返回")
            compose.onNodeWithText(modelA.displayName).assertDoesNotExist()
            compose.onNodeWithText("添加模型").assertDoesNotExist()
            capture("providers-back")
            scrollToText(providerA.name)
            compose.onNodeWithText(providerA.name).performClick()
            capture("provider-details")
            scrollToText(modelA.displayName)
            positionTextNearTop(modelA.displayName)
            compose.onNodeWithText(modelB.displayName).assertDoesNotExist()
            capture("provider-models")
            compose.onNodeWithText(modelA.displayName).performClick()
            compose.onNodeWithText("显示名称").performTextReplacement("预览模型 A 已编辑")
            scrollToText("取消")
            compose.onAllNodes(hasScrollAction()).onLast().performTouchInput { swipeUp() }
            compose.onNodeWithText("保存").performClick()
            scrollToText("预览模型 A 已编辑")
            compose.onNodeWithText("预览模型 A 已编辑").assertIsDisplayed()
            goBack()
            scrollToText(providerB.name)
            compose.onNodeWithText(providerB.name).performClick()
            scrollToText(modelB.displayName)
            compose.onNodeWithText(modelB.displayName).assertIsDisplayed()
            compose.onNodeWithText("预览模型 A 已编辑").assertDoesNotExist()
            goBack()
            goBack()
            compose.onNodeWithText("助手").assertIsDisplayed()
            goBack()
            scrollToText("关于 Wraive")
            compose.onNodeWithText("关于 Wraive").performClick()
            capture("about")
            scrollToText("开源地址")
            positionTextNearTop("开源地址")
            capture("about-source")
            compose.onNodeWithText("开源地址").performClick()
            compose.onNodeWithContentDescription("开源仓库二维码").assertIsDisplayed()
            capture("source-qr")
            goBack()
            scrollToText("爅峫")
            compose.onNodeWithContentDescription("开发者头像").assertIsDisplayed()
            capture("about-author")
            scrollToText("Kelivo")
            positionTextNearTop("Kelivo")
            capture("about-kelivo")
            scrollToText("更新内容")
            positionTextNearTop("更新内容")
            capture("about-changelog")
            goBack()
            compose.onNodeWithText("关于 Wraive").assertIsDisplayed()
            goBack()
            goBack()
            compose.onNodeWithContentDescription("打开菜单").assertIsDisplayed()
        } finally {
            runBlocking {
                (conversations + archived).forEach { graph.repository.deleteConversation(it.id) }
                listOf(providerA, providerB).forEach { graph.repository.deleteProvider(it.id) }
            }
            graph.preferences.replace(originalPreferences)
        }
    }

    @Test
    fun tokenPresetsAndCustomLimitCanBeSavedInEitherLanguage() {
        val provider = ProviderConfig(name = "Test", protocol = ProviderProtocol.OPENAI_CHAT, baseUrl = "https://example.invalid")
        val original = ModelConfig(id = "preset-test", providerId = provider.id, displayName = "Model A")
        var saved: ModelConfig? = null
        val language = mutableStateOf("zh")
        val gson = Gson()
        val codec = ProviderShareCodec(gson)
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = language.value) {
                AppScaffold {
                    ProviderDetailsScreen(provider = provider, models = listOf(original), fetchingModels = false,
                        gson = gson, shareCodec = codec, onSave = {}, onDelete = {}, onFetchModels = {},
                        onSaveModel = { saved = it }, onDeleteModel = {})
                }
            }
        }
        fun clickLabel(value: String) {
            scrollToText(value)
            compose.onNodeWithText(value).performSemanticsAction(SemanticsActions.OnClick)
            compose.waitForIdle()
        }
        clickLabel("Model A")
        clickLabel("高级设置")
        clickLabel("上下文 Token")
        clickLabel("272k")
        scrollToText("272k · 272000")
        clickLabel("最大输出 Token")
        clickLabel("64k")
        scrollToText("64k · 65536")
        clickLabel("工具调用")
        compose.runOnIdle { language.value = "en" }
        scrollToText("Vision")
        clickLabel("Maximum output tokens")
        clickLabel("Custom")
        scrollToText("65536")
        compose.onNode(hasSetTextAction() and hasText("65536")).performTextReplacement("10001")
        scrollToText("Cancel")
        compose.onNodeWithText("Save").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(272000, saved?.maxContextTokens)
        assertEquals(10001, saved?.maxOutputTokens)
        assertEquals(setOf(ModelCapability.TEXT, ModelCapability.TOOLS), saved?.capabilities)
    }

    @Test
    fun timelineIsAPageAndCanNavigateAcrossHistoryPages() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as WraiveApplication
        val graph = app.graph
        val prefs = graph.preferences.preferences.value
        val chat = Conversation(assistantId = "timeline", title = "时间轴测试", pinned = true)
        val prompts = listOf("电势与电场有什么区别？", "推导匀强电场的公式", "计算两点间的电势差", "电场力做功的条件", "整理成复习表格")
        val messages = List(60) { index ->
            ChatMessage(conversationId = chat.id, role = MessageRole.USER, content = prompts[index % prompts.size],
                createdAt = chat.createdAt + index * 60_000L)
        }
        try {
            graph.preferences.update { it.copy(lastUpdateCheckAt = System.currentTimeMillis()) }
            runBlocking {
                graph.repository.upsertConversation(chat)
                messages.forEach { graph.repository.upsertMessage(it) }
            }
            compose.setContent {
                WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                    AppScaffold { AppNavigation(graph) }
                }
            }
            scrollToText(chat.title)
            compose.onNodeWithText(chat.title).performClick()
            val indicator = compose.onNodeWithTag("chat-timeline-indicator")
            fun openTimeline() {
                indicator.performTouchInput { longClick() }
                compose.waitUntil(8_000) {
                    compose.onAllNodes(hasTestTag("chat-timeline-round-${messages.last().id}")).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag("chat-timeline").assertIsDisplayed()
            }
            openTimeline()
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
            compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("chat-list")).fetchSemanticsNodes().isEmpty() }
            capture("timeline-newest")
            goBack()
            compose.onNodeWithTag("chat-list").assertIsDisplayed()
            openTimeline()
            val tag = "chat-timeline-round-${messages.first().id}"
            compose.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
            val target = "message-${messages.first().id}"
            compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(target)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(target).assertIsDisplayed()
            compose.onNodeWithTag("chat-timeline").assertDoesNotExist()
        } finally {
            graph.preferences.replace(prefs)
            runBlocking { graph.repository.deleteConversation(chat.id) }
        }
    }

    @Test
    fun menuShortcutOpensModelSettingsAndReturnsDirectlyToMenu() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as WraiveApplication
        val original = app.graph.preferences.preferences.value
        try {
            app.graph.preferences.update { it.copy(lastUpdateCheckAt = System.currentTimeMillis()) }
            compose.setContent {
                WraiveTheme(dynamicColor = false, localeTag = "zh") {
                    AppScaffold { AppNavigation(app.graph) }
                }
            }
            scrollToEdge("打开菜单")
            compose.onNodeWithContentDescription("打开菜单").performClick()
            scrollToText("模型与助手")
            compose.onNodeWithText("管理助手").assertDoesNotExist()
            compose.onNodeWithText("模型与助手").performClick()
            scrollToText("模型供应商")
            compose.onNodeWithText("模型供应商").assertIsDisplayed()
            scrollToText("助手")
            compose.onNodeWithText("助手").assertIsDisplayed()
            goBack()
            scrollToText("临时对话")
            compose.onNodeWithText("临时对话").assertIsDisplayed()
        } finally {
            app.graph.preferences.replace(original)
        }
    }

    @Test
    fun changingBalanceProviderRefreshesTheOpenMenu() {
        val application = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as WraiveApplication
        val graph = application.graph
        val original = graph.preferences.preferences.value
        val first = ProviderConfig(name = "测试甲", protocol = ProviderProtocol.OPENAI_CHAT,
            baseUrl = "https://example.invalid/v1")
        val second = first.copy(id = java.util.UUID.randomUUID().toString(), name = "测试乙", apiKey = "fixture", baseUrl = "invalid")
        try {
            runBlocking {
                graph.repository.upsertProvider(first)
                graph.repository.upsertProvider(second)
            }
            graph.preferences.update { it.copy(balanceProviderId = first.id, lastUpdateCheckAt = System.currentTimeMillis()) }
            compose.setContent {
                WraiveTheme(dynamicColor = false, localeTag = "zh") {
                    AppScaffold { AppNavigation(graph) }
                }
            }
            scrollToEdge("打开菜单")
            compose.onNodeWithContentDescription("打开菜单").performClick()
            compose.onNodeWithText("未填写 API Key").assertIsDisplayed()
            compose.onNodeWithText("测试甲 余额").performClick()
            scrollToText(second.name)
            compose.onNodeWithText(second.name).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Base URL 无效")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("测试乙 余额").assertIsDisplayed()
            compose.onNodeWithText("未填写 API Key").assertDoesNotExist()
        } finally {
            graph.preferences.replace(original)
            runBlocking {
                graph.repository.deleteProvider(first.id)
                graph.repository.deleteProvider(second.id)
            }
        }
    }

    @Test
    fun balanceProviderPickerBackDismissesDialogWithoutPoppingMenu() {
        var navigationBackCalls = 0
        val provider = ProviderConfig(
            name = "余额测试供应商",
            protocol = ProviderProtocol.OPENAI_CHAT,
            baseUrl = "https://example.invalid/v1"
        )
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh") {
                AppScaffold {
                    CompositionLocalProvider(LocalWearBackAction provides { navigationBackCalls++ }) {
                        MainMenuScreen(
                            onOpenArchive = {},
                            onOpenModelsAndAssistants = {},
                            onOpenSettings = {},
                            onOpenGlobalSearch = {},
                            onOpenTranslate = {},
                            balanceProviderName = provider.name,
                            balanceState = BalanceState.Amount("¥ 12.34", provider.name),
                            onRefreshBalance = {},
                            providers = listOf(provider),
                            selectedBalanceProviderId = provider.id,
                            onSelectBalanceProvider = {}
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("${provider.name} 余额").performClick()
        compose.onNodeWithText("选择供应商").assertIsDisplayed()
        compose.onAllNodes(hasContentDescription("返回")).onLast().performClick()
        compose.onNodeWithText("选择供应商").assertDoesNotExist()
        scrollToText("临时对话")
        compose.onNodeWithText("临时对话").assertIsDisplayed()
        compose.onNodeWithText("快速问答模式").assertDoesNotExist()
        assertEquals("The dialog back button must not pop the menu route", 0, navigationBackCalls)
    }

    private fun scrollToText(text: String) {
        compose.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText(text))
    }

    private fun scrollToEdge(description: String) {
        repeat(10) {
            val reachedEdge = compose.onAllNodes(hasContentDescription(description)).onLast().isDisplayed()
            compose.onAllNodes(hasScrollAction()).onLast().performTouchInput { swipeUp() }
            compose.waitForIdle()
            if (reachedEdge) return
        }
        compose.onAllNodes(hasContentDescription(description)).onLast().assertIsDisplayed()
    }

    private fun positionTextNearTop(text: String) {
        val offset = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y - 100f
        compose.onAllNodes(hasScrollAction()).onLast().performSemanticsAction(SemanticsActions.ScrollBy) {
            it(0f, offset)
        }
    }

    private fun goBack() {
        scrollToEdge("返回")
        compose.onAllNodes(hasContentDescription("返回")).onLast().performClick()
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "navigation-qa")
        directory.mkdirs()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
