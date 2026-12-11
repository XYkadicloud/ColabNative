package dev.colabnative.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

private val ANSI_COLORS = listOf(
    Color(0xFF3C4043), // black
    Color(0xFFD93025), // red
    Color(0xFF188038), // green
    Color(0xFFF9AB00), // yellow
    Color(0xFF1A73E8), // blue
    Color(0xFFA142F4), // magenta
    Color(0xFF12B5CB), // cyan
    Color(0xFFE8EAED), // white
)

private val ANSI_BRIGHT = listOf(
    Color(0xFF80868B), Color(0xFFF28B82), Color(0xFF81C995), Color(0xFFFDD663),
    Color(0xFF8AB4F8), Color(0xFFD7AEFB), Color(0xFF78D9EC), Color(0xFFFFFFFF),
)

private val ESCAPE = Regex("\u001B\\[([0-9;]*)m")

/** 把 ANSI SGR 转义序列转成带颜色的 AnnotatedString（支持 8 色 + 加粗）。 */
fun ansiToAnnotatedString(text: String, fallback: Color): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    var color: Color? = null
    var bold = false

    fun style() = SpanStyle(color = color ?: fallback, fontWeight = if (bold) FontWeight.Bold else null)

    for (match in ESCAPE.findAll(text)) {
        if (match.range.first > cursor) {
            withStyle(style()) { append(text.substring(cursor, match.range.first)) }
        }
        val codes = match.groupValues[1].split(';').filter { it.isNotBlank() }.mapNotNull { it.toIntOrNull() }
        var i = 0
        while (i < codes.size) {
            when (val code = codes[i]) {
                0 -> { color = null; bold = false }
                1 -> bold = true
                22 -> bold = false
                39 -> color = null
                in 30..37 -> color = ANSI_COLORS[code - 30]
                in 90..97 -> color = ANSI_BRIGHT[code - 90]
                38 -> {
                    if (i + 2 < codes.size && codes[i + 1] == 5) {
                        color = ANSI_COLORS[(codes[i + 2] % 8).coerceAtLeast(0)]
                        i += 2
                    }
                }
                else -> Unit
            }
            i++
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        withStyle(style()) { append(text.substring(cursor)) }
    }
}
