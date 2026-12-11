package dev.colabnative.feature.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Power
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colabnative.core.designsystem.StatusPill
import dev.colabnative.core.designsystem.Tone
import dev.colabnative.core.designsystem.ansiToAnnotatedString

/** 原生 Linux 终端：WebSocket PTY + ANSI 渲染 + 手机端快捷键条。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(viewModel: TerminalViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { viewModel.connect() }
    LaunchedEffect(state.lines.size) {
        if (state.lines.isNotEmpty()) listState.scrollToItem(state.lines.lastIndex)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("终端", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "  bash",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    StatusPill(
                        when {
                            state.connecting -> "连接中"
                            state.connected -> "已连接"
                            else -> "未连接"
                        },
                        if (state.connected) Tone.Success else Tone.Warning,
                    )
                    IconButton(onClick = viewModel::clear) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "清屏")
                    }
                    IconButton(onClick = { viewModel.disconnect(); viewModel.connect() }) {
                        Icon(Icons.Filled.Power, contentDescription = "重连")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color(0xFF101114)),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
            ) {
                itemsIndexed(state.lines) { _, line ->
                    Text(
                        ansiToAnnotatedString(line.ifEmpty { " " }, Color(0xFFE8EAED)),
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        ),
                        softWrap = false,
                    )
                }
            }

            state.error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TerminalKey.entries.forEach { key ->
                    Surface(
                        modifier = Modifier.clickable { viewModel.sendKey(key) },
                        color = Color(0xFF2A2B2D),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            key.label,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFFE8EAED),
                        )
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1B1C1F))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("$ ", color = Color(0xFF81C995), fontFamily = FontFamily.Monospace)
                BasicTextField(
                    value = input,
                    onValueChange = { next ->
                        when {
                            next.length > input.length -> viewModel.send(next.substring(input.length))
                            next.length < input.length -> viewModel.send("\u007F".repeat(input.length - next.length))
                        }
                        input = ""
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp),
                    textStyle = TextStyle(
                        color = Color(0xFFE8EAED),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { viewModel.send("\r") }),
                    decorationBox = { inner ->
                        if (input.isEmpty()) {
                            Text("输入命令，回车执行", color = Color(0xFF5F6368), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                        }
                        inner()
                    },
                )
                TextButton(onClick = { viewModel.send("\r") }) {
                    Text("发送", color = Color(0xFF8AB4F8))
                }
            }
        }
    }
}
