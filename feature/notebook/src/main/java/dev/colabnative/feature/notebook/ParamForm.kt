package dev.colabnative.feature.notebook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

/**
 * `#@param` 表单：把 Colab 表单语法解析为原生 M3 控件。
 * 例：
 *   epochs = 10  #@param {type:"slider", min:1, max:100, step:1}
 *   model = "lstm"  #@param ["lstm", "gru", "transformer"] {type:"raw"}
 *   use_gpu = true  #@param {type:"boolean"}
 */
data class CellParam(
    val name: String,
    val type: String,
    val rawValue: String,
    val displayValue: String,
    val min: Double = 0.0,
    val max: Double = 100.0,
    val step: Double = 1.0,
    val options: List<String> = emptyList(),
    val lineIndex: Int = 0,
)

private val PARAM_LINE = Regex("""^(\w+)\s*=\s*(.+?)\s*#\s*@param\s*(.*)$""")
private val TYPE = Regex("""type\s*:\s*"(\w+)"""")
private val MIN = Regex("""min\s*:\s*(-?[\d.]+)""")
private val MAX = Regex("""max\s*:\s*(-?[\d.]+)""")
private val STEP = Regex("""step\s*:\s*(-?[\d.]+)""")
private val OPTIONS = Regex("""\[(.*?)]""")

fun parseParams(source: String): List<CellParam> {
    val result = mutableListOf<CellParam>()
    source.split("\n").forEachIndexed { lineIndex, line ->
        val match = PARAM_LINE.find(line) ?: return@forEachIndexed
        val (name, rawValue, annotation) = match.destructured
        val type = TYPE.find(annotation)?.groupValues?.get(1)
            ?: if (OPTIONS.containsMatchIn(annotation)) "dropdown" else "raw"
        val options = OPTIONS.find(annotation)?.groupValues?.get(1)
            ?.split(',')
            ?.map { it.trim().trim('"', '\'') }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        result += CellParam(
            name = name,
            type = type,
            rawValue = rawValue,
            displayValue = rawValue.trim('"', '\''),
            min = MIN.find(annotation)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0,
            max = MAX.find(annotation)?.groupValues?.get(1)?.toDoubleOrNull() ?: 100.0,
            step = STEP.find(annotation)?.groupValues?.get(1)?.toDoubleOrNull() ?: 1.0,
            options = options,
            lineIndex = lineIndex,
        )
    }
    return result
}

/** 只改写该行的字面量，保留 `#@param` 注释，保证再次解析仍然有效。 */
fun applyParam(source: String, param: CellParam, literal: String): String {
    val lines = source.split("\n").toMutableList()
    val line = lines.getOrNull(param.lineIndex) ?: return source
    val commentIndex = line.indexOf('#')
    val comment = if (commentIndex >= 0) line.substring(commentIndex) else ""
    lines[param.lineIndex] = "${param.name} = $literal  $comment".trimEnd()
    return lines.joinToString("\n")
}

@Composable
fun ParamForm(
    params: List<CellParam>,
    onValueChange: (CellParam, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (params.isEmpty()) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "表单参数",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            params.forEach { param ->
                ParamRow(param, onValueChange)
            }
        }
    }
}

@Composable
private fun ParamRow(param: CellParam, onValueChange: (CellParam, String) -> Unit) {
    when (param.type) {
        "slider" -> {
            var value by remember(param.rawValue) {
                mutableFloatStateOf(param.displayValue.toFloatOrNull() ?: param.min.toFloat())
            }
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(param.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        if (param.step >= 1) value.toInt().toString() else "%.2f".format(value),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Slider(
                    value = value,
                    onValueChange = { value = it },
                    valueRange = param.min.toFloat()..param.max.toFloat(),
                    steps = if (param.step >= 1) (((param.max - param.min) / param.step).toInt() - 1).coerceIn(0, 50) else 0,
                    onValueChangeFinished = {
                        val literal = if (param.step >= 1) value.toInt().toString() else value.toString()
                        onValueChange(param, literal)
                    },
                )
            }
        }

        "boolean" -> Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(param.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Switch(
                checked = param.displayValue.equals("true", true),
                onCheckedChange = { onValueChange(param, if (it) "True" else "False") },
            )
        }

        "dropdown" -> Column {
            Text(param.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                param.options.forEach { option ->
                    FilterChip(
                        selected = option == param.displayValue,
                        onClick = { onValueChange(param, "\"$option\"") },
                        label = { Text(option) },
                    )
                }
            }
        }

        else -> {
            var text by remember(param.rawValue) { mutableStateOf(param.displayValue) }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(param.name) },
                singleLine = true,
                trailingIcon = {
                    Text(
                        "应用",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .clickableText { onValueChange(param, "\"$text\"") },
                    )
                },
            )
        }
    }
}

private fun Modifier.clickableText(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)
