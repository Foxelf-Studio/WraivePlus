package moye.wear.wraive.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LatexMarkdownTest {
    @Test
    fun supportsCommonInlineAndDisplayDelimiters() {
        assertEquals("解：${'$'}${'$'}x^2${'$'}${'$'}。", normalizeLatexDelimiters("解：${'$'}x^2${'$'}。"))
        assertEquals("${'$'}${'$'}\\frac{a}{b}${'$'}${'$'}", normalizeLatexDelimiters("\\(\\frac{a}{b}\\)"))
        val display = "\n${'$'}${'$'}\nE = mc^2\n${'$'}${'$'}\n"
        assertEquals(display, normalizeLatexDelimiters("\\[E = mc^2\\]"))
        assertEquals(display, normalizeLatexDelimiters("${'$'}${'$'}E = mc^2${'$'}${'$'}"))
        assertEquals(display, normalizeLatexDelimiters("${'$'}${'$'}\nE = mc^2\n${'$'}${'$'}"))
    }

    @Test
    fun preservesFormulasContainingChineseForMathRendering() {
        val formula = "乳酸 + NaHCO_3 \\rightarrow 乳酸钠 + H_2CO_3"
        assertEquals(
            "${'$'}${'$'}$formula${'$'}${'$'}",
            normalizeLatexDelimiters("\\($formula\\)")
        )
        assertEquals(
            "\n${'$'}${'$'}\n$formula\n${'$'}${'$'}\n",
            normalizeLatexDelimiters("\\[$formula\\]")
        )
        assertEquals(
            "${'$'}${'$'}\\text{碳酸} \\mathrm{分解}${'$'}${'$'}",
            normalizeLatexDelimiters("\\(\\text{碳酸} \\mathrm{分解}\\)")
        )
    }

    @Test
    fun chineseProjectionLabelDoesNotDestroyTheEntireEquation() {
        val formula = """\vec b_{\text{投影}} = \left(|\vec b|\cos\theta\right)\frac{\vec a}{|\vec a|} = \frac{\vec a\cdot\vec b}{|\vec a|^2}\vec a"""
        val expected = """\vec{b}_{\text{投影}} = \left(|\vec{b}|\cos\theta\right)\frac{\vec{a}}{|\vec{a}|} = \frac{\vec{a}\cdot\vec{b}}{|\vec{a}|^2}\vec{a}"""
        listOf("\\($formula\\)", "${'$'}$formula${'$'}").forEach {
            assertEquals("${'$'}${'$'}$expected${'$'}${'$'}", normalizeLatexDelimiters(it))
        }
        assertEquals("\n${'$'}${'$'}\n$expected\n${'$'}${'$'}\n", normalizeLatexDelimiters("\\[$formula\\]"))
        assertEquals("${'$'}${'$'}$expected${'$'}${'$'}", normalizeLatexDelimiters("\\[$formula\\]", inlineOnly = true))
    }

    @Test
    fun bareFallbackKeepsFractionOperandsAndMatchesWholeCommands() {
        assertEquals("(a)/(b)", normalizeLatexDelimiters("""\frac{a}{b}"""))
        assertEquals("(1+(a)/(b))/(c)", latexToPlainText("""\frac{1+\frac{a}{b}}{c}"""))
        assertEquals("(|b|cosθ) ≤ 1 → x", latexToPlainText("""\left(|b|\cos\theta\right) \le 1 \rightarrow x"""))
        assertEquals("""\leftover \leqslant""", convertBareLatex("""\leftover \leqslant"""))
    }

    @Test
    fun bareUnbracedFontCommandsAreConvertedWithoutChangingCodeOrDelimitedMath() {
        val source = """\operatorname{comp}_{\mathbf b}\mathbf a"""
        val converted = normalizeLatexDelimiters(source)
        assertFalse(converted, converted.contains("\\operatorname"))
        assertFalse(converted, converted.contains("\\mathbf"))
        assertEquals("a + b", normalizeLatexDelimiters("""\mathbf a + \mathit b"""))
        assertEquals("`$source`", normalizeLatexDelimiters("`$source`"))
        assertEquals("${'$'}${'$'}$source${'$'}${'$'}", normalizeLatexDelimiters("${'$'}$source${'$'}"))
    }

    @Test
    fun convertsBareLatexTheModelLeftOutsideDelimiters() {
        assertEquals(
            "乳酸能把质子交给 HCO₃⁻；",
            normalizeLatexDelimiters("乳酸能把质子交给 \\mathrm{HCO_3^-}；")
        )
        assertEquals(
            "H⁺ 和 10⁻⁴ 以及 CO₂↑ + H₂O",
            normalizeLatexDelimiters("H^+ 和 10^-4 以及 \\mathrm{CO_2\\uparrow + H_2O}")
        )
        assertEquals(
            "Kₐ = 4.7×10⁻¹¹ 远小于 Kₕ = Kw/Kₐ₁ ≈ 2.3×10⁻⁸",
            normalizeLatexDelimiters(
                "K_a = 4.7\\times10^{-11} 远小于 K_h = K_w/K_{a1} \\approx 2.3\\times10^{-8}"
            )
        )
    }

    @Test
    fun preservesMathInsideTableRowsForTheFormulaRenderer() {
        assertEquals(
            "| 乳酸 | ${'$'}${'$'}\\mathrm{CH_3CH(OH)COOH}${'$'}${'$'} | 3.86 |",
            normalizeLatexDelimiters("| 乳酸 | $\\mathrm{CH_3CH(OH)COOH}$ | 3.86 |")
        )
        assertEquals(
            "| 碳酸 | ${'$'}${'$'}\\mathrm{H_2CO_3}${'$'}${'$'}（即 ${'$'}${'$'}\\mathrm{CO_2+H_2O}${'$'}${'$'}） | 6.35 |",
            normalizeLatexDelimiters("| 碳酸 | $\\mathrm{H_2CO_3}$（即 $\\mathrm{CO_2+H_2O}$） | 6.35 |")
        )
    }

    @Test
    fun normalizesFractionAliasesAndLetterSubscripts() {
        assertEquals(
            "${'$'}${'$'}\\frac{a}{b}${'$'}${'$'}",
            normalizeLatexDelimiters("\\(\\dfrac{a}{b}\\)")
        )
        assertEquals(
            "Eₚ = mgh；Eₖ = ½mv²",
            normalizeLatexDelimiters("E_p = mgh；E_k = ½mv²")
        )
        assertEquals("Eₚ = mgh", renderTableCell("E_p = mgh"))
    }

    @Test
    fun keepsPureMathFormulasForLatexRendering() {
        assertEquals(
            "${'$'}${'$'}H_2CO_3 \\rightarrow CO_2 + H_2O${'$'}${'$'}",
            normalizeLatexDelimiters("\\(H_2CO_3 \\rightarrow CO_2 + H_2O\\)")
        )
    }

    @Test
    fun preservesNestedProjectionFormulaCommandsAndEscapedDelimiters() {
        val formula = """\operatorname{proj}_{\mathbf b}\mathbf a = \frac{\mathbf a\cdot\mathbf b}{\lVert\mathbf b\rVert^{2}}\,\mathbf b"""
        assertEquals("\n${'$'}${'$'}\n$formula\n${'$'}${'$'}\n", normalizeLatexDelimiters("${'$'}${'$'}\n$formula\n${'$'}${'$'}"))
        val escapedDollar = """\text{cost }\${'$'}5 + x"""
        assertEquals("${'$'}${'$'}$escapedDollar${'$'}${'$'}", normalizeLatexDelimiters("${'$'}$escapedDollar${'$'}"))
        assertEquals("`\\frac{a}{b}`", normalizeLatexDelimiters("`\\frac{a}{b}`"))
        assertEquals("```tex\n${'$'}x^2${'$'}\n```", normalizeLatexDelimiters("```tex\n${'$'}x^2${'$'}\n```"))
    }

    @Test
    fun supportsAbsoluteValueAliasesFromTheRealProjectionReply() {
        assertEquals(
            "分母是 ${'$'}${'$'}|\\vec{A}|^2${'$'}${'$'}，不是 ${'$'}${'$'}|\\vec{A}|${'$'}${'$'}。",
            normalizeLatexDelimiters("分母是 ${'$'}\\lvert\\vec A\\rvert^2${'$'}，不是 ${'$'}\\lvert\\vec A\\rvert${'$'}。")
        )
        assertEquals("\\left|x\\right|", normalizeFormula("\\left\\lvert x\\right\\rvert").replace("| x", "|x"))
        assertEquals("\\lvertigo{x}", normalizeFormula("\\lvertigo{x}"))
        assertEquals("`\\lvert x\\rvert`", normalizeLatexDelimiters("`\\lvert x\\rvert`"))
    }

    @Test
    fun keepsDoubleDollarMathInlineInsideACell() {
        val source = "${'$'}${'$'}\\frac{a}{b}${'$'}${'$'}"
        assertEquals(source, normalizeLatexDelimiters(source, inlineOnly = true))
    }

    @Test
    fun stripsUnknownSftCommandFromBareFormula() {
        val source = "b投影 = \\sft(|b|)a|a| = a·b|a|² a"
        val normalized = normalizeLatexDelimiters(source)
        assertFalse(normalized, normalized.contains("\\sft"))
    }

    @Test
    fun preservesCodeCurrencyEscapesAndUnfinishedStreamingMath() {
        listOf(
            "代码 `${'$'}x${'$'}` 和 ``\\(x\\)``",
            "价格 ${'$'}5 和 ${'$'}10",
            "转义 \\${'$'}x\\${'$'}",
            "未完成 ${'$'}x^2",
            "未完成 \\[x^2"
        ).forEach { assertEquals(it, normalizeLatexDelimiters(it)) }
    }
}
