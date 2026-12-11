package dev.colabnative.feature.notebook

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle

data class CodePalette(
    val keyword: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val builtin: Color,
    val plain: Color,
)

private val PY_KEYWORDS = setOf(
    "def", "class", "return", "if", "elif", "else", "for", "while", "in", "not", "and", "or",
    "import", "from", "as", "with", "try", "except", "finally", "raise", "pass", "break",
    "continue", "lambda", "yield", "global", "nonlocal", "assert", "del", "is", "None", "True",
    "False", "async", "await",
)

private val PY_BUILTINS = setOf(
    "print", "len", "range", "str", "int", "float", "list", "dict", "set", "tuple", "sum",
    "min", "max", "abs", "open", "enumerate", "zip", "map", "filter", "sorted", "type",
    "isinstance", "super", "self", "torch", "np", "pd", "plt",
)

/**
 * 零 WebView 的 Python 语法高亮：手写词法扫描，输出 AnnotatedString。
 * 只做着色，不做语义分析，性能足以支撑 120fps 滚动。
 */
fun highlightPython(code: String, palette: CodePalette): AnnotatedString = buildAnnotatedString {
    var index = 0
    while (index < code.length) {
        val char = code[index]
        when {
            char == '#' -> {
                val end = code.indexOf('\n', index).let { if (it < 0) code.length else it }
                withStyle(SpanStyle(color = palette.comment)) { append(code.substring(index, end)) }
                index = end
            }

            char == '"' || char == '\'' -> {
                val triple = code.startsWith("$char$char$char", index)
                val quote = if (triple) "$char$char$char" else "$char"
                var end = index + quote.length
                while (end < code.length) {
                    if (code.startsWith(quote, end) && code.getOrNull(end - 1) != '\\') {
                        end += quote.length
                        break
                    }
                    end++
                }
                withStyle(SpanStyle(color = palette.string)) {
                    append(code.substring(index, end.coerceAtMost(code.length)))
                }
                index = end.coerceAtMost(code.length)
            }

            char.isDigit() -> {
                var end = index
                while (end < code.length && (code[end].isDigit() || code[end] == '.' || code[end] == 'e' || code[end] == '_')) end++
                withStyle(SpanStyle(color = palette.number)) { append(code.substring(index, end)) }
                index = end
            }

            char.isLetter() || char == '_' -> {
                var end = index
                while (end < code.length && (code[end].isLetterOrDigit() || code[end] == '_')) end++
                val word = code.substring(index, end)
                val color = when (word) {
                    in PY_KEYWORDS -> palette.keyword
                    in PY_BUILTINS -> palette.builtin
                    else -> palette.plain
                }
                withStyle(SpanStyle(color = color)) { append(word) }
                index = end
            }

            else -> {
                withStyle(SpanStyle(color = palette.plain)) { append(char) }
                index++
            }
        }
    }
}
