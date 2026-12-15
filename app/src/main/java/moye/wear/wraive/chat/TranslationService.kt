package moye.wear.wraive.chat

import kotlinx.coroutines.flow.collect
import moye.wear.wraive.data.AppRepository
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.AppPreferences
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.ModelConfig
import moye.wear.wraive.model.StreamEvent
import moye.wear.wraive.network.AiGateway
import moye.wear.wraive.network.CompletionRequest

class TranslationService(
    private val repository: AppRepository,
    private val gateway: AiGateway
) {
    companion object {
        val CLASSICAL_GLOSSARY_SYSTEM_PROMPT = """
            你是一位严谨的文言词义词典。用户会输入文言文中的一个词或短语，请以现代汉语白话文解释其含义。
            同一个词可能有多种含义，请按现代语法中的词性分类，逐项编号并分行输出，编号使用1.、2.、3.……。
            每项格式：序号.词性：白话释义。释义简明准确；结合上下文时优先解释语境义。没有依据的词性不要臆造。
            例如“然”：
            1.代词：如此、这样
            2.连词：然而、但是
            3.形容词或意动：是的、认为……对
            若原文是句子，则先给出一句完整白话译文，再列出关键文言词的词性和不同释义。
            只输出中文结果，不输出分析过程、Markdown表格或与释义无关的内容。
        """.trimIndent()
    }

    suspend fun translate(
        text: String,
        targetLanguage: String,
        assistantId: String? = null
    ): String {
        require(text.isNotBlank()) { "请输入要翻译的内容" }
        require(targetLanguage.isNotBlank()) { "请输入目标语言" }
        val assistant = repository.assistants.value.firstOrNull { it.id == assistantId }
            ?: repository.assistants.value.firstOrNull { it.model != null }
            ?: error("请先配置带模型的助手")
        val ref = assistant.model ?: error("请先为助手选择模型")
        val provider = repository.providers.value.firstOrNull {
            it.id == ref.providerId && it.enabled
        } ?: error("模型供应商不可用")
        val model = repository.models.value.firstOrNull {
            it.providerId == ref.providerId && it.id == ref.modelId
        } ?: ModelConfig(ref.modelId, ref.providerId)
        var translated = ""
        var reasoning = ""
        gateway.stream(
            CompletionRequest(
                provider = provider,
                model = model,
                assistant = assistant.copy(
                    reasoningEnabled = false,
                    webSearchEnabled = false,
                    mcpServerIds = emptySet()
                ),
                systemPrompt = translationSystemPrompt(targetLanguage),
                messages = listOf(
                    ChatMessage(
                        conversationId = "translation",
                        role = MessageRole.USER,
                        content = text
                    )
                )
            )
        ).collect { event ->
            when (event) {
                is StreamEvent.TextDelta -> translated += event.text
                is StreamEvent.ReasoningDelta -> reasoning += event.text
                else -> Unit
            }
        }
        return translated.ifBlank { reasoning }.trim().ifBlank { error("模型未返回译文") }
    }
}

internal fun translationSystemPrompt(targetLanguage: String): String =
    if (targetLanguage == AppPreferences.CLASSICAL_TO_VERNACULAR_TARGET) {
        TranslationService.CLASSICAL_GLOSSARY_SYSTEM_PROMPT
    } else {
        "Translate the user's text into $targetLanguage. " +
            "Preserve meaning, tone, Markdown, code blocks, links, and paragraph structure. " +
            "Return only the translation."
    }
