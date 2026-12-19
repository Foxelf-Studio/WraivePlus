package moye.wear.wraive.chat

import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moye.wear.wraive.WraiveApplication
import moye.wear.wraive.data.PreferencesStore
import moye.wear.wraive.model.AssistantProfile
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.MessageStatus
import moye.wear.wraive.model.ModelConfig
import moye.wear.wraive.model.ModelRef
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.model.ProviderProtocol
import moye.wear.wraive.network.AiGateway
import moye.wear.wraive.network.McpClient
import moye.wear.wraive.network.SearchClient
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ToolConversationTest {
    @Test
    fun officialFirstReplySavesTitleAndLaterRepliesPreserveIt() = runBlocking {
        val sent = mutableListOf<Boolean>()
        withEngine(reply = { payload ->
            sent += payload.getAsJsonObject("title")?.get("enabled")?.asBoolean == true
            """{"choices":[{"delta":{"content":"正文"},"finish_reason":null}]}""" +
                "\n\ndata: " + """{"choices":[{"delta":{"title":"天气查询"},"finish_reason":"stop"}]}"""
        }, autoTitle = true, temporary = false) { engine, conversation ->
            val graph = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as WraiveApplication).graph
            fun saved() = graph.repository.conversations.value.single { it.id == conversation.id }
            engine.send(conversation, "明天会下雨吗？").join()
            assertEquals("天气查询", saved().title)
            assertEquals("正文", engine.observeMessages(conversation.id).first().last().content)
            engine.send(saved(), "后天呢？").join()
            assertEquals("天气查询", saved().title)
            assertEquals(listOf(true, false), sent)
        }
    }

    @Test
    fun customBaseKeepsLocalTitleAndIgnoresRemoteMetadata() = runBlocking {
        withEngine(reply = { payload ->
            assertFalse(payload.has("title"))
            """{"choices":[{"delta":{"content":"正文","title":"外部标题"},"finish_reason":"stop"}]}"""
        }, autoTitle = true, temporary = false, baseUrl = "https://example.invalid/v1") { engine, conversation ->
            engine.send(conversation, "本地标题\n其他内容").join()
            val graph = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as WraiveApplication).graph
            assertEquals("本地标题", graph.repository.conversations.value.single { it.id == conversation.id }.title)
        }
    }

    @Test
    fun manualRenameWhileStreamingWinsOverDeepSeekTitle() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        withEngine(reply = {
            started.complete(Unit)
            check(release.await(10, TimeUnit.SECONDS))
            """{"choices":[{"delta":{"title":"自动标题","content":"正文"},"finish_reason":"stop"}]}"""
        }, autoTitle = true, temporary = false) { engine, conversation ->
            val graph = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as WraiveApplication).graph
            val job = engine.send(conversation, "提问")
            try {
                withTimeout(10_000) { started.await() }
                graph.repository.upsertConversation(conversation.copy(title = "我的标题"))
            } finally {
                release.countDown()
            }
            job.join()
            assertEquals("我的标题", graph.repository.conversations.value.single { it.id == conversation.id }.title)
        }
    }

    @Test
    fun missingTitleFallsBackAndDisabledSettingLeavesTheNameAlone() = runBlocking {
        for (enabled in listOf(true, false)) {
            withEngine(reply = { payload ->
                assertEquals(enabled, payload.has("title"))
                """{"choices":[{"delta":{"content":"完成"},"finish_reason":"stop"}]}"""
            }, autoTitle = enabled, temporary = false) { engine, conversation ->
                engine.send(conversation, "首条消息\n后续内容").join()
                val graph = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as WraiveApplication).graph
                val saved = graph.repository.conversations.value.single { it.id == conversation.id }
                assertEquals(if (enabled) "首条消息" else "新对话", saved.title)
            }
        }
    }

    @Test
    fun continuesThroughSixToolRoundsAndOffersOfficialTools() = runBlocking {
        val requests = AtomicInteger()
        withEngine({ payload ->
            val tools = payload.getAsJsonArray("tools").map { it.asJsonObject.get("type").asString }
            assertTrue(tools.contains("deepseek_web_search"))
            assertTrue(tools.contains("deepseek_read_url"))
            val round = requests.incrementAndGet()
            if (round <= 6) toolReply(round) else
                """{"choices":[{"delta":{"content":"完成"},"finish_reason":"stop"}]}"""
        }) { engine, conversation ->
            withTimeout(30_000) { engine.send(conversation, "计算").join() }
            val messages = engine.observeMessages(conversation.id).first()
            assertEquals(7, requests.get())
            assertEquals(6, messages.count { it.role == MessageRole.TOOL })
            assertEquals("完成", messages.last().content)
            assertEquals(MessageStatus.COMPLETE, messages.last().status)
            assertFalse(conversation.id in engine.generatingConversationIds.value)
        }
    }

    @Test
    fun cancellationStopsFurtherToolRounds() = runBlocking {
        val requests = AtomicInteger()
        val reachedFifth = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        withEngine({ _ ->
            val round = requests.incrementAndGet()
            if (round == 5) {
                reachedFifth.complete(Unit)
                check(release.await(15, TimeUnit.SECONDS))
            }
            toolReply(round)
        }) { engine, conversation ->
            val job = engine.send(conversation, "计算")
            try {
                withTimeout(30_000) { reachedFifth.await() }
                engine.cancel(conversation.id)
            } finally {
                release.countDown()
            }
            withTimeout(10_000) { job.join() }
            assertTrue(job.isCancelled)
            assertEquals(5, requests.get())
            assertFalse(conversation.id in engine.generatingConversationIds.value)
        }
    }

    @Test
    fun quickAskOverridesCustomThinkingAndKeepsNativeSearchWithoutClientTools() = runBlocking {
        var captured = JsonObject()
        withEngine(
            reply = { payload ->
                captured = payload.deepCopy()
                """{"choices":[{"delta":{"content":"快速回答"},"finish_reason":"stop"}]}"""
            },
            quickAsk = true,
            providerCustomBody = mapOf(
                "thinking" to mapOf("type" to "enabled", "budget_tokens" to 4096),
                "reasoning_effort" to "high"
            ),
            assistantCustomBody = mapOf(
                "thinking" to mapOf("type" to "enabled", "budget_tokens" to 8192)
            )
        ) { engine, conversation ->
            assertTrue(conversation.quickAsk)
            withTimeout(30_000) { engine.send(conversation, "你好").join() }
            assertEquals(
                JsonParser.parseString("""{"type":"disabled"}"""),
                captured.getAsJsonObject("thinking")
            )
            assertFalse(captured.has("reasoning_effort"))
            assertEquals(
                listOf("deepseek_web_search", "deepseek_read_url"),
                captured.getAsJsonArray("tools").map { it.asJsonObject.get("type").asString }
            )
            val messages = engine.observeMessages(conversation.id).first()
            assertEquals("快速回答", messages.last().content)
            assertEquals(MessageStatus.COMPLETE, messages.last().status)
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val repository = (context.applicationContext as WraiveApplication).graph.repository
            val configured = repository.assistants.value.single { it.id == conversation.assistantId }
            assertTrue("Quick Ask must not change the saved assistant's thinking setting", configured.reasoningEnabled)
            assertTrue("The saved web-search setting must remain enabled", configured.webSearchEnabled)
        }
    }

    private suspend fun withEngine(
        reply: (JsonObject) -> String,
        quickAsk: Boolean = false,
        autoTitle: Boolean = false,
        temporary: Boolean = true,
        baseUrl: String = "https://api.deepseek.com",
        providerCustomBody: Map<String, Any?> = emptyMap(),
        assistantCustomBody: Map<String, Any?> = emptyMap(),
        verify: suspend (ChatEngine, Conversation) -> Unit
    ) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = (context.applicationContext as WraiveApplication).graph.repository
        withTimeout(10_000) { repository.assistants.first { it.isNotEmpty() } }
        val gson = Gson()
        val preferences = PreferencesStore(context, gson)
        val originalPreferences = preferences.preferences.value
        preferences.update { it.copy(backgroundGeneration = false, autoTitle = autoTitle, contextCompressionEnabled = false) }
        val provider = ProviderConfig(name = "Test DeepSeek", protocol = ProviderProtocol.OPENAI_CHAT,
            baseUrl = baseUrl, apiKey = "test-key", customBody = providerCustomBody)
        val model = ModelConfig(id = "deepseek-flash", providerId = provider.id)
        // Client tool rounds mixed with native search require thinking in normal mode.
        // Quick Ask deliberately overrides this saved setting for that conversation only.
        val assistant = AssistantProfile(name = "Tool test", model = ModelRef(provider.id, model.id),
            memoryEnabled = false, reasoningEnabled = true, webSearchEnabled = true,
            customBody = assistantCustomBody)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val buffer = Buffer()
            chain.request().body!!.writeTo(buffer)
            val data = reply(JsonParser.parseString(buffer.readUtf8()).asJsonObject)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("data: $data\n\ndata: [DONE]\n\n".toResponseBody()).build()
        }.build()
        val engine = ChatEngine(context, repository, preferences, AiGateway(http, gson, context),
            ToolRuntime(repository, SearchClient(http, gson), McpClient(http, gson), http, gson))
        var conversation: Conversation? = null
        try {
            repository.upsertProvider(provider)
            repository.upsertModel(model)
            repository.upsertAssistant(assistant)
            conversation = engine.createConversation(assistant.id, temporary = temporary, quickAsk = quickAsk)
            verify(engine, conversation)
        } finally {
            conversation?.let {
                engine.discardTemporary(it.id)
                repository.deleteConversation(it.id)
            }
            repository.deleteAssistant(assistant.id)
            repository.deleteProvider(provider.id)
            preferences.replace(originalPreferences)
        }
    }

    private fun toolReply(round: Int): String =
        """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call$round","type":"function","function":{"name":"calculator","arguments":"{\"expression\":\"1+1\"}"}}]},"finish_reason":"tool_calls"}]}"""
}
