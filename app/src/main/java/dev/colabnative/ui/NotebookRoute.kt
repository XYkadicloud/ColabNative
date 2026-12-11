package dev.colabnative.ui

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.colabnative.AppContainer
import dev.colabnative.core.jupyter.NotebookCell
import dev.colabnative.core.jupyter.NotebookCodec
import dev.colabnative.core.jupyter.NotebookDocument
import dev.colabnative.core.storage.DriveFile
import dev.colabnative.core.storage.LocalNotebook
import dev.colabnative.core.storage.LocalNotebookStore
import dev.colabnative.feature.notebook.NotebookHomeScreen
import dev.colabnative.feature.notebook.NotebookScreen
import dev.colabnative.feature.notebook.NotebookViewModel
import dev.colabnative.feature.notebook.SampleNotebook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 文件列表（首页）→ 编辑器 的两级导航。
 *
 * 首页对应网页版 Colab 的「最近打开的笔记本」：新建 / 上传 / Google 云端硬盘 / 示例，
 * 只有选中一个 notebook 之后才进入编辑器。
 */
@Composable
fun NotebookRoute(
    container: AppContainer,
    viewModel: NotebookViewModel,
    signedIn: Boolean,
    accountLabel: String?,
    onOpenSettings: () -> Unit,
    onSignIn: () -> Unit,
    onOpenRuntime: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { LocalNotebookStore(context) }

    var notebooks by remember { mutableStateOf<List<LocalNotebook>>(emptyList()) }
    var editing by remember { mutableStateOf<LocalNotebook?>(null) }
    var driveFiles by remember { mutableStateOf<List<DriveFile>>(emptyList()) }
    var driveLoading by remember { mutableStateOf(false) }
    var driveError by remember { mutableStateOf<String?>(null) }
    var pendingSave by remember { mutableStateOf<String?>(null) }

    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    fun refreshLocal() {
        notebooks = store.list()
    }

    LaunchedEffect(Unit) { refreshLocal() }

    fun openLocal(notebook: LocalNotebook) {
        val text = store.read(notebook.id)
        if (text == null) {
            toast("文件已不存在")
            refreshLocal()
            return
        }
        viewModel.loadFromJson(text, notebook.name)
        editing = notebook
    }

    fun saveCurrent(): LocalNotebook? {
        val current = editing ?: return null
        val json = viewModel.documentJson()
        val title = viewModel.state.value.title
        val saved = store.update(current.id, json, title) ?: return null
        viewModel.markSaved(saved.name)
        editing = saved
        refreshLocal()
        return saved
    }

    fun closeEditor() {
        runCatching { saveCurrent() }
        editing = null
        refreshLocal()
    }

    // 编辑期间每 3 秒静默落盘，等价网页版的自动保存。
    LaunchedEffect(editing?.id) {
        if (editing == null) return@LaunchedEffect
        while (isActive) {
            delay(3000)
            val target = editing ?: break
            if (viewModel.state.value.dirty) {
                val json = viewModel.documentJson()
                val title = viewModel.state.value.title
                val saved = runCatching {
                    withContext(Dispatchers.IO) { store.update(target.id, json, title) }
                }.getOrNull()
                if (saved != null) {
                    viewModel.markSaved(saved.name)
                    editing = saved
                    refreshLocal()
                }
            }
        }
    }

    BackHandler(enabled = editing != null) { closeEditor() }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val payload = withContext(Dispatchers.IO) {
                runCatching {
                    val name = queryDisplayName(context, uri) ?: "imported.ipynb"
                    val text = context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        .orEmpty()
                    NotebookCodec.parse(text)
                    name to text
                }
            }
            payload.onSuccess { (name, text) ->
                val created = withContext(Dispatchers.IO) { store.create(name, text) }
                refreshLocal()
                openLocal(created)
                toast("已导入 $name")
            }.onFailure {
                toast("不是有效的 .ipynb：${it.message}")
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-ipynb+json"),
    ) { uri ->
        val json = pendingSave
        if (uri == null || json == null) return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                }
            }
            toast("已导出到本机")
            pendingSave = null
        }
    }

    fun loadDrive() {
        if (!signedIn) return
        scope.launch {
            driveLoading = true
            driveError = null
            container.drive.listNotebooks()
                .onSuccess { driveFiles = it }
                .onFailure { driveError = "Drive 读取失败：${it.message}" }
            driveLoading = false
        }
    }

    fun openDrive(file: DriveFile) {
        scope.launch {
            driveLoading = true
            driveError = null
            container.drive.downloadText(file.id)
                .onSuccess { text ->
                    val local = withContext(Dispatchers.IO) { store.importDrive(file, text) }
                    refreshLocal()
                    openLocal(local)
                }
                .onFailure {
                    driveError = "Drive 下载失败：${it.message}"
                    toast(driveError!!)
                }
            driveLoading = false
        }
    }

    fun createNotebook(name: String) {
        scope.launch {
            val json = NotebookCodec.serialize(
                NotebookDocument(cells = listOf(NotebookCell.code(""))),
            )
            val created = withContext(Dispatchers.IO) { store.create(name, json) }
            refreshLocal()
            openLocal(created)
        }
    }

    fun openSample(sample: SampleNotebook) {
        scope.launch {
            val existing = withContext(Dispatchers.IO) { store.findByName(sample.fileName) }
            val local = existing ?: withContext(Dispatchers.IO) {
                store.create(sample.fileName, sample.build(), source = "sample")
            }
            refreshLocal()
            openLocal(local)
        }
    }

    val current = editing
    if (current == null) {
        NotebookHomeScreen(
            accountLabel = accountLabel,
            signedIn = signedIn,
            notebooks = notebooks,
            driveFiles = driveFiles,
            driveLoading = driveLoading,
            driveError = driveError,
            onRefreshDrive = ::loadDrive,
            onOpenLocal = ::openLocal,
            onOpenDrive = ::openDrive,
            onNewNotebook = ::createNotebook,
            onUpload = {
                openLauncher.launch(
                    arrayOf("application/json", "application/x-ipynb+json", "text/plain", "*/*"),
                )
            },
            onDeleteLocal = { notebook ->
                scope.launch {
                    withContext(Dispatchers.IO) { store.delete(notebook.id) }
                    refreshLocal()
                    toast("已删除 ${notebook.name}")
                }
            },
            onRenameLocal = { notebook, name ->
                scope.launch {
                    withContext(Dispatchers.IO) { store.rename(notebook.id, name) }
                    refreshLocal()
                    if (editing?.id == notebook.id) viewModel.markSaved(name)
                }
            },
            onOpenSample = ::openSample,
            onSignIn = onSignIn,
            onOpenSettings = onOpenSettings,
        )
    } else {
        NotebookScreen(
            viewModel = viewModel,
            assistant = container.ai,
            onBack = ::closeEditor,
            onOpenLocalFile = {
                openLauncher.launch(
                    arrayOf("application/json", "application/x-ipynb+json", "text/plain", "*/*"),
                )
            },
            onSaveLocalFile = { json ->
                pendingSave = json
                exportLauncher.launch(viewModel.state.value.title)
            },
            onSaveToLibrary = {
                scope.launch {
                    val target = editing
                    if (target == null) {
                        toast("保存失败")
                    } else {
                        val json = viewModel.documentJson()
                        val title = viewModel.state.value.title
                        val saved = withContext(Dispatchers.IO) { store.update(target.id, json, title) }
                        if (saved != null) {
                            viewModel.markSaved(saved.name)
                            editing = saved
                            refreshLocal()
                            toast("已保存到本机")
                        } else {
                            toast("保存失败")
                        }
                    }
                }
            },
            onOpenSettings = onOpenSettings,
            onOpenRuntime = onOpenRuntime,
        )
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    if (uri.scheme == "file") return uri.lastPathSegment
    return runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()
}
