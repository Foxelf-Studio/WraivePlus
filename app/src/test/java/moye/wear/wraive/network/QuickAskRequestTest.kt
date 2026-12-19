package moye.wear.wraive.network

import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import moye.wear.wraive.model.AssistantProfile
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.ModelConfig
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.model.ProviderProtocol
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Assert the final HTTP JSON after all custom-body overrides, without making a network request. */
class QuickAskRequestTest {
    private val gson = Gson()
    private val protocols = listOf(
        ProviderProtocol.OPENAI_CHAT,
        ProviderProtocol.OPENAI_RESPONSES,
        ProviderProtocol.ANTHROPIC
    )

    @Test
    fun titleOptionIsRestrictedToOfficialFirstRequestsAcrossAllThreeProtocols() {
        protocols.forEach { protocol ->
            val base = request(protocol, reasoning = false)
            val titled = capture(base.copy(generateTitle = true))
            assertEquals(parseJson("""{"enabled":true}"""), titled.get("title"))
            assertFalse(capture(base.copy(provider = base.provider.copy(
                customBody = mapOf("title" to mapOf("enabled" to true))))).has("title"))
            assertFalse(capture(base.copy(provider = base.provider.copy(
                baseUrl = "https://api.deepseek.com.example/v1"), generateTitle = true)).has("title"))
        }
    }

    @Test
    fun quickAskOverridesEnabledThinkingAndCustomToolPayloadsInEveryProtocol() {
        protocols.forEach { protocol ->
            val base = request(protocol, reasoning = true)
            val customTools = listOf(clientToolForWire(protocol)) + nativeTools(base)
            val result = capture(base.copy(
                forceDisableReasoning = true,
                // The first merge supplies contradictory fields and an extra client tool.
                provider = base.provider.copy(customBody = mapOf(
                    "thinking" to mapOf("type" to "enabled", "budget_tokens" to 4096),
                    "reasoning" to mapOf("effort" to "high", "summary" to "detailed"),
                    "reasoning_effort" to "high",
                    "effort" to "high",
                    "output_config" to mapOf("effort" to "high", "unrelated" to "keep"),
                    "tools" to customTools,
                    "tool_choice" to forcedClientChoice(protocol)
                )),
                // The assistant-level merge wins over provider fields, then Quick Ask
                // must win over BOTH. A nested merge must not leave budgets behind.
                assistant = base.assistant.copy(customBody = mapOf(
                    "thinking" to mapOf("type" to "enabled", "budget_tokens" to 8192),
                    "reasoning" to mapOf("effort" to "max"),
                    "tools" to customTools
                )),
                toolDefinitions = listOf(function()) + nativeTools(base)
            ))

            assertDisabled(protocol, result, exactObject = true)
            assertNativeOnly(result, listOf("deepseek_web_search", "deepseek_read_url"))
            assertFalse("A removed forced client tool must not remain selected ($protocol)", result.has("tool_choice"))
            assertFalse(result.has("reasoning_effort"))
            assertFalse(result.has("effort"))
            assertFalse(result.getAsJsonObject("output_config").has("effort"))
            assertEquals("keep", result.getAsJsonObject("output_config").string("unrelated"))
            assertTrue("The source assistant object must remain unchanged", base.assistant.reasoningEnabled)
        }
    }

    @Test
    fun anthropicOfficialBasePathUsesTheSameQuickAskAndNormalModePolicy() {
        listOf(
            "https://api.deepseek.com/anthropic",
            "https://api.deepseek.com/anthropic/",
            "https://api.deepseek.com/anthropic/v1",
            "https://api.deepseek.com/anthropic/v1/"
        ).forEach { url ->
            val base = request(ProviderProtocol.ANTHROPIC, reasoning = true).let {
                it.copy(provider = it.provider.copy(baseUrl = url))
            }
            val definitions = listOf(function()) + nativeTools(base)
            val quick = capture(base.copy(
                forceDisableReasoning = true,
                toolDefinitions = definitions,
                assistant = base.assistant.copy(customBody = mapOf(
                    "thinking" to mapOf("type" to "enabled", "budget_tokens" to 8192)
                ))
            ))
            assertDisabled(ProviderProtocol.ANTHROPIC, quick, exactObject = true)
            assertNativeOnly(quick, listOf("deepseek_web_search", "deepseek_read_url"))

            val normal = capture(base.copy(toolDefinitions = definitions))
            assertEquals("Normal thinking must retain client tools at $url", 3, tools(normal).size)
            assertEquals("calculator", clientName(tools(normal).first()))
        }
    }

    @Test
    fun ordinaryDisabledThinkingIsExplicitAndNativeSearchRemainsAvailable() {
        protocols.forEach { protocol ->
            listOf("deepseek-flash", "deepseek-v4-flash", "deepseek-v4-flash-vision-exp").forEach { model ->
                val base = request(protocol, reasoning = false).let { it.copy(model = it.model.copy(id = model)) }
                val result = capture(base.copy(toolDefinitions = listOf(function()) + nativeTools(base)))
                assertDisabled(protocol, result)
                assertNativeOnly(result, listOf("deepseek_web_search", "deepseek_read_url"))
            }
        }
    }

    @Test
    fun thinkingModeKeepsCorrectlyFormattedNativeAndClientTools() {
        protocols.forEach { protocol ->
            val base = request(protocol, reasoning = true)
            val result = capture(base.copy(toolDefinitions = listOf(function()) + nativeTools(base)))
            assertEquals("Thinking with native search supports client tools ($protocol)", 3, tools(result).size)
            assertEquals("calculator", clientName(tools(result).first()))
            assertEquals(listOf("deepseek_web_search", "deepseek_read_url"), tools(result).drop(1).map { it.string("type") })
        }
    }

    @Test
    fun filteringUsesFinalMergedModeRatherThanTheAssistantFlag() {
        protocols.forEach { protocol ->
            val base = request(protocol, reasoning = true)
            val disabled = capture(base.copy(
                assistant = base.assistant.copy(customBody = mode(protocol, enabled = false)),
                toolDefinitions = listOf(function()) + nativeTools(base)
            ))
            assertDisabled(protocol, disabled)
            assertNativeOnly(disabled, listOf("deepseek_web_search", "deepseek_read_url"))

            val enabled = capture(base.copy(
                assistant = base.assistant.copy(reasoningEnabled = false, customBody = mode(protocol, enabled = true)),
                toolDefinitions = listOf(function()) + nativeTools(base)
            ))
            assertEquals("A normal custom thinking override is still respected ($protocol)", 3, tools(enabled).size)
        }
    }

    @Test
    fun nullThinkingUsesDocumentedEffortFallbackToRejectMixedClientTools() {
        listOf(ProviderProtocol.OPENAI_CHAT, ProviderProtocol.ANTHROPIC).forEach { protocol ->
            val base = request(protocol, reasoning = true)
            val fallback: Map<String, Any?> = if (protocol == ProviderProtocol.OPENAI_CHAT) {
                mapOf("thinking" to null, "reasoning_effort" to "none")
            } else mapOf("thinking" to null, "output_config" to mapOf("effort" to "none"))
            val result = capture(base.copy(
                assistant = base.assistant.copy(customBody = fallback),
                toolDefinitions = listOf(function()) + nativeTools(base)
            ))
            assertTrue("The test must exercise absent/null-thinking fallback ($protocol)",
                !result.has("thinking") || result.get("thinking").isJsonNull)
            assertNativeOnly(result, listOf("deepseek_web_search", "deepseek_read_url"))
        }
    }

    @Test
    fun explicitThinkingTypeWinsOverContradictoryFallbackEffort() {
        listOf(ProviderProtocol.OPENAI_CHAT, ProviderProtocol.ANTHROPIC).forEach { protocol ->
            val base = request(protocol, reasoning = true)
            val fallback: Map<String, Any?> = if (protocol == ProviderProtocol.OPENAI_CHAT) {
                mapOf("reasoning_effort" to "none")
            } else mapOf("output_config" to mapOf("effort" to "none"))
            val result = capture(base.copy(
                assistant = base.assistant.copy(customBody = fallback),
                toolDefinitions = listOf(function()) + nativeTools(base)
            ))
            assertEquals("enabled", result.getAsJsonObject("thinking").string("type"))
            assertEquals("An explicit enabled type takes precedence over fallback effort ($protocol)", 3, tools(result).size)
        }
    }

    @Test
    fun readUrlWithoutNativeSearchCannotMixClientToolsEvenWithThinking() {
        protocols.forEach { protocol ->
            val base = request(protocol, reasoning = true)
            val readUrl = nativeTools(base).single { it.string("type") == "deepseek_read_url" }
            val result = capture(base.copy(toolDefinitions = listOf(function(), readUrl)))
            assertNativeOnly(result, listOf("deepseek_read_url"))
        }
    }

    @Test
    fun clientToolsWithoutNativeSearchAreRetainedWhenThinkingIsDisabled() {
        protocols.forEach { protocol ->
            val result = capture(request(protocol, reasoning = false).copy(toolDefinitions = listOf(function())))
            assertDisabled(protocol, result)
            assertEquals(1, tools(result).size)
            assertEquals("calculator", clientName(tools(result).single()))
        }
    }

    @Test
    fun thirdPartyProvidersDoNotReceiveOfficialDeepSeekFilteringOrForcedFields() {
        protocols.forEach { protocol ->
            val official = request(protocol, reasoning = true)
            val base = official.copy(
                provider = official.provider.copy(baseUrl = "https://api.deepseek.com.example/v1"),
                forceDisableReasoning = true,
                toolDefinitions = listOf(function()) + nativeTools(official)
            )
            val result = capture(base)
            assertEquals("A lookalike host must not activate official-only filtering ($protocol)", 3, tools(result).size)
            assertEquals("calculator", clientName(tools(result).first()))
            if (protocol == ProviderProtocol.OPENAI_RESPONSES) {
                assertTrue(result.getAsJsonObject("reasoning").string("effort") != "none")
            } else if (protocol == ProviderProtocol.ANTHROPIC) {
                assertEquals("enabled", result.getAsJsonObject("thinking").string("type"))
            } else {
                assertFalse("A third-party Chat endpoint must not receive DS thinking fields", result.has("thinking"))
            }
        }
    }

    @Test
    fun proStandardSearchTypesAreNotFilteredByTheFlashToolRule() {
        listOf(ProviderProtocol.OPENAI_RESPONSES, ProviderProtocol.ANTHROPIC).forEach { protocol ->
            val base = request(protocol, reasoning = false).let {
                it.copy(model = it.model.copy(id = "deepseek-v4-pro"))
            }
            val native = defaultDeepSeekTools(base.provider, base.model.id)
            assertEquals(1, native.size)
            val result = capture(base.copy(toolDefinitions = listOf(function()) + native))
            assertDisabled(protocol, result)
            assertEquals("The Flash-specific restriction must not spread to standard Pro search ($protocol)", 2, tools(result).size)
            assertEquals("calculator", clientName(tools(result).first()))
            assertEquals(native.single().string("type"), tools(result).last().string("type"))
        }
    }

    @Test
    fun automaticAndNoneToolChoicesRemainValidAfterClientFiltering() {
        protocols.forEach { protocol ->
            listOf("auto", "none").forEach { choice ->
                val base = request(protocol, reasoning = false)
                val result = capture(base.copy(
                    toolDefinitions = listOf(function()) + nativeTools(base),
                    assistant = base.assistant.copy(customBody = mapOf("tool_choice" to choice))
                ))
                assertNativeOnly(result, listOf("deepseek_web_search", "deepseek_read_url"))
                assertEquals(choice, result.string("tool_choice"))
            }
        }
    }

    private fun request(protocol: ProviderProtocol, reasoning: Boolean): CompletionRequest = CompletionRequest(
        provider = ProviderConfig(id = "deepseek", name = "DeepSeek fixture", protocol = protocol,
            baseUrl = "https://api.deepseek.com/v1"),
        model = ModelConfig(id = "deepseek-flash", providerId = "deepseek"),
        assistant = AssistantProfile(name = "Fixture", reasoningEnabled = reasoning, webSearchEnabled = true),
        systemPrompt = "",
        messages = listOf(ChatMessage(conversationId = "quick-ask-fixture", role = MessageRole.USER, content = "你好"))
    )

    private fun nativeTools(request: CompletionRequest) = defaultDeepSeekTools(request.provider, request.model.id)

    private fun function(): JsonObject = parseJson(
        """{"type":"function","function":{"name":"calculator","description":"Calculate locally","parameters":{"type":"object","properties":{"expression":{"type":"string"}}}}}"""
    ).asJsonObject

    private fun clientToolForWire(protocol: ProviderProtocol): JsonObject = when (protocol) {
        ProviderProtocol.OPENAI_CHAT -> function()
        ProviderProtocol.OPENAI_RESPONSES -> function().getAsJsonObject("function").deepCopy().apply {
            addProperty("type", "function")
        }
        else -> parseJson("""{"name":"calculator","input_schema":{"type":"object"}}""").asJsonObject
    }

    private fun forcedClientChoice(protocol: ProviderProtocol): Map<String, Any> = when (protocol) {
        ProviderProtocol.ANTHROPIC -> mapOf("type" to "tool", "name" to "calculator")
        ProviderProtocol.OPENAI_RESPONSES -> mapOf("type" to "function", "name" to "calculator")
        else -> mapOf("type" to "function", "function" to mapOf("name" to "calculator"))
    }

    private fun mode(protocol: ProviderProtocol, enabled: Boolean): Map<String, Any> =
        if (protocol == ProviderProtocol.OPENAI_RESPONSES) {
            mapOf("reasoning" to mapOf("effort" to if (enabled) "high" else "none"))
        } else mapOf("thinking" to mapOf("type" to if (enabled) "enabled" else "disabled"))

    private fun assertDisabled(protocol: ProviderProtocol, payload: JsonObject, exactObject: Boolean = false) {
        if (protocol == ProviderProtocol.OPENAI_RESPONSES) {
            assertEquals("Explicit Responses disabled request ($protocol)", "none", payload.getAsJsonObject("reasoning").string("effort"))
            if (exactObject) assertEquals(parseJson("""{"effort":"none"}"""), payload.getAsJsonObject("reasoning"))
        } else {
            assertEquals("Explicit thinking disabled request ($protocol)", "disabled", payload.getAsJsonObject("thinking").string("type"))
            if (exactObject) assertEquals(parseJson("""{"type":"disabled"}"""), payload.getAsJsonObject("thinking"))
        }
    }

    private fun tools(payload: JsonObject): List<JsonObject> = payload.getAsJsonArray("tools").map { it.asJsonObject }

    private fun assertNativeOnly(payload: JsonObject, expected: List<String>) {
        assertEquals("Native web tools must remain usable without any client tool", expected, tools(payload).map { it.string("type") })
        assertTrue(tools(payload).all { !it.has("function") && !it.has("input_schema") })
    }

    private fun clientName(tool: JsonObject): String? = tool.objectOrNull("function")?.string("name") ?: tool.string("name")

    private fun capture(request: CompletionRequest): JsonObject = runBlocking {
        var captured: JsonObject? = null
        var callCount = 0
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            callCount++
            val buffer = Buffer()
            requireNotNull(chain.request().body).writeTo(buffer)
            captured = parseJson(buffer.readUtf8()).asJsonObject
            val payload = requireNotNull(captured)
            val wireTools = payload.arrayOrNull("tools")?.mapNotNull { it.objectOrNull() }.orEmpty()
            val hasNative = wireTools.any { it.string("type") in listOf("deepseek_web_search", "deepseek_read_url") }
            val hasSearch = wireTools.any { it.string("type") == "deepseek_web_search" }
            val hasClient = wireTools.any { it.string("type") !in listOf("deepseek_web_search", "deepseek_read_url") }
            val enabled = when (request.provider.protocol) {
                ProviderProtocol.OPENAI_RESPONSES -> payload.objectOrNull("reasoning")?.string("effort") != "none"
                ProviderProtocol.ANTHROPIC -> payload.objectOrNull("thinking")?.string("type")?.let { it != "disabled" }
                    ?: (payload.objectOrNull("output_config")?.string("effort") != "none")
                else -> payload.objectOrNull("thinking")?.string("type")?.let { it != "disabled" }
                    ?: (payload.string("reasoning_effort") != "none")
            }
            if (request.provider.isOfficialDeepSeek() && hasNative && hasClient && !(enabled && hasSearch)) {
                // Model the rejection from the screenshot instead of accepting an
                // invalid tool combination merely because the request serialized.
                return@addInterceptor Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(400).message("Bad Request").body(
                        """{"error":{"message":"tools: client tools can only be used together with deepseek_web_search in thinking mode","type":"invalid_request_error"}}""".toResponseBody()
                    ).build()
            }
            val terminal = when (request.provider.protocol) {
                ProviderProtocol.OPENAI_CHAT -> """{"choices":[{"delta":{"content":"完成"},"finish_reason":"stop"}]}"""
                ProviderProtocol.OPENAI_RESPONSES -> """{"type":"response.completed","response":{"output":[],"usage":null}}"""
                else -> """{"type":"message_stop"}"""
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body("data: $terminal\n\n".toResponseBody()).build()
        }.build()
        val client: ProviderClient = if (request.provider.protocol == ProviderProtocol.ANTHROPIC) {
            AnthropicClient(http, gson)
        } else OpenAiClient(http, gson)
        client.stream(request).toList()
        assertEquals("The interceptor must capture exactly one request without external I/O", 1, callCount)
        requireNotNull(captured)
    }
}
