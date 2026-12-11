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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.colabnative.core.designsystem.ColabColors
import dev.colabnative.core.designsystem.StatusPill
import dev.colabnative.core.designsystem.Tone
import dev.colabnative.core.storage.DriveFile
import dev.colabnative.core.storage.LocalNotebook
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val timeFormat = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)

/**
 * 首页 = 网页版 Colab 的文件列表：
 * 新建 / 上传 / Google 云端硬盘 / 示例，选中后才进入 Notebook 编辑器。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotebookHomeScreen(
    accountLabel: String?,
    signedIn: Boolean,
    notebooks: List<LocalNotebook>,
    driveFiles: List<DriveFile>,
    driveLoading: Boolean,
    driveError: String?,
    onRefreshDrive: () -> Unit,
    onOpenLocal: (LocalNotebook) -> Unit,
    onOpenDrive: (DriveFile) -> Unit,
    onNewNotebook: (String) -> Unit,
    onUpload: () -> Unit,
    onDeleteLocal: (LocalNotebook) -> Unit,
    onRenameLocal: (LocalNotebook, String) -> Unit,
    onOpenSample: (SampleNotebook) -> Unit,
    onSignIn: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var filter by remember { mutableStateOf(HomeFilter.All) }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var showNewDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<LocalNotebook?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Colab 原生", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (signedIn) accountLabel ?: "已登录" else "本地模式 · 未登录",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { searchOpen = !searchOpen }) {
                        Icon(
                            if (searchOpen) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = "搜索",
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "设置")
                    }
                    Box(
                        Modifier
                            .padding(end = 12.dp)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable { if (!signedIn) onSignIn() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            accountLabel?.take(1)?.uppercase() ?: "G",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNewDialog = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("新建") },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                if (searchOpen) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("搜索笔记本名称") },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(
                        icon = Icons.Filled.Add,
                        title = "新建笔记本",
                        subtitle = "空白 Python 3",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        onClick = { showNewDialog = true },
                    )
                    QuickTile(
                        icon = Icons.Filled.UploadFile,
                        title = "上传",
                        subtitle = ".ipynb 文件",
                        tint = ColabColors.Success,
                        modifier = Modifier.weight(1f),
                        onClick = onUpload,
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(
                        icon = Icons.Filled.Cloud,
                        title = "Google 云端硬盘",
                        subtitle = if (signedIn) "浏览 Drive 中的 .ipynb" else "登录后可用",
                        tint = ColabColors.Warning,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (signedIn) {
                                filter = HomeFilter.Drive
                                onRefreshDrive()
                            } else {
                                onSignIn()
                            }
                        },
                    )
                    QuickTile(
                        icon = Icons.Filled.Description,
                        title = "示例",
                        subtitle = "开箱即用的模板",
                        tint = Color(0xFFD7AEFB),
                        modifier = Modifier.weight(1f),
                        onClick = { filter = HomeFilter.Samples },
                    )
                }
            }

            if (!signedIn) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("本地模式", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "可新建 / 上传 / 编辑笔记本；登录后才能申请 Colab 运行时并读写 Drive。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = onSignIn) { Text("登录") }
                        }
                    }
                }
            }

            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "最近打开的笔记本",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (filter == HomeFilter.Drive) {
                        IconButton(onClick = onRefreshDrive, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Refresh, contentDescription = "刷新", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HomeFilter.entries.forEach { item ->
                        FilterChip(
                            selected = filter == item,
                            onClick = {
                                filter = item
                                if (item == HomeFilter.Drive && signedIn) onRefreshDrive()
                            },
                            label = { Text(item.label) },
                        )
                    }
                }
            }

            when (filter) {
                HomeFilter.Samples -> {
                    items(SampleNotebooks.all, key = { it.fileName }) { sample ->
                        SampleRow(sample) { onOpenSample(sample) }
                    }
                }

                HomeFilter.Drive -> {
                    if (!signedIn) {
                        item {
                            EmptyStateBlock(
                                icon = Icons.Filled.Cloud,
                                title = "需要登录 Google 账号",
                                body = "Drive 使用 drive.file 权限，只能看到你在 Picker 里授权过的文件。",
                                actionText = "登录",
                                onAction = onSignIn,
                            )
                        }
                    } else if (driveLoading) {
                        item {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("正在读取 Drive…", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    } else {
                        driveError?.let { message ->
                            item { dev.colabnative.core.designsystem.InlineBanner(message, Tone.Danger) }
                        }
                        if (driveFiles.isEmpty()) {
                            item {
                                EmptyStateBlock(
                                    icon = Icons.Filled.Cloud,
                                    title = "Drive 里没有找到 .ipynb",
                                    body = "确认登录时授予了 Drive 权限，或先在网页版把笔记本保存到云端硬盘。",
                                    actionText = "刷新",
                                    onAction = onRefreshDrive,
                                )
                            }
                        }
                        items(driveFiles, key = { it.id }) { file ->
                            DriveRow(file) { onOpenDrive(file) }
                        }
                    }
                }

                else -> {
                    val visible = notebooks
                        .filter { filter != HomeFilter.Local || it.source != "drive" }
                        .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
                    if (visible.isEmpty()) {
                        item {
                            EmptyStateBlock(
                                icon = Icons.Filled.Description,
                                title = if (query.isBlank()) "还没有笔记本" else "没有匹配的笔记本",
                                body = if (query.isBlank()) "点右下角「新建」，或从本机上传一个 .ipynb。" else "换个关键词试试。",
                                actionText = if (query.isBlank()) "新建笔记本" else null,
                                onAction = { showNewDialog = true },
                            )
                        }
                    }
                    items(visible, key = { it.id }) { notebook ->
                        LocalRow(
                            notebook = notebook,
                            onClick = { onOpenLocal(notebook) },
                            onRename = { renameTarget = notebook },
                            onDelete = { onDeleteLocal(notebook) },
                        )
                    }
                }
            }

            if (filter == HomeFilter.All || filter == HomeFilter.Local) {
                item {
                    Text(
                        "示例",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                items(SampleNotebooks.all, key = { "sample-${it.fileName}" }) { sample ->
                    SampleRow(sample) { onOpenSample(sample) }
                }
            }
        }
    }

    if (showNewDialog) {
        NameDialog(
            title = "新建笔记本",
            initial = "未命名.ipynb",
            confirmLabel = "创建",
            onDismiss = { showNewDialog = false },
            onConfirm = { name ->
                showNewDialog = false
                onNewNotebook(name)
            },
        )
    }

    renameTarget?.let { target ->
        NameDialog(
            title = "重命名",
            initial = target.name,
            confirmLabel = "保存",
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                renameTarget = null
                onRenameLocal(target, name)
            },
        )
    }
}

private enum class HomeFilter(val label: String) {
    All("全部"),
    Local("本机"),
    Drive("Google Drive"),
    Samples("示例"),
}

@Composable
private fun QuickTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .height(84.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, Modifier.size(17.dp), tint = tint)
            }
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LocalRow(
    notebook: LocalNotebook,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NotebookIcon(if (notebook.source == "drive") Icons.Filled.Cloud else Icons.Filled.Description)
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    notebook.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append(if (notebook.source == "drive") "Google 云端硬盘" else "本机")
                        append(" · ")
                        append(timeFormat.format(Date(notebook.updatedAt)))
                        if (notebook.sizeBytes > 0) {
                            append(" · ")
                            append(formatSize(notebook.sizeBytes))
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("重命名") },
                        leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, null) },
                        onClick = {
                            menu = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("删除") },
                        leadingIcon = { Icon(Icons.Filled.Delete, null, tint = ColabColors.Danger) },
                        onClick = {
                            menu = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DriveRow(file: DriveFile, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NotebookIcon(Icons.Filled.Cloud, tint = ColabColors.Warning)
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    file.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append("Google 云端硬盘")
                        if (file.modifiedTime.isNotBlank()) {
                            append(" · ")
                            append(file.modifiedTime.take(10))
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusPill("云端", Tone.Info)
        }
    }
}

@Composable
private fun SampleRow(sample: SampleNotebook, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NotebookIcon(Icons.Filled.Description, tint = Color(0xFFD7AEFB))
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(sample.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(
                    sample.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "打开",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun NotebookIcon(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.primary) {
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(19.dp), tint = tint)
    }
}

@Composable
private fun EmptyStateBlock(
    icon: ImageVector,
    title: String,
    body: String,
    actionText: String?,
    onAction: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(
            body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        if (actionText != null) {
            TextButton(onClick = onAction) { Text(actionText) }
        }
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                label = { Text("文件名") },
                shape = RoundedCornerShape(12.dp),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val name = value.trim().ifBlank { "未命名.ipynb" }.let {
                        if (it.endsWith(".ipynb")) it else "$it.ipynb"
                    }
                    onConfirm(name)
                },
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.CHINA, "%.1f MB", bytes / 1024f / 1024f)
    bytes >= 1024 -> String.format(Locale.CHINA, "%.0f KB", bytes / 1024f)
    else -> "$bytes B"
}
