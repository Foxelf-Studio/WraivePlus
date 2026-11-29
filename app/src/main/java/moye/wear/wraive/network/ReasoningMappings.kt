package moye.wear.wraive.network

import moye.wear.wraive.model.ReasoningEffort

/**
 * Translates the app-level [ReasoningEffort] tier into each provider's wire
 * value. Levels a provider does not offer are downgraded to the nearest one,
 * so a single enum keeps working across every connected model.
 */

internal fun ReasoningEffort.openAiValue(): String = when (this) {
    ReasoningEffort.MINIMAL -> "minimal"
    ReasoningEffort.LOW -> "low"
    ReasoningEffort.MEDIUM -> "medium"
    ReasoningEffort.HIGH -> "high"
    ReasoningEffort.XHIGH -> "xhigh"
    ReasoningEffort.MAX -> "max"
}

// DeepSeek only exposes low / high / max; everything in between collapses.
internal fun ReasoningEffort.deepSeekValue(): String = when (this) {
    ReasoningEffort.MINIMAL, ReasoningEffort.LOW -> "low"
    ReasoningEffort.MEDIUM, ReasoningEffort.HIGH, ReasoningEffort.XHIGH -> "high"
    ReasoningEffort.MAX -> "max"
}

internal fun ReasoningEffort.anthropicValue(): String = when (this) {
    ReasoningEffort.MINIMAL -> "low"
    ReasoningEffort.LOW -> "low"
    ReasoningEffort.MEDIUM -> "medium"
    ReasoningEffort.HIGH -> "high"
    ReasoningEffort.XHIGH -> "xhigh"
    ReasoningEffort.MAX -> "max"
}

internal fun ReasoningEffort.googleValue(): String = when (this) {
    ReasoningEffort.MINIMAL -> "MINIMAL"
    ReasoningEffort.LOW -> "LOW"
    ReasoningEffort.MEDIUM -> "MEDIUM"
    ReasoningEffort.HIGH -> "HIGH"
    ReasoningEffort.XHIGH -> "XHIGH"
    ReasoningEffort.MAX -> "XHIGH"
}

/** Token budget for providers that still accept a raw token count. */
internal fun ReasoningEffort.budgetTokens(): Int = when (this) {
    ReasoningEffort.MINIMAL -> 1_024
    ReasoningEffort.LOW -> 2_048
    ReasoningEffort.MEDIUM -> 4_096
    ReasoningEffort.HIGH -> 8_192
    ReasoningEffort.XHIGH -> 16_384
    ReasoningEffort.MAX -> 32_000
}

/**
 * Clamps [effort] to the highest tier the concrete model supports. Provider
 * wire formats differ, but a model can also reject levels the provider
 * nominally allows (e.g. older OpenAI models stop at `high`).
 */
internal fun clampEffortForModel(effort: ReasoningEffort, modelId: String): ReasoningEffort {
    val id = modelId.lowercase()
    val ceiling = when {
        // OpenAI: only the newest reasoning models reach xhigh/max.
        id.contains("gpt-6") || id.contains("sol") || id.contains("gpt-5.6") ||
            id.contains("o4") || id.contains("o5") || id.contains("o6") -> ReasoningEffort.MAX
        id.contains("gpt-5") || id.contains("o1") || id.contains("o3") -> ReasoningEffort.HIGH
        // Anthropic: max is Opus 4.6/4.7+ only.
        id.contains("opus-4.6") || id.contains("opus-4.7") || id.contains("opus-5") ->
            ReasoningEffort.MAX
        id.contains("opus") || id.contains("sonnet") || id.contains("haiku") ->
            ReasoningEffort.HIGH
        // Google: xhigh is Gemini 4 Neon / Hydrogen only.
        id.contains("neon") || id.contains("hydrogen") -> ReasoningEffort.XHIGH
        id.contains("gemini") -> ReasoningEffort.HIGH
        // DeepSeek: reasoner / flash / v4 all accept max.
        id.contains("deepseek") -> ReasoningEffort.MAX
        else -> ReasoningEffort.MAX
    }
    return if (effort.ordinal > ceiling.ordinal) ceiling else effort
}
