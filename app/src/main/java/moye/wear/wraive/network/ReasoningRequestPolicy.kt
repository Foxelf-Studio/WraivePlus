package moye.wear.wraive.network

import com.google.gson.JsonObject
import moye.wear.wraive.model.ProviderProtocol

/** Apply after customBody; null keeps the historical assistant/custom-body precedence. */
internal fun JsonObject.applyReasoningRequestPolicy(request: CompletionRequest) {
    request.reasoningOverride?.let { enabled ->
        remove("thinking")
        remove("thinkingConfig")
        remove("reasoning")
        remove("reasoning_effort")
        remove("effort")
        objectOrNull("output_config")?.remove("effort")
        objectOrNull("generationConfig")?.remove("thinkingConfig")

        val effort = clampEffortForModel(request.assistant.reasoningEffort, request.model.id)
        val deepSeek = request.provider.isOfficialDeepSeek()
        when (request.provider.protocol) {
            ProviderProtocol.OPENAI_CHAT -> {
                if (deepSeek) {
                    add("thinking", JsonObject().apply {
                        addProperty("type", if (enabled) "enabled" else "disabled")
                    })
                    if (enabled) addProperty("reasoning_effort", effort.deepSeekValue())
                } else addProperty("reasoning_effort", if (enabled) effort.openAiValue() else "none")
            }
            ProviderProtocol.OPENAI_RESPONSES -> add("reasoning", JsonObject().apply {
                addProperty("effort", when {
                    !enabled -> "none"
                    deepSeek -> effort.deepSeekValue()
                    else -> effort.openAiValue()
                })
            })
            ProviderProtocol.ANTHROPIC -> {
                val id = request.model.id.lowercase()
                val usesEffort = !deepSeek && (id.contains("-4.7") || id.contains("-5") ||
                    id.contains("opus-5") || id.contains("sonnet-5") || id.contains("haiku-5"))
                add("thinking", JsonObject().apply {
                    addProperty("type", when {
                        !enabled -> "disabled"
                        usesEffort -> "adaptive"
                        else -> "enabled"
                    })
                    if (enabled && !usesEffort) addProperty("budget_tokens", effort.budgetTokens())
                })
                if (enabled && usesEffort) {
                    val output = objectOrNull("output_config") ?: JsonObject().also { add("output_config", it) }
                    output.addProperty("effort", effort.anthropicValue())
                }
            }
            ProviderProtocol.GOOGLE -> {
                val generation = objectOrNull("generationConfig") ?: JsonObject().also { add("generationConfig", it) }
                val id = request.model.id.lowercase()
                generation.add("thinkingConfig", JsonObject().apply {
                    addProperty("includeThoughts", enabled)
                    if (id.contains("gemini-3") || id.contains("gemini-4") || id.contains("gemini-5")) {
                        // Level-based models may require a minimum amount of reasoning.
                        addProperty("thinkingLevel", if (enabled) effort.googleValue() else "MINIMAL")
                    } else addProperty("thinkingBudget", if (enabled) effort.budgetTokens() else 0)
                })
            }
        }
    }
    // Legacy Quick Ask OFF and native search/client-tool restrictions remain official-only.
    applyDeepSeekRequestPolicy(request)
}
