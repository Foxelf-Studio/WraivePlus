package moye.wear.wraive.network

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.model.ProviderProtocol
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

// Both official bases use the same host: https://api.deepseek.com (OpenAI)
// and https://api.deepseek.com/anthropic (Anthropic). Paths such as /v1 must
// not change provider identity, and a lookalike or proxy host must not match.
internal fun ProviderConfig.isOfficialDeepSeek(): Boolean =
    baseUrl.toHttpUrlOrNull()?.host == "api.deepseek.com"

// https://api-docs.deepseek.com/guides/web_tools/
internal fun defaultDeepSeekTools(provider: ProviderConfig, modelId: String): List<JsonObject> {
    if (!provider.isOfficialDeepSeek() || provider.protocol == ProviderProtocol.GOOGLE) return emptyList()
    val types = when (modelId) {
        "deepseek-flash", "deepseek-v4-flash", "deepseek-v4-flash-vision-exp" ->
            listOf("deepseek_web_search", "deepseek_read_url")
        "deepseek-v4-pro" -> when (provider.protocol) {
            ProviderProtocol.OPENAI_RESPONSES -> listOf("web_search")
            ProviderProtocol.ANTHROPIC -> listOf("web_search_20250305")
            else -> emptyList()
        }
        else -> emptyList()
    }
    return types.map { type ->
        JsonObject().apply {
            addProperty("type", type)
            if (provider.protocol == ProviderProtocol.ANTHROPIC) {
                addProperty("name", if (type == "web_search_20250305") "web_search" else type)
            }
        }
    }
}

/** Apply after customBody so Quick Ask cannot be switched back to thinking. */
internal fun JsonObject.applyDeepSeekRequestPolicy(request: CompletionRequest) {
    if (!request.provider.isOfficialDeepSeek()) return
    // Title generation shares the first completion. Apply after custom fields
    // so disabled auto-titles and subsequent tool rounds cannot opt back in.
    if (request.generateTitle) {
        add("title", JsonObject().apply { addProperty("enabled", true) })
    } else remove("title")
    if (request.forceDisableReasoning) {
        // Replace rather than merge, so custom budgets cannot survive Quick Ask.
        remove("thinking")
        remove("reasoning")
        remove("reasoning_effort")
        remove("effort")
        objectOrNull("output_config")?.remove("effort")
        if (request.provider.protocol == ProviderProtocol.OPENAI_RESPONSES) {
            add("reasoning", JsonObject().apply { addProperty("effort", "none") })
        } else {
            add("thinking", JsonObject().apply { addProperty("type", "disabled") })
        }
    }

    // Native search works without thinking, but cannot be combined with client
    // functions in that mode. Keep search, rather than silently enabling thinking.
    val tools = arrayOrNull("tools") ?: return
    val nativeTypes = setOf("deepseek_web_search", "deepseek_read_url")
    if (tools.none { it.objectOrNull()?.string("type") in nativeTypes }) return
    val thinking = when (request.provider.protocol) {
        ProviderProtocol.OPENAI_RESPONSES ->
            objectOrNull("reasoning")?.string("effort") != "none"
        ProviderProtocol.ANTHROPIC -> {
            val type = objectOrNull("thinking")?.string("type")
            if (type != null) type != "disabled"
            else objectOrNull("output_config")?.string("effort") != "none"
        }
        ProviderProtocol.OPENAI_CHAT -> {
            val type = objectOrNull("thinking")?.string("type")
            if (type != null) type != "disabled"
            else string("reasoning_effort") != "none"
        }
        ProviderProtocol.GOOGLE -> true
    }
    val hasSearch = tools.any { it.objectOrNull()?.string("type") == "deepseek_web_search" }
    if (thinking && hasSearch) return

    val retained = JsonArray()
    tools.filter { it.objectOrNull()?.string("type") in nativeTypes }.forEach(retained::add)
    add("tools", retained)
    // A forced client tool choice is no longer valid once that tool was removed.
    val choice = get("tool_choice")
    if (choice?.isJsonObject == true) {
        val type = choice.asJsonObject.string("type")
        if (type != "none" && type != "auto") remove("tool_choice")
    } else if (choice?.isJsonPrimitive == true && choice.asString !in listOf("none", "auto")) {
        remove("tool_choice")
    }
}

internal fun CompletionRequest.savedProviderContent(message: ChatMessage): JsonElement? {
    val content = message.providerContent ?: return null
    if (!provider.isOfficialDeepSeek() || message.providerId != provider.id ||
        content.protocol != provider.protocol.name
    ) return null
    return parseJson(content.json)
}
