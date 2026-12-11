package dev.colabnative.feature.aisecrets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.colabnative.core.designsystem.MonoStyle
import kotlinx.coroutines.launch

/**
 * 原生 AI 面板：解释报错 / 优化代码 / 生成代码，结果可一键插入新单元格。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantSheet(
    assistant: AiAssistant,
    cellCode: String?,
    errorTrace: String?,
    onDismiss: () -> Unit,
    onInsertCode: (String) -> Unit,
) {
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun ask(prompt: String) {
        loading = true
        error = null
        scope.launch {
            assistant.ask(prompt, cellCode, errorTrace)
                .onSuccess { answer = it }
                .onFailure { error = it.message }
            loading = false
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("AI 编程助手", style = MaterialTheme.typography.titleLarge)
            Text(
                "使用你自己的 Gemini API Key，只发送当前单元与报错堆栈。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { ask("解释这个报错并给出最小修复方案") }, label = { Text("解释报错") })
                AssistChip(onClick = { ask("优化这段代码的性能与可读性") }, label = { Text("优化代码") })
            }

            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("描述你的需求") },
                minLines = 2,
                maxLines = 4,
            )

            Button(
                onClick = { ask(question.ifBlank { "解释当前单元格的作用" }) },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (loading) {
                    CircularProgressIndicator(Modifier.padding(end = 8.dp), strokeWidth = 2.dp)
                }
                Text(if (loading) "思考中…" else "提问")
            }

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            answer?.let { text ->
                Text("回答", style = MaterialTheme.typography.titleMedium)
                Text(
                    text,
                    style = MonoStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onInsertCode(extractCode(text)) }) { Text("插入为单元格") }
                    TextButton(onClick = { answer = null }) { Text("清除") }
                }
            }
        }
    }
}

/** 优先取第一个 ``` 代码块，没有则整段插入。 */
fun extractCode(answer: String): String {
    val start = answer.indexOf("```")
    if (start < 0) return answer.trim()
    val afterFence = answer.indexOf('\n', start).let { if (it < 0) return answer.trim() else it + 1 }
    val end = answer.indexOf("```", afterFence)
    return if (end < 0) answer.substring(afterFence).trim() else answer.substring(afterFence, end).trim()
}
