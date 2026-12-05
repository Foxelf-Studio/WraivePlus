package moye.wear.wraive.ui.components

private val latexDelimiters = Regex(
    """(`+)[\s\S]*?\1|\\\[([\s\S]*?)\\\]|\\\(([\s\S]*?)\\\)|(?<![\\${'$'}])\${'$'}\${'$'}([\s\S]*?)(?<!\\)\${'$'}\${'$'}(?!\${'$'})|(?<![\\${'$'}])\${'$'}(?!\s)([^\n${'$'}]+?)(?<![\\\s])\${'$'}(?![\d${'$'}])"""
)

private val cjk = Regex("[\\u3400-\\u9FFF\\uF900-\\uFAFF]")
private val fractionCommandAliases = Regex("""\\(?:dfrac|tfrac|cfrac)\b""")
private val fractionPattern = Regex("""\\frac\s*\{([^{}]*)\}\s*\{([^{}]*)\}""")
private val vectorCommand = Regex("""\\(vec|bar)\s+([A-Za-z])""")
private val vectorBraceCommand = Regex("""\\(vec|bar)\s*\{([^{}]*)\}""")
private val genericSubscript = Regex(
    """\b([A-Za-z])_\{([A-Za-z0-9]+)\}|\b([A-Za-z])_([A-Za-z0-9])"""
)

private val subscripts = mapOf(
    '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
    '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
    '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎', 'n' to 'ₙ',
    'a' to 'ₐ', 'e' to 'ₑ', 'h' to 'ₕ', 'i' to 'ᵢ', 'j' to 'ⱼ', 'k' to 'ₖ',
    'l' to 'ₗ', 'm' to 'ₘ', 'o' to 'ₒ', 'p' to 'ₚ', 'r' to 'ᵣ', 's' to 'ₛ',
    't' to 'ₜ', 'u' to 'ᵤ', 'v' to 'ᵥ', 'x' to 'ₓ'
)

private val superscripts = mapOf(
    '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
    '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
    '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾', 'n' to 'ⁿ'
)

private val symbols = listOf(
    "\\rightleftharpoons" to "⇌",
    "\\leftrightharpoons" to "⇌",
    "\\sft" to "",
    "\\longrightarrow" to "→",
    "\\rightarrow" to "→",
    "\\leftarrow" to "←",
    "\\uparrow" to "↑",
    "\\downarrow" to "↓",
    "\\to" to "→",
    "\\times" to "×",
    "\\div" to "÷",
    "\\pm" to "±",
    "\\mp" to "∓",
    "\\leq" to "≤",
    "\\le" to "≤",
    "\\geq" to "≥",
    "\\ge" to "≥",
    "\\neq" to "≠",
    "\\approx" to "≈",
    "\\cdot" to "·",
    "\\degree" to "°",
    "\\circ" to "°",
    "\\%" to "%",
    "\\," to " ",
    "\\;" to " ",
    "\\:" to " ",
    "\\!" to "",
    "\\ " to " "
)

/**
 * JLatexMath rasterises CJK through a low-resolution fallback, so Chinese inside
 * a formula renders as grey blocks. Formulas that mix Chinese are flattened to
 * the body font instead: commands become Unicode, sub/superscripts use the
 * Unicode forms.
 */
internal fun latexToPlainText(formula: String): String {
    var text = fractionCommandAliases.replace(formula) { "\\frac" }
    repeat(3) {
        text = fractionPattern.replace(text) { "($1)/($2)" }
    }
    repeat(3) {
        text = text.replace(
            Regex("""\\(?:text|mathrm|mathbf|mathit|operatorname)\s*\{([^{}]*)\}"""),
            "$1"
        )
    }
    symbols.forEach { (command, symbol) -> text = text.replace(command, symbol) }
    text = text.replace(Regex("""\\(?:left|right)\b"""), "")
    text = text.replace(Regex("""_\{([^{}]*)\}|_(\w)""")) { match ->
        val value = match.groups[1]?.value ?: match.groups[2]?.value.orEmpty()
        value.map { subscripts[it] ?: it }.joinToString("")
    }
    text = text.replace(Regex("""\^\{([^{}]*)\}|\^([+\-−]?\d+|[+\-−]|[A-Za-z])""")) { match ->
        val value = match.groups[1]?.value ?: match.groups[2]?.value.orEmpty()
        value.map { superscripts[it] ?: it }.joinToString("")
    }
    text = text.replace(Regex("""\\[a-zA-Z]+"""), "")
    text = text.replace(Regex("""[{}]"""), "")
    return text.replace(Regex("""\s+"""), " ").trim()
}

private val fencedCode = Regex("```[\\s\\S]*?(?:```|$)")
private val protectedSpans = Regex("`[^`\\n]*`|\\$\\$[\\s\\S]*?\\$\\$")
private val bareCommands = Regex("""\\(?:mathrm|text|mathbf|mathit|operatorname|ce)\s*\{([^{}]*)\}""")

private fun normalizeFormula(formula: String): String =
    fractionCommandAliases
        .replace(formula) { "\\frac" }
        .replace(vectorBraceCommand) { match ->
            "\\${match.groupValues[1]}{${match.groupValues[2]}}"
        }
        .replace(vectorCommand) { match ->
            "\\${match.groupValues[1]}{${match.groupValues[2]}}"
        }

// Markwon uses $$ for inline math and requires display delimiters on separate lines.
internal fun normalizeLatexDelimiters(markdown: String): String {
    val withDelimiters = latexDelimiters.replace(markdown) { match ->
        val groups = match.groups
        when {
            groups[1] != null -> match.value // Preserve inline code verbatim.
            groups[2] != null || groups[4] != null -> {
                val formula = normalizeFormula((groups[2] ?: groups[4])!!.value.trim())
                if (cjk.containsMatchIn(formula)) {
                    // Markwon collapses blank lines between paragraphs, so the gap of a
                    // display formula needs lines that actually occupy height.
                    "\n\u00A0\n${latexToPlainText(formula)}\n\u00A0\n"
                } else {
                    "\n${'$'}${'$'}\n$formula\n${'$'}${'$'}\n"
                }
            }
            else -> {
                val formula = normalizeFormula((groups[3] ?: groups[5])!!.value)
                if (cjk.containsMatchIn(formula)) {
                    latexToPlainText(formula)
                } else {
                    "${'$'}${'$'}$formula${'$'}${'$'}"
                }
            }
        }
    }
    return normalizeBareLatex(withDelimiters)
}

/** Converts LaTeX the model forgot to wrap in delimiters (or put inside a table). */
private fun normalizeBareLatex(markdown: String): String {
    val out = StringBuilder()
    var cursor = 0
    fencedCode.findAll(markdown).forEach { match ->
        out.append(normalizeBareSegment(markdown.substring(cursor, match.range.first)))
        out.append(match.value)
        cursor = match.range.last + 1
    }
    out.append(normalizeBareSegment(markdown.substring(cursor)))
    return out.toString()
}

private fun normalizeBareSegment(segment: String): String {
    val out = StringBuilder()
    var cursor = 0
    protectedSpans.findAll(segment).forEach { match ->
        out.append(convertBareLatex(segment.substring(cursor, match.range.first)))
        out.append(match.value)
        cursor = match.range.last + 1
    }
    out.append(convertBareLatex(segment.substring(cursor)))
    return out.toString()
}

internal fun convertBareLatex(text: String): String {
    var result = fractionCommandAliases.replace(text) { "\\frac" }
    repeat(3) {
        result = fractionPattern.replace(result) { "($1)/($2)" }
        result = result.replace(bareCommands) { match ->
            latexToPlainText(match.groupValues[1])
        }
    }
    symbols.forEach { (command, symbol) -> result = result.replace(command, symbol) }
    result = result.replace(Regex("""\^\{([^{}]*)\}|\^([+\-−]?\d+|[+\-−]|[A-Za-z])""")) { match ->
        val value = match.groups[1]?.value ?: match.groups[2]?.value.orEmpty()
        value.map { superscripts[it] ?: it }.joinToString("")
    }
    result = result.replace(Regex("""\bK_\{([A-Za-z0-9]+)\}|\bK_([A-Za-z0-9])""")) { match ->
        val value = match.groups[1]?.value ?: match.groups[2]?.value.orEmpty()
        "K" + value.map { subscripts[it] ?: it }.joinToString("")
    }
    result = result.replace(
        Regex("""\b([A-Z][A-Za-z0-9()]*)_\{(\d+)\}|\b([A-Z][A-Za-z0-9()]*)_(\d)""")
    ) { match ->
        val head = match.groups[1]?.value ?: match.groups[3]?.value.orEmpty()
        val digits = match.groups[2]?.value ?: match.groups[4]?.value.orEmpty()
        head + digits.map { subscripts[it] ?: it }.joinToString("")
    }
    result = genericSubscript.replace(result) { match ->
        val head = match.groups[1]?.value ?: match.groups[3]?.value.orEmpty()
        val tail = match.groups[2]?.value ?: match.groups[4]?.value.orEmpty()
        val converted = tail.map { subscripts[it] ?: return@replace match.value }.joinToString("")
        head + converted
    }
    result = vectorBraceCommand.replace(result) { match ->
        "${match.groupValues[2]}\u20D7"
    }
    result = vectorCommand.replace(result) { match ->
        "${match.groupValues[2]}\u20D7"
    }
    return result
}
