package dev.colabnative.feature.notebook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colabnative.core.designsystem.ColabColors
import dev.colabnative.core.designsystem.MonoStyle
import dev.colabnative.core.designsystem.StatusPill
import dev.colabnative.core.designsystem.Tone
import dev.colabnative.core.storage.DriveFile
import dev.colabnative.feature.aisecrets.AiAssistant
import dev.colabnative.feature.aisecrets.AiAssistantSheet

/**
 * 原生 Notebook 编辑器：单元格增删改、运行、运行全部、中断、重启、
 * #@param 表单、Markdown/公式、富媒体输出、AI 助手、Drive 同步。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotebookScreen(
    viewModel: NotebookViewModel,
    assistant: AiAssistant,
    onBack: () -> Unit,
    onOpenLocalFile: () -> Unit,
    onSaveLocalFile: (String) -> Unit,
    onSaveToLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRuntime: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showMenu by remember { mutableStateOf(false) }
    var showAi by remember { mutableStateOf(false) }
    var showDrive by remember { mutableStateOf(false) }
    var editingMarkdown by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(state.title, style = MaterialTheme.typography.titleMedium)
                            if (state.dirty) {
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .background(ColabColors.Warning, CircleShape),
                                )
                            }
                        }
                        Text(
                            buildString {
                                append(state.runtimeLabel ?: "未连接运行时")
                                append(" · ")
                                append(state.kernelState)
                                if (state.runningCount > 0) append(" · ${state.runningCount} 个单元执行中")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回文件列表")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::runAll) {
                        Icon(Icons.Filled.PlaylistPlay, contentDescription = "运行全部")
                    }
                    IconButton(onClick = viewModel::interrupt) {
                        Icon(Icons.Filled.Stop, contentDescription = "中断")
                    }
                    IconButton(onClick = onSaveToLibrary) {
                        Icon(Icons.Filled.Save, contentDescription = "保存到本机")
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(text = { Text("返回文件列表") }, onClick = {
                                showMenu = false
                                onBack()
                            })
                            DropdownMenuItem(text = { Text("新建空白 Notebook") }, onClick = {
                                showMenu = false
                                viewModel.newNotebook()
                            })
                            DropdownMenuItem(text = { Text("从本机导入 .ipynb") }, onClick = {
                                showMenu = false
                                onOpenLocalFile()
                            })
                            DropdownMenuItem(text = { Text("导出到本机文件") }, onClick = {
                                showMenu = false
                                onSaveLocalFile(viewModel.documentJson())
                            })
                            DropdownMenuItem(text = { Text("从 Google Drive 打开") }, onClick = {
                                showMenu = false
                                showDrive = true
                                viewModel.refreshDriveFiles()
                            })
                            DropdownMenuItem(text = { Text("保存到 Google Drive") }, onClick = {
                                showMenu = false
                                viewModel.saveToDrive()
                            })
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text("重启内核") }, onClick = {
                                showMenu = false
                                viewModel.restartKernel()
                            })
                            DropdownMenuItem(text = { Text("AI 助手") }, onClick = {
                                showMenu = false
                                showAi = true
                            })
                            DropdownMenuItem(text = { Text("设置 / 密钥") }, onClick = {
                                showMenu = false
                                onOpenSettings()
                            })
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.addCell(state.selectedCellId) },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("单元格") },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    AssistChip(
                        onClick = { viewModel.addCell(state.selectedCellId, "code") },
                        label = { Text("+ 代码") },
                    )
                }
                item {
                    AssistChip(
                        onClick = { viewModel.addCell(state.selectedCellId, "markdown") },
                        label = { Text("+ 文本") },
                    )
                }
                item {
                    AssistChip(onClick = viewModel::runAll, label = { Text("运行全部") })
                }
                item {
                    AssistChip(onClick = { showAi = true }, label = { Text("AI 助手") })
                }
                item {
                    AssistChip(onClick = onSaveToLibrary, label = { Text("保存") })
                }
            }
            if (state.runtimeLabel == null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "本地编辑模式 · 未连接运行时",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onOpenRuntime) { Text("去连接") }
                }
            }
            if (state.runningCount > 0) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            state.error?.let { message ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            message,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::dismissError) { Text("知道了") }
                    }
                }
            }

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.cells, key = { it.id }) { cell ->
                    CellCard(
                        cell = cell,
                        selected = state.selectedCellId == cell.id,
                        editingMarkdown = editingMarkdown == cell.id,
                        onSelect = { viewModel.select(cell.id) },
                        onSourceChange = { viewModel.updateSource(cell.id, it) },
                        onRun = { viewModel.runCell(cell.id) },
                        onDelete = { viewModel.deleteCell(cell.id) },
                        onMove = { delta -> viewModel.moveCell(cell.id, delta) },
                        onToggleType = {
                            viewModel.setCellType(cell.id, if (cell.isCode) "markdown" else "code")
                            editingMarkdown = if (cell.isCode) cell.id else null
                        },
                        onEditMarkdown = { editingMarkdown = cell.id },
                        onDoneMarkdown = { editingMarkdown = null },
                        onParamChange = { param, literal -> viewModel.updateParam(cell.id, param, literal) },
                        onAskAi = {
                            viewModel.select(cell.id)
                            showAi = true
                        },
                    )
                }
            }
        }
    }

    state.inputRequest?.let { request ->
        var value by remember(request) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { viewModel.answerInput("") },
            title = { Text("内核请求输入") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(request.prompt.ifBlank { "请输入：" })
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        singleLine = true,
                        visualTransformation = if (request.password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { viewModel.answerInput(value) }),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.answerInput(value) }) { Text("发送") }
            },
        )
    }

    if (showAi) {
        val selected = state.cells.firstOrNull { it.id == state.selectedCellId }
        val trace = selected?.outputs?.filterIsInstance<OutputUi.Error>()?.lastOrNull()
            ?.let { it.traceback.joinToString("\n") }
        AiAssistantSheet(
            assistant = assistant,
            cellCode = selected?.source,
            errorTrace = trace,
            onDismiss = { showAi = false },
            onInsertCode = { code ->
                viewModel.insertGeneratedCode(code)
                showAi = false
            },
        )
    }

    if (showDrive) {
        DriveDialog(
            files = state.driveFiles,
            loading = state.driveLoading,
            onRefresh = viewModel::refreshDriveFiles,
            onOpen = { file ->
                viewModel.openDriveFile(file)
                showDrive = false
            },
            onDismiss = { showDrive = false },
        )
    }
}

@Composable
private fun CellCard(
    cell: CellUi,
    selected: Boolean,
    editingMarkdown: Boolean,
    onSelect: () -> Unit,
    onSourceChange: (String) -> Unit,
    onRun: () -> Unit,
    onDelete: () -> Unit,
    onMove: (Int) -> Unit,
    onToggleType: () -> Unit,
    onEditMarkdown: () -> Unit,
    onDoneMarkdown: () -> Unit,
    onParamChange: (CellParam, String) -> Unit,
    onAskAi: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val params = remember(cell.source) { if (cell.isCode) parseParams(cell.source) else emptyList() }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        tonalElevation = if (selected) 2.dp else 0.dp,
        shadowElevation = if (selected) 2.dp else 0.dp,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        cell.running -> "In [*]"
                        cell.executionCount != null -> "In [${cell.executionCount}]"
                        cell.isMarkdown -> "MD"
                        else -> "In [ ]"
                    },
                    style = MonoStyle,
                    color = if (cell.running) ColabColors.Info else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(10.dp))
                StatusPill(
                    when (cell.cellType) {
                        "code" -> "代码"
                        "markdown" -> "Markdown"
                        else -> "原始"
                    },
                    Tone.Neutral,
                )
                Spacer(Modifier.weight(1f))
                if (cell.isCode) {
                    IconButton(onClick = onRun, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "运行", tint = ColabColors.Success)
                    }
                }
                IconButton(onClick = onAskAi, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = "AI", tint = MaterialTheme.colorScheme.primary)
                }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "单元格菜单")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(if (cell.isCode) "转为 Markdown" else "转为代码") }, onClick = {
                            menu = false
                            onToggleType()
                        })
                        DropdownMenuItem(text = { Text("上移") }, leadingIcon = { Icon(Icons.Filled.ArrowUpward, null) }, onClick = {
                            menu = false
                            onMove(-1)
                        })
                        DropdownMenuItem(text = { Text("下移") }, leadingIcon = { Icon(Icons.Filled.ArrowDownward, null) }, onClick = {
                            menu = false
                            onMove(1)
                        })
                        DropdownMenuItem(text = { Text("删除") }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = {
                            menu = false
                            onDelete()
                        })
                    }
                }
            }

            if (cell.isMarkdown && !editingMarkdown) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
                    if (cell.source.isBlank()) {
                        Text("空 Markdown 单元格，点击编辑", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        MarkdownView(cell.source)
                    }
                }
                TextButton(onClick = onEditMarkdown) { Text("编辑") }
            } else {
                if (params.isNotEmpty()) {
                    ParamForm(params = params, onValueChange = onParamChange)
                }
                CodeEditor(
                    value = cell.source,
                    onValueChange = onSourceChange,
                    minHeight = if (cell.isCode) 84 else 60,
                )
                if (cell.isMarkdown) {
                    TextButton(onClick = onDoneMarkdown) { Text("完成编辑") }
                }
            }

            if (cell.outputs.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 2.dp))
                CellOutputs(cell.outputs)
            }
        }
    }
}

@Composable
private fun DriveDialog(
    files: List<DriveFile>,
    loading: Boolean,
    onRefresh: () -> Unit,
    onOpen: (DriveFile) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Google Drive") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (loading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("正在读取…")
                    }
                }
                if (files.isEmpty() && !loading) {
                    Text(
                        "没有找到 .ipynb。请确认登录时授予了 drive.file 权限，并先在 Drive 中创建过文件。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                LazyColumn(Modifier.height(280.dp)) {
                    items(files, key = { it.id }) { file ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onOpen(file) }
                                .padding(vertical = 10.dp),
                        ) {
                            Text(file.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                file.modifiedTime.take(19).replace("T", " "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onRefresh) { Text("刷新") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
