package moye.wear.wraive.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationPromptTest {
    @Test
    fun classicalTargetUsesWordSenseGlossaryPromptWithNumberedPartsOfSpeech() {
        val prompt = translationSystemPrompt("文言文→白话文")
        assertTrue(prompt.contains("文言词义词典"))
        assertTrue(prompt.contains("按现代语法中的词性分类"))
        assertTrue(prompt.contains("1.代词：如此、这样"))
        assertTrue(prompt.contains("2.连词：然而、但是"))
        assertTrue(prompt.contains("3.形容词或意动：是的、认为……对"))
        assertTrue(prompt.contains("若原文是句子"))
        assertTrue(prompt.contains("只输出中文结果"))
        assertFalse(prompt.contains("Translate the user's text into"))
    }

    @Test
    fun regularLanguageTranslationPromptRemainsUnchanged() {
        val prompt = translationSystemPrompt("English")
        assertTrue(prompt.contains("Translate the user's text into English."))
        assertTrue(prompt.contains("Preserve meaning, tone, Markdown, code blocks, links, and paragraph structure."))
        assertTrue(prompt.endsWith("Return only the translation."))
    }
}
