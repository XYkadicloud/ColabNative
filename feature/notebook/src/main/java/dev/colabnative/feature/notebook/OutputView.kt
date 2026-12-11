package dev.colabnative.feature.notebook

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.colabnative.core.designsystem.ColabColors
import dev.colabnative.core.designsystem.ansiToAnnotatedString
import dev.colabnative.core.designsystem.MonoStyle

/** 富媒体输出：ANSI 日志、PNG/JPEG 图表、HTML 降级文本、异常堆栈折叠。 */
@Composable
fun CellOutputs(outputs: List<OutputUi>, modifier: Modifier = Modifier) {
    if (outputs.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        outputs.forEach { output ->
            when (output) {
                is OutputUi.Text -> Text(
                    ansiToAnnotatedString(output.text.trimEnd(), MaterialTheme.colorScheme.onSurface),
                    style = MonoStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (output.stream == "stderr") MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            RoundedCornerShape(10.dp),
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )

                is OutputUi.Plain -> Text(
                    output.text.trimEnd(),
                    style = MonoStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                )

                is OutputUi.Image -> {
                    val bitmap = remember(output.base64) {
                        runCatching {
                            val bytes = Base64.decode(output.base64, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }.getOrNull()
                    }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "输出图像",
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.FillWidth,
                        )
                    } else {
                        Text("图片解码失败（${output.mime}）", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                is OutputUi.Html -> Text(
                    stripHtml(output.html),
                    style = MonoStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(10.dp),
                )

                is OutputUi.Error -> ErrorOutput(output)
            }
        }
    }
}

@Composable
private fun ErrorOutput(error: OutputUi.Error) {
    var expanded by remember { mutableStateOf(false) }
    val trace = error.traceback.joinToString("\n").ifBlank { "${error.ename}: ${error.evalue}" }
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .clickable { expanded = !expanded }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                error.ename.ifBlank { "Error" },
                style = MaterialTheme.typography.labelLarge,
                color = ColabColors.Danger,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (expanded) "收起" else "展开堆栈",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            error.evalue,
            style = MonoStyle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        AnimatedVisibility(visible = expanded) {
            Text(
                ansiToAnnotatedString(trace, MaterialTheme.colorScheme.onSurfaceVariant),
                style = MonoStyle,
            )
        }
    }
}

private fun stripHtml(html: String): String = html
    .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), "")
    .replace(Regex("(?i)<br\\s*/?>"), "\n")
    .replace(Regex("(?i)</(p|div|tr|li|h[1-6])>"), "\n")
    .replace(Regex("<[^>]+>"), "")
    .replace("&nbsp;", " ")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&amp;", "&")
    .trim()
