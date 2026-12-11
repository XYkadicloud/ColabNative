package dev.colabnative.feature.notebook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colabnative.core.jupyter.JupyterHttpException
import dev.colabnative.core.jupyter.RuntimeSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class FileEntryUi(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val modified: String,
)

data class FilesUiState(
    val path: String = "",
    val entries: List<FileEntryUi> = emptyList(),
    val loading: Boolean = false,
    val progress: String? = null,
    val error: String? = null,
)

/** 运行时 /content 文件管理：浏览、新建目录、上传（50MB 分片）、下载（Range 续传）、删除。 */
class FilesViewModel(
    private val sessions: RuntimeSessionManager,
) : ViewModel() {

    private val _state = MutableStateFlow(FilesUiState())
    val state: StateFlow<FilesUiState> = _state.asStateFlow()

    fun refresh(path: String = _state.value.path) {
        val rest = sessions.active.value?.rest
        if (rest == null) {
            _state.update { it.copy(error = "尚未连接运行时", loading = false) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null, path = path) }
            runCatching { rest.listContents(path) }
                .onSuccess { listing ->
                    _state.update { current ->
                        current.copy(
                            loading = false,
                            entries = listing.content
                                .map { FileEntryUi(it.name, it.path, it.isDirectory, it.size, it.lastModified) }
                                .sortedWith(compareByDescending<FileEntryUi> { it.isDirectory }.thenBy { it.name }),
                        )
                    }
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = friendly(e)) } }
        }
    }

    fun open(entry: FileEntryUi) {
        if (entry.isDirectory) refresh(entry.path)
    }

    fun up() {
        val current = _state.value.path.trim('/')
        if (current.isEmpty()) return
        refresh(current.substringBeforeLast('/', ""))
    }

    fun createFolder(name: String) {
        val rest = sessions.active.value?.rest ?: return
        val path = listOf(_state.value.path.trim('/'), name).filter { it.isNotBlank() }.joinToString("/")
        viewModelScope.launch {
            _state.update { it.copy(progress = "正在创建目录…") }
            runCatching { rest.createDirectory(path) }
                .onSuccess { _state.update { s -> s.copy(progress = null) }; refresh() }
                .onFailure { e -> _state.update { s -> s.copy(progress = null, error = friendly(e)) } }
        }
    }

    fun delete(entry: FileEntryUi) {
        val rest = sessions.active.value?.rest ?: return
        viewModelScope.launch {
            _state.update { it.copy(progress = "正在删除 ${entry.name}…") }
            runCatching { rest.deletePath(entry.path) }
                .onSuccess { _state.update { s -> s.copy(progress = null) }; refresh() }
                .onFailure { e -> _state.update { s -> s.copy(progress = null, error = friendly(e)) } }
        }
    }

    fun upload(name: String, bytes: ByteArray) {
        val rest = sessions.active.value?.rest ?: return
        val path = listOf(_state.value.path.trim('/'), name).filter { it.isNotBlank() }.joinToString("/")
        viewModelScope.launch {
            _state.update { it.copy(progress = "上传中 0%") }
            runCatching {
                rest.uploadFile(path, bytes) { fraction ->
                    _state.update { it.copy(progress = "上传中 ${(fraction * 100).toInt()}%") }
                }
            }.onSuccess {
                _state.update { s -> s.copy(progress = null) }
                refresh()
            }.onFailure { e ->
                _state.update { s -> s.copy(progress = null, error = friendly(e)) }
            }
        }
    }

    fun download(entry: FileEntryUi, targetDir: File) {
        val rest = sessions.active.value?.rest ?: return
        viewModelScope.launch {
            _state.update { it.copy(progress = "下载 ${entry.name}…") }
            runCatching {
                withContext(Dispatchers.IO) {
                    val dest = File(targetDir, entry.name)
                    rest.downloadFile(entry.path, dest) { downloaded ->
                        val percent = if (entry.size > 0) (downloaded * 100 / entry.size).toInt() else 0
                        _state.update { it.copy(progress = "下载中 $percent%") }
                    }
                    dest.absolutePath
                }
            }.onSuccess { path ->
                _state.update { it.copy(progress = "已保存到 $path") }
            }.onFailure { e ->
                _state.update { it.copy(progress = null, error = friendly(e)) }
            }
        }
    }

    fun clearMessage() {
        _state.update { it.copy(error = null, progress = null) }
    }

    private fun friendly(t: Throwable): String = when (t) {
        is JupyterHttpException -> when (t.code) {
            404 -> "路径不存在，或 Proxy Token 已过期（可回算力页刷新）"
            403 -> "没有权限访问该路径"
            else -> "请求失败 HTTP ${t.code}"
        }
        else -> t.message ?: "未知错误"
    }

    companion object {
        fun factory(sessions: RuntimeSessionManager) = viewModelFactory {
            initializer { FilesViewModel(sessions) }
        }
    }
}
