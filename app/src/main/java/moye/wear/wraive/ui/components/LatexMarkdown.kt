package moye.wear.wraive.ui.components

/** A protected source range: complete math, code, or a formula still being streamed. */
internal data class LatexSourceSpan(
    val start: Int,
    val end: Int,
    val formula: String? = null,
    val display: Boolean = false
)

/** Recognize math before Markdown can consume its backslashes, underscores or table pipes. */
internal fun latexSourceSpans(source: String): List<LatexSourceSpan> {
    val spans = mutableListOf<LatexSourceSpan>()
    var index = 0
    while (index < source.length) {
        val char = source[index]
        if (char == '`') {
            var end = index + 1
            while (end < source.length && source[end] == '`') end++
            val marker = source.substring(index, end)
            val close = source.indexOf(marker, end)
            end = if (close < 0) source.length else close + marker.length
            spans += LatexSourceSpan(index, end)
            index = end
            continue
        }
        val slashMath = char == '\\' && source.getOrNull(index + 1) in listOf('(', '[')
        if (slashMath || char == '$') {
            val display = if (slashMath) source[index + 1] == '[' else source.getOrNull(index + 1) == '$'
            val markerLength = if (slashMath || display) 2 else 1
            val contentStart = index + markerLength
            if (!slashMath && !display && (source.getOrNull(contentStart)?.isWhitespace() != false)) {
                index++
                continue
            }
            val closing = if (slashMath) {
                if (display) "\\]" else "\\)"
            } else if (display) "${'$'}${'$'}" else "${'$'}"
            var cursor = contentStart
            var close = -1
            while (cursor < source.length && (display || source[cursor] != '\n')) {
                if (source.startsWith(closing, cursor) &&
                    (display || slashMath ||
                        (!source[cursor - 1].isWhitespace() && source.getOrNull(cursor + 1)?.isDigit() != true))) {
                    close = cursor
                    break
                }
                cursor += if (source[cursor] == '\\' && cursor + 1 < source.length) 2 else 1
            }
            if (close >= 0) {
                val end = close + closing.length
                spans += LatexSourceSpan(index, end, source.substring(contentStart, close), display)
                index = end
                continue
            }
            // Currency is not unfinished math. Other unmatched delimiters stay verbatim.
            if (slashMath || display || source.getOrNull(contentStart)?.isDigit() != true) {
                spans += LatexSourceSpan(index, cursor)
                index = cursor
                continue
            }
        }
        index += if (char == '\\' && index + 1 < source.length) 2 else 1
    }
    return spans
}

private val fractionCommandAliases = Regex("""\\(?:dfrac|tfrac|cfrac)\b""")
private val absoluteValueAliases = Regex("""\\(?:lvert|rvert)\b""")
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
    "\\theta" to "θ",
    "\\cos" to "cos",
    "\\sin" to "sin",
    "\\tan" to "tan",
    "\\left" to "",
    "\\right" to "",
    "\\lvert" to "|",
    "\\rvert" to "|",
    "\\%" to "%",
    "\\," to " ",
    "\\;" to " ",
    "\\:" to " ",
    "\\!" to "",
    "\\ " to " "
)

private val plainSymbols = symbols.toMap()
private val plainCommand = Regex("""\\(?:[A-Za-z]+|[^A-Za-z])""")

// Match a complete TeX control sequence. Replacing command prefixes corrupts
// \\left into ≤ft and \\rightarrow into a partial \\right replacement.
private fun replacePlainSymbols(text: String): String =
    plainCommand.replace(text) { plainSymbols[it.value] ?: it.value }

/** Plain-text fallback only for LaTeX the model left outside math delimiters. */
internal fun latexToPlainText(formula: String): String {
    var text = fractionCommandAliases.replace(formula) { "\\frac" }
    repeat(3) {
        text = fractionPattern.replace(text) { "(${it.groupValues[1]})/(${it.groupValues[2]})" }
    }
    repeat(3) {
        text = text.replace(
            Regex("""\\(?:text|mathrm|mathbf|mathit|operatorname)\s*\{([^{}]*)\}"""),
            "$1"
        )
    }
    text = replacePlainSymbols(text)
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
private val bareUnbracedCommands = Regex("""\\(?:mathrm|text|mathbf|mathit|operatorname|ce)\s+([A-Za-z])""")

internal fun normalizeFormula(formula: String): String =
    fractionCommandAliases
        .replace(formula) { "\\frac" }
        // The bundled JLatexMath supports | but not the AMS lvert/rvert aliases.
        .replace(absoluteValueAliases, "|")
        .replace(vectorBraceCommand) { match ->
            "\\${match.groupValues[1]}{${match.groupValues[2]}}"
        }
        .replace(vectorCommand) { match ->
            "\\${match.groupValues[1]}{${match.groupValues[2]}}"
        }

// Markwon uses $$ for inline math and requires display delimiters on separate lines.
internal fun normalizeLatexDelimiters(markdown: String, inlineOnly: Boolean = false): String {
    val out = StringBuilder()
    var cursor = 0
    latexSourceSpans(markdown).forEach { span ->
        out.append(normalizeBareLatex(markdown.substring(cursor, span.start)))
        val rawFormula = span.formula
        if (rawFormula == null) {
            out.append(markdown, span.start, span.end)
        } else {
            val formula = normalizeFormula(rawFormula.trim())
            val display = span.display && !inlineOnly
            // Chinese labels (including subscripts) are part of the formula, not
            // a reason to flatten its fractions, vectors and trigonometric terms.
            if (display) out.append("\n${'$'}${'$'}\n$formula\n${'$'}${'$'}\n")
            else out.append("${'$'}${'$'}$formula${'$'}${'$'}")
        }
        cursor = span.end
    }
    out.append(normalizeBareLatex(markdown.substring(cursor)))
    return out.toString()
}

internal fun containsLatex(markdown: String): Boolean =
    latexSourceSpans(markdown).any { it.formula != null }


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
        result = fractionPattern.replace(result) { "(${it.groupValues[1]})/(${it.groupValues[2]})" }
        result = result.replace(bareCommands) { match ->
            latexToPlainText(match.groupValues[1])
        }
        result = result.replace(bareUnbracedCommands) { match -> match.groupValues[1] }
    }
    result = replacePlainSymbols(result)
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
