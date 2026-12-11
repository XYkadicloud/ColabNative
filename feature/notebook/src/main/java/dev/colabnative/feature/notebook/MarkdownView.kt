package dev.colabnative.feature.notebook

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.colabnative.core.designsystem.MonoStyle

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Code(val code: String) : MdBlock
    data class Bullets(val items: List<String>) : MdBlock
    data class Ordered(val items: List<String>) : MdBlock
    data class Quote(val text: String) : MdBlock
    data object Divider : MdBlock
}

/** 极简 Markdown 渲染：标题、列表、引用、代码块、行内粗体/斜体/代码/公式/链接。 */
@Composable
fun MarkdownView(markdown: String, modifier: Modifier = Modifier) {
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> Text(
                    inline(block.text),
                    fontSize = when (block.level) {
                        1 -> 24.sp
                        2 -> 20.sp
                        3 -> 17.sp
                        else -> 15.sp
                    },
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp),
                )

                is MdBlock.Paragraph -> Text(inline(block.text), style = MaterialTheme.typography.bodyLarge)

                is MdBlock.Code -> Text(
                    block.code,
                    style = MonoStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                )

                is MdBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    block.items.forEach { item ->
                        Row {
                            Text("•  ", style = MaterialTheme.typography.bodyLarge)
                            Text(inline(item), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }

                is MdBlock.Ordered -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    block.items.forEachIndexed { index, item ->
                        Row {
                            Text("${index + 1}.  ", style = MaterialTheme.typography.bodyLarge)
                            Text(inline(item), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }

                is MdBlock.Quote -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .heightIn(min = 20.dp)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(2.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        inline(block.text),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                MdBlock.Divider -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
            }
        }
    }
}

private fun parseMarkdown(source: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val lines = source.lines()
    var index = 0
    var paragraph = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            blocks += MdBlock.Paragraph(paragraph.joinToString(" ").trim())
            paragraph = mutableListOf()
        }
    }

    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trim()

        when {
            trimmed.startsWith("```") -> {
                flushParagraph()
                val code = mutableListOf<String>()
                index++
                while (index < lines.size && !lines[index].trim().startsWith("```")) {
                    code += lines[index]
                    index++
                }
                blocks += MdBlock.Code(code.joinToString("\n"))
            }

            trimmed.startsWith("#") -> {
                flushParagraph()
                val level = trimmed.takeWhile { it == '#' }.length.coerceIn(1, 6)
                blocks += MdBlock.Heading(level, trimmed.drop(level).trim())
            }

            trimmed == "---" || trimmed == "***" -> {
                flushParagraph()
                blocks += MdBlock.Divider
            }

            trimmed.startsWith("> ") -> {
                flushParagraph()
                val quote = mutableListOf<String>()
                while (index < lines.size && lines[index].trim().startsWith("> ")) {
                    quote += lines[index].trim().removePrefix("> ")
                    index++
                }
                blocks += MdBlock.Quote(quote.joinToString(" "))
                continue
            }

            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                flushParagraph()
                val items = mutableListOf<String>()
                while (index < lines.size && (lines[index].trim().startsWith("- ") || lines[index].trim().startsWith("* "))) {
                    items += lines[index].trim().drop(2)
                    index++
                }
                blocks += MdBlock.Bullets(items)
                continue
            }

            Regex("""^\d+\.\s""").containsMatchIn(trimmed) -> {
                flushParagraph()
                val items = mutableListOf<String>()
                while (index < lines.size && Regex("""^\d+\.\s""").containsMatchIn(lines[index].trim())) {
                    items += lines[index].trim().replaceFirst(Regex("""^\d+\.\s"""), "")
                    index++
                }
                blocks += MdBlock.Ordered(items)
                continue
            }

            trimmed.isEmpty() -> flushParagraph()

            else -> paragraph += trimmed
        }
        index++
    }
    flushParagraph()
    return blocks
}

/** 行内语法：`code`、**bold**、*italic*、$公式$、[文字](链接)。 */
@Composable
private fun inline(text: String): AnnotatedString {
    val codeColor = MaterialTheme.colorScheme.onSurface
    val linkColor = MaterialTheme.colorScheme.primary
    val mathColor = MaterialTheme.colorScheme.tertiary

    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end < 0) { append(text[i]); i++ } else {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }
                        i = end + 2
                    }
                }

                text[i] == '*' -> {
                    val end = text.indexOf('*', i + 1)
                    if (end < 0) { append(text[i]); i++ } else {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(text.substring(i + 1, end)) }
                        i = end + 1
                    }
                }

                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end < 0) { append(text[i]); i++ } else {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                color = codeColor,
                                background = Color(0x22808080),
                            ),
                        ) { append(text.substring(i + 1, end)) }
                        i = end + 1
                    }
                }

                text[i] == '$' -> {
                    val end = text.indexOf('$', i + 1)
                    if (end < 0) { append(text[i]); i++ } else {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                color = mathColor,
                            ),
                        ) { append(latexToUnicode(text.substring(i + 1, end))) }
                        i = end + 1
                    }
                }

                text[i] == '[' -> {
                    val close = text.indexOf("](", i)
                    val end = if (close >= 0) text.indexOf(')', close) else -1
                    if (close < 0 || end < 0) { append(text[i]); i++ } else {
                        withStyle(SpanStyle(color = linkColor, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)) {
                            append(text.substring(i + 1, close))
                        }
                        i = end + 1
                    }
                }

                else -> { append(text[i]); i++ }
            }
        }
    }
}

/** 轻量 LaTeX → Unicode 近似渲染（不引入 WebView / KaTeX）。 */
fun latexToUnicode(tex: String): String {
    var result = tex
    val symbols = mapOf(
        "\\alpha" to "α", "\\beta" to "β", "\\gamma" to "γ", "\\delta" to "δ",
        "\\epsilon" to "ε", "\\theta" to "θ", "\\lambda" to "λ", "\\mu" to "μ",
        "\\pi" to "π", "\\sigma" to "σ", "\\phi" to "φ", "\\omega" to "ω",
        "\\Delta" to "Δ", "\\Omega" to "Ω", "\\Sigma" to "Σ",
        "\\times" to "×", "\\cdot" to "·", "\\pm" to "±", "\\infty" to "∞",
        "\\leq" to "≤", "\\geq" to "≥", "\\neq" to "≠", "\\approx" to "≈",
        "\\sum" to "∑", "\\prod" to "∏", "\\int" to "∫", "\\partial" to "∂",
        "\\nabla" to "∇", "\\sqrt" to "√", "\\rightarrow" to "→", "\\in" to "∈",
    )
    symbols.forEach { (from, to) -> result = result.replace(from, to) }

    // \frac{a}{b} → (a)/(b)
    val frac = Regex("""\\frac\{([^{}]*)\}\{([^{}]*)\}""")
    while (frac.containsMatchIn(result)) {
        result = frac.replace(result) { "(${it.groupValues[1]})/(${it.groupValues[2]})" }
    }

    val superscripts = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        'n' to 'ⁿ', 'i' to 'ⁱ', '+' to '⁺', '-' to '⁻',
    )
    result = Regex("""\^\{?([0-9ni+\-]+)\}?""").replace(result) { match ->
        match.groupValues[1].map { superscripts[it] ?: it }.joinToString("")
    }
    result = Regex("""_\{?([0-9a-zA-Z]+)\}?""").replace(result) { match ->
        match.groupValues[1].map { ch ->
            when (ch) {
                '0' -> '₀'; '1' -> '₁'; '2' -> '₂'; '3' -> '₃'; '4' -> '₄'
                '5' -> '₅'; '6' -> '₆'; '7' -> '₇'; '8' -> '₈'; '9' -> '₉'
                else -> ch
            }
        }.joinToString("")
    }
    return result.replace("\\", "").replace("{", "").replace("}", "")
}
