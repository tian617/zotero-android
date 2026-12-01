package org.zotero.android.screens.librarychat

private val displayBracket = Regex("\\\\\\[([\\s\\S]*?)\\\\\\]")
private val inlineParen = Regex("\\\\\\(([\\s\\S]*?)\\\\\\)")
private val doubleDollar = Regex("\\$\\$([\\s\\S]*?)\\$\\$")
private val singleDollar = Regex("(?<!\\$)\\$(?!\\$)([^\\n$]+?)\\$(?!\\$)")

internal fun normalizeChatLatex(source: String): String {
    val pieces = source.split("```")
    return pieces.mapIndexed { index, piece ->
        if (index % 2 == 1) piece else normalizeMathOutsideCode(piece)
    }.joinToString("```")
}

private fun normalizeMathOutsideCode(source: String): String {
    val withBlocks = source.replace(displayBracket) { match ->
        blockMath(match.groupValues[1])
    }.replace(doubleDollar) { match ->
        blockMath(match.groupValues[1])
    }
    return withBlocks
        .replace(inlineParen) { match -> inlineMath(match.groupValues[1]) }
        .replace(singleDollar) { match -> inlineMath(match.groupValues[1]) }
}

private fun blockMath(latex: String): String {
    val trimmed = latex.trim()
    if (trimmed.isEmpty()) {
        return ""
    }
    return "\n$$\n$trimmed\n$$\n"
}

private fun inlineMath(latex: String): String {
    val trimmed = latex.trim()
    if (trimmed.isEmpty()) {
        return ""
    }
    return "$$$trimmed$$"
}
