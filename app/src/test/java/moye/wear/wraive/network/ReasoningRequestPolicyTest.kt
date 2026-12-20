package moye.wear.wraive.network

import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import moye.wear.wraive.model.AssistantProfile
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.ModelConfig
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.model.ProviderProtocol
import moye.wear.wraive.model.ReasoningEffort
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Check the JSON received over HTTP, after provider and assistant custom-body merges. */
class ReasoningRequestPolicyTest {
    private val gson = Gson()
    private val cases = listOf(
        ProviderProtocol.OPENAI_CHAT to "gpt-5",
        ProviderProtocol.OPENAI_RESPONSES to "gpt-5",
        ProviderProtocol.ANTHROPIC to "claude-sonnet-4-20250514",
        ProviderProtocol.ANTHROPIC to "claude-opus-4.7",
        ProviderProtocol.GOOGLE to "gemini-2.5-flash",
        ProviderProtocol.GOOGLE to "gemini-3-flash-preview"
    )

    @Test
    fun oldConversationJsonInheritsReasoningAndExplicitFalseSurvivesRoundTrip() {
        listOf(
            """{"id":"old-chat","title":"Old chat","assistantId":"assistant","summary":"","lastMessagePreview":"","quickAsk":true}""",
            """{"a":"old-chat","b":"Old chat","c":"assistant","i":"","j":"","k":true}"""
        ).forEach { json ->
            val legacy = gson.fromJson(json, Conversation::class.java)
            assertNull(legacy.reasoningOverride)
            assertTrue(legacy.quickAsk)
            val disabled = legacy.copy(reasoningOverride = false)
            val encoded = gson.toJson(disabled)
            assertEquals(false, parseJson(encoded).asJsonObject.get("reasoningOverride").asBoolean)
            val decoded = gson.fromJson(encoded, Conversation::class.java)
            assertEquals(false, decoded.reasoningOverride)
            assertNull(decoded.reasoningEffortOverride)
            assertTrue(decoded.quickAsk)
            assertEquals("old-chat", decoded.id)
            val withEffort = decoded.copy(reasoningEffortOverride = moye.wear.wraive.model.ReasoningEffort.XHIGH)
            val effortDecoded = gson.fromJson(gson.toJson(withEffort), Conversation::class.java)
            assertEquals(moye.wear.wraive.model.ReasoningEffort.XHIGH, effortDecoded.reasoningEffortOverride)
        }
    }

    @Test
    fun explicitModeCanSwitchOnOffOnInTheSameConversationAcrossProtocols() = runBlocking {
        cases.forEach { (protocol, model) ->
            MockWebServer().use { server ->
                server.start()
                val http = httpClient()
                val client = client(protocol, http)
                var base = request(protocol, model, server.url("/v1").toString())
                listOf(true, false, true).forEach { enabled ->
                    server.enqueue(response(protocol))
                    val outgoing = base.copy(
                        reasoningOverride = enabled,
                        provider = base.provider.copy(customBody = conflictingBody(!enabled)),
                        assistant = base.assistant.copy(
                            reasoningEnabled = !enabled,
                            customBody = conflictingBody(!enabled)
                        )
                    )
                    client.stream(outgoing).toList()
                    val received = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
                    assertEquals("POST", received.method)
                    assertTrue(received.path.orEmpty().startsWith(endpoint(protocol, model)))
                    val payload = parseJson(received.body.readUtf8()).asJsonObject
                    assertMode(protocol, model, enabled, payload)
                    assertEquals("keep", payload.getAsJsonObject("output_config").string("unrelated"))
                    assertEquals(0.25, payload.getAsJsonObject("generationConfig").get("temperature").asDouble, 0.0)
                    assertFalse(payload.has("effort"))
                    assertFalse(payload.has("thinkingConfig"))
                    assertFalse("Custom reasoning summary must be replaced", payload.objectOrNull("reasoning")?.has("summary") == true)
                    val wireMessages = when (protocol) {
                        ProviderProtocol.OPENAI_CHAT, ProviderProtocol.ANTHROPIC -> payload.getAsJsonArray("messages")
                        ProviderProtocol.OPENAI_RESPONSES -> payload.getAsJsonArray("input")
                        ProviderProtocol.GOOGLE -> payload.getAsJsonArray("contents")
                    }
                    assertEquals(base.messages.size, wireMessages.size())
                    base = base.copy(messages = base.messages + listOf(
                        ChatMessage(conversationId = "same-chat", role = MessageRole.ASSISTANT, content = "answer"),
                        ChatMessage(conversationId = "same-chat", role = MessageRole.USER, content = "continue")
                    ))
                }
                assertEquals(3, server.requestCount)
            }
        }
    }

    @Test
    fun nullOverridePreservesCustomReasoningFieldsAndAssistantPrecedence() = runBlocking {
        cases.forEach { (protocol, model) ->
            listOf(false, true).forEach { assistantEnabled ->
                MockWebServer().use { server ->
                    server.start()
                    server.enqueue(response(protocol))
                    val base = request(protocol, model, server.url("/v1").toString())
                    val custom = conflictingBody(!assistantEnabled)
                    client(protocol, httpClient()).stream(base.copy(
                        provider = base.provider.copy(customBody = conflictingBody(assistantEnabled)),
                        assistant = base.assistant.copy(reasoningEnabled = assistantEnabled, customBody = custom)
                    )).toList()
                    val payload = parseJson(requireNotNull(server.takeRequest(5, TimeUnit.SECONDS)).body.readUtf8()).asJsonObject
                    custom.forEach { (name, value) ->
                        val expected = gson.toJsonTree(value)
                        val actual = payload.get(name)
                        if (name == "generationConfig") {
                            // Existing Google generation settings are merged before custom fields.
                            assertEquals(expected.asJsonObject.get("temperature"), actual.asJsonObject.get("temperature"))
                            val expectedThinking = expected.asJsonObject.getAsJsonObject("thinkingConfig")
                            expectedThinking.entrySet().forEach { (key, field) ->
                                assertEquals("$protocol/$model/$name.$key", field, actual.asJsonObject.getAsJsonObject("thinkingConfig").get(key))
                            }
                        } else assertEquals("$protocol/$model/$name", expected, actual)
                    }
                }
            }
        }
    }

    @Test
    fun nullOverrideExplicitlyDisablesReasoningWhenAssistantReasoningIsOff() = runBlocking {
        cases.forEach { (protocol, model) ->
            MockWebServer().use { server ->
                server.start()
                val base = request(protocol, model, server.url("/v1").toString())
                val client = client(protocol, httpClient())
                listOf(false, true).forEach { enabled ->
                    server.enqueue(response(protocol))
                    client.stream(base.copy(assistant = base.assistant.copy(reasoningEnabled = enabled))).toList()
                    val payload = parseJson(requireNotNull(server.takeRequest(5, TimeUnit.SECONDS)).body.readUtf8()).asJsonObject
                    if (!enabled) when (protocol) {
                        ProviderProtocol.OPENAI_CHAT -> {
                            assertEquals("none", payload.string("reasoning_effort"))
                            assertFalse(payload.has("thinking"))
                            assertFalse(payload.has("reasoning"))
                        }
                        ProviderProtocol.OPENAI_RESPONSES -> {
                            assertEquals(parseJson("""{"effort":"none"}"""), payload.get("reasoning"))
                            assertFalse(payload.has("thinking"))
                            assertFalse(payload.has("reasoning_effort"))
                        }
                        ProviderProtocol.ANTHROPIC -> {
                            assertEquals(parseJson("""{"type":"disabled"}"""), payload.get("thinking"))
                            assertFalse(payload.has("reasoning"))
                            assertFalse(payload.has("reasoning_effort"))
                        }
                        ProviderProtocol.GOOGLE -> {
                            val thinking = payload.getAsJsonObject("generationConfig").getAsJsonObject("thinkingConfig")
                            assertEquals(false, thinking.get("includeThoughts").asBoolean)
                            if (model.contains("gemini-3")) {
                                assertEquals("MINIMAL", thinking.string("thinkingLevel"))
                                assertFalse(thinking.has("thinkingBudget"))
                            } else {
                                assertEquals(0, thinking.int("thinkingBudget"))
                                assertFalse(thinking.has("thinkingLevel"))
                            }
                        }
                    } else when (protocol) {
                        ProviderProtocol.OPENAI_CHAT -> assertEquals("high", payload.string("reasoning_effort"))
                        ProviderProtocol.OPENAI_RESPONSES -> assertEquals("high", payload.getAsJsonObject("reasoning").string("effort"))
                        ProviderProtocol.ANTHROPIC -> assertEquals("enabled", payload.getAsJsonObject("thinking").string("type"))
                        ProviderProtocol.GOOGLE -> assertTrue(payload.getAsJsonObject("generationConfig").has("thinkingConfig"))
                    }
                }
            }
        }
    }

    @Test
    fun officialDeepSeekSwitchesNativeAndClientToolsWithExplicitMode() = runBlocking {
        listOf(ProviderProtocol.OPENAI_CHAT, ProviderProtocol.OPENAI_RESPONSES, ProviderProtocol.ANTHROPIC).forEach { protocol ->
            MockWebServer().use { server ->
                server.start()
                val base = request(protocol, "deepseek-flash", "https://api.deepseek.com/v1")
                val tools = listOf(parseJson("""{"type":"function","function":{"name":"calculator","parameters":{"type":"object"}}}""").asJsonObject) +
                    defaultDeepSeekTools(base.provider, base.model.id)
                val http = httpClient().newBuilder().addInterceptor { chain ->
                    // Keep official provider identity for policy; route the HTTP call to the fixture.
                    chain.proceed(chain.request().newBuilder().url(server.url(chain.request().url.encodedPath)).build())
                }.build()
                val client = client(protocol, http)
                listOf(true, false, true).forEach { enabled ->
                    server.enqueue(response(protocol))
                    client.stream(base.copy(
                        reasoningOverride = enabled,
                        toolDefinitions = tools,
                        assistant = base.assistant.copy(customBody = conflictingBody(!enabled))
                    )).toList()
                    val payload = parseJson(requireNotNull(server.takeRequest(5, TimeUnit.SECONDS)).body.readUtf8()).asJsonObject
                    if (protocol == ProviderProtocol.OPENAI_RESPONSES) {
                        assertEquals(if (enabled) "high" else "none", payload.getAsJsonObject("reasoning").string("effort"))
                    } else assertEquals(if (enabled) "enabled" else "disabled", payload.getAsJsonObject("thinking").string("type"))
                    assertEquals(if (enabled) 3 else 2, payload.getAsJsonArray("tools").size())
                    assertEquals(listOf("deepseek_web_search", "deepseek_read_url"),
                        payload.getAsJsonArray("tools").toList().takeLast(2).map { it.asJsonObject.string("type") })
                }
            }
        }
    }

    @Test
    fun legacyOfficialQuickAskStillWinsOverExplicitOn() = runBlocking {
        listOf(ProviderProtocol.OPENAI_CHAT, ProviderProtocol.OPENAI_RESPONSES, ProviderProtocol.ANTHROPIC).forEach { protocol ->
            MockWebServer().use { server ->
                server.start()
                server.enqueue(response(protocol))
                val base = request(protocol, "deepseek-flash", "https://api.deepseek.com/v1")
                val http = httpClient().newBuilder().addInterceptor { chain ->
                    chain.proceed(chain.request().newBuilder().url(server.url(chain.request().url.encodedPath)).build())
                }.build()
                client(protocol, http).stream(base.copy(forceDisableReasoning = true, reasoningOverride = true)).toList()
                val payload = parseJson(requireNotNull(server.takeRequest(5, TimeUnit.SECONDS)).body.readUtf8()).asJsonObject
                if (protocol == ProviderProtocol.OPENAI_RESPONSES) {
                    assertEquals(parseJson("""{"effort":"none"}"""), payload.get("reasoning"))
                } else assertEquals(parseJson("""{"type":"disabled"}"""), payload.get("thinking"))
                assertFalse(payload.has("reasoning_effort"))
            }
        }
    }

    private fun assertMode(protocol: ProviderProtocol, model: String, enabled: Boolean, payload: JsonObject) {
        when (protocol) {
            ProviderProtocol.OPENAI_CHAT -> {
                assertEquals(if (enabled) "high" else "none", payload.string("reasoning_effort"))
                assertFalse(payload.has("thinking"))
                assertFalse(payload.has("reasoning"))
            }
            ProviderProtocol.OPENAI_RESPONSES -> {
                assertEquals(parseJson(if (enabled) """{"effort":"high"}""" else """{"effort":"none"}"""), payload.get("reasoning"))
                assertFalse(payload.has("thinking"))
                assertFalse(payload.has("reasoning_effort"))
            }
            ProviderProtocol.ANTHROPIC -> {
                val thinking = payload.getAsJsonObject("thinking")
                assertEquals(when {
                    !enabled -> "disabled"
                    model.contains("4.7") -> "adaptive"
                    else -> "enabled"
                }, thinking.string("type"))
                if (enabled && !model.contains("4.7")) assertEquals(8192, thinking.int("budget_tokens"))
                else assertFalse(thinking.has("budget_tokens"))
                if (enabled && model.contains("4.7")) assertEquals("high", payload.getAsJsonObject("output_config").string("effort"))
                else assertFalse(payload.getAsJsonObject("output_config").has("effort"))
                assertFalse(payload.has("reasoning"))
                assertFalse(payload.has("reasoning_effort"))
            }
            ProviderProtocol.GOOGLE -> {
                val thinking = payload.getAsJsonObject("generationConfig").getAsJsonObject("thinkingConfig")
                assertEquals(enabled, thinking.get("includeThoughts").asBoolean)
                if (model.contains("gemini-3")) {
                    assertEquals(if (enabled) "HIGH" else "MINIMAL", thinking.string("thinkingLevel"))
                    assertFalse(thinking.has("thinkingBudget"))
                } else {
                    assertEquals(if (enabled) 8192 else 0, thinking.int("thinkingBudget"))
                    assertFalse(thinking.has("thinkingLevel"))
                }
                assertFalse(payload.has("thinking"))
                assertFalse(payload.has("reasoning"))
                assertFalse(payload.has("reasoning_effort"))
            }
        }
        if (protocol != ProviderProtocol.GOOGLE) {
            assertFalse(payload.getAsJsonObject("generationConfig").has("thinkingConfig"))
        }
        if (protocol != ProviderProtocol.ANTHROPIC) assertFalse(payload.getAsJsonObject("output_config").has("effort"))
    }

    private fun request(protocol: ProviderProtocol, model: String, baseUrl: String) = CompletionRequest(
        provider = ProviderConfig(id = "provider", name = "Fixture", protocol = protocol, baseUrl = baseUrl),
        model = ModelConfig(id = model, providerId = "provider"),
        assistant = AssistantProfile(name = "Fixture", reasoningEffort = ReasoningEffort.HIGH),
        systemPrompt = "",
        messages = listOf(ChatMessage(conversationId = "same-chat", role = MessageRole.USER, content = "question"))
    )

    private fun conflictingBody(enabled: Boolean): Map<String, Any?> = mapOf(
        "thinking" to mapOf("type" to if (enabled) "enabled" else "disabled", "budget_tokens" to 123),
        "reasoning" to mapOf("effort" to if (enabled) "low" else "none", "summary" to "detailed"),
        "reasoning_effort" to if (enabled) "low" else "none",
        "effort" to if (enabled) "low" else "none",
        "thinkingConfig" to mapOf("includeThoughts" to enabled, "thinkingBudget" to 123),
        "generationConfig" to mapOf("temperature" to 0.25, "thinkingConfig" to mapOf(
            "includeThoughts" to enabled, "thinkingBudget" to 123, "thinkingLevel" to "LOW"
        )),
        "output_config" to mapOf("effort" to if (enabled) "low" else "none", "unrelated" to "keep")
    )

    private fun httpClient() = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()

    private fun client(protocol: ProviderProtocol, http: OkHttpClient): ProviderClient = when (protocol) {
        ProviderProtocol.ANTHROPIC -> AnthropicClient(http, gson)
        ProviderProtocol.GOOGLE -> GoogleClient(http, gson)
        else -> OpenAiClient(http, gson)
    }

    private fun endpoint(protocol: ProviderProtocol, model: String): String = when (protocol) {
        ProviderProtocol.OPENAI_CHAT -> "/v1/chat/completions"
        ProviderProtocol.OPENAI_RESPONSES -> "/v1/responses"
        ProviderProtocol.ANTHROPIC -> "/v1/messages"
        ProviderProtocol.GOOGLE -> "/v1/models/$model:streamGenerateContent"
    }

    private fun response(protocol: ProviderProtocol): MockResponse {
        val terminal = when (protocol) {
            ProviderProtocol.OPENAI_CHAT -> """{"choices":[{"delta":{"content":"answer"},"finish_reason":"stop"}]}"""
            ProviderProtocol.OPENAI_RESPONSES -> """{"type":"response.completed","response":{"output":[]}}"""
            ProviderProtocol.ANTHROPIC -> """{"type":"message_stop"}"""
            ProviderProtocol.GOOGLE -> """{"candidates":[{"content":{"parts":[{"text":"answer"}]}}]}"""
        }
        return MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: $terminal\n\n")
    }
}
