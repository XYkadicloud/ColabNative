package dev.colabnative.feature.notebook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.colabnative.core.designsystem.ColabColors

private val SYMBOLS = listOf(
    "Tab" to "    ",
    "()" to "()",
    "[]" to "[]",
    "{}" to "{}",
    "\"\"" to "\"\"",
    "=" to " = ",
    ":" to ": ",
    "#" to "# ",
    "," to ", ",
    "→" to "->",
)

/**
 * 纯原生代码编辑器：BasicTextField + 词法高亮 + 横向滚动 + 底部快捷符号条。
 * 没有 WebView、没有 CodeMirror，输入延迟与系统键盘一致。
 */
@Composable
fun CodeEditor(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    minHeight: Int = 72,
) {
    val palette = CodePalette(
        keyword = MaterialTheme.colorScheme.primary,
        string = ColabColors.Success,
        comment = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        number = ColabColors.Warning,
        builtin = MaterialTheme.colorScheme.tertiary,
        plain = MaterialTheme.colorScheme.onSurface,
    )

    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }

    LaunchedEffect(value) {
        if (field.text != value) {
            val cursor = field.selection.end.coerceAtMost(value.length)
            field = TextFieldValue(value, TextRange(cursor))
        }
    }

    fun commit(next: TextFieldValue) {
        field = next
        onValueChange(next.text)
    }

    fun insert(snippet: String) {
        val start = field.selection.min
        val end = field.selection.max
        val text = field.text.replaceRange(start, end, snippet)
        commit(TextFieldValue(text, TextRange(start + snippet.length)))
    }

    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                .heightIn(min = minHeight.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            BasicTextField(
                value = field,
                onValueChange = { if (!readOnly) commit(it) },
                readOnly = readOnly,
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                visualTransformation = { text ->
                    androidx.compose.ui.text.input.TransformedText(
                        highlightPython(text.text, palette),
                        androidx.compose.ui.text.input.OffsetMapping.Identity,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            )
        }

        if (!readOnly) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SYMBOLS.forEach { (label, snippet) ->
                    Surface(
                        modifier = Modifier.clickable { insert(snippet) },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            label,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
