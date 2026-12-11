package dev.colabnative.feature.notebook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colabnative.core.jupyter.KernelEvent
import dev.colabnative.core.jupyter.NotebookCell
import dev.colabnative.core.jupyter.NotebookCodec
import dev.colabnative.core.jupyter.NotebookDocument
import dev.colabnative.core.jupyter.NotebookMetadata
import dev.colabnative.core.jupyter.RuntimeSessionManager
import dev.colabnative.core.storage.DriveFile
import dev.colabnative.core.storage.DriveRepository
import dev.colabnative.feature.aisecrets.SecretsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID

data class InputRequestUi(val prompt: String, val password: Boolean, val cellId: String?)

data class NotebookUiState(
    val title: String = "未命名.ipynb",
    val cells: List<CellUi> = emptyList(),
    val selectedCellId: String? = null,
    val runtimeLabel: String? = null,
    val kernelState: String = "未连接",
    val progress: String? = null,
    val error: String? = null,
    val inputRequest: InputRequestUi? = null,
    val dirty: Boolean = false,
    val driveFileId: String? = null,
    val driveFiles: List<DriveFile> = emptyList(),
    val driveLoading: Boolean = false,
) {
    val runningCount: Int get() = cells.count { it.running }
}

@OptIn(ExperimentalCoroutinesApi::class)
class NotebookViewModel(
    private val sessions: RuntimeSessionManager,
    private val drive: DriveRepository,
    private val secrets: SecretsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(NotebookUiState(cells = sampleNotebook()))
    val state: StateFlow<NotebookUiState> = _state.asStateFlow()

    private val runQueue = ArrayDeque<String>()
    private var runningAll = false
    private var injectedKernel: Any? = null

    init {
        viewModelScope.launch {
            sessions.active.collect { active ->
                _state.update {
                    it.copy(
                        runtimeLabel = active?.runtime?.acceleratorLabel,
                        kernelState = when {
                            active == null -> "未连接"
                            active.kernel.executionState == "busy" -> "执行中"
                            else -> "空闲"
                        },
                    )
                }
                if (active != null && injectedKernel !== active.kernel) {
                    injectedKernel = active.kernel
                    active.kernel.injectEnvironment(secrets.all())
                }
            }
        }

        viewModelScope.launch {
            sessions.active
                .flatMapLatest { it?.kernel?.events ?: kotlinx.coroutines.flow.emptyFlow() }
                .collect { event -> handleEvent(event) }
        }
    }

    // ---------- 编辑 ----------

    fun updateSource(cellId: String, source: String) {
        updateCell(cellId) { it.copy(source = source) }
    }

    fun updateParam(cellId: String, param: CellParam, literal: String) {
        val cell = cellOf(cellId) ?: return
        updateSource(cellId, applyParam(cell.source, param, literal))
    }

    fun setCellType(cellId: String, type: String) {
        updateCell(cellId) { it.copy(cellType = type) }
    }

    fun addCell(afterId: String? = null, type: String = "code") {
        val cell = CellUi(id = UUID.randomUUID().toString(), cellType = type, source = "")
        _state.update { current ->
            val index = current.cells.indexOfFirst { it.id == afterId }
            val target = if (index < 0) current.cells.size else index + 1
            current.copy(
                cells = current.cells.toMutableList().apply { add(target, cell) },
                selectedCellId = cell.id,
                dirty = true,
            )
        }
    }

    fun deleteCell(cellId: String) {
        _state.update { it.copy(cells = it.cells.filterNot { c -> c.id == cellId }, dirty = true) }
    }

    fun moveCell(cellId: String, delta: Int) {
        _state.update { current ->
            val from = current.cells.indexOfFirst { it.id == cellId }
            if (from < 0) return@update current
            val to = (from + delta).coerceIn(0, current.cells.lastIndex)
            val list = current.cells.toMutableList()
            list.add(to, list.removeAt(from))
            current.copy(cells = list, dirty = true)
        }
    }

    fun select(cellId: String) {
        _state.update { it.copy(selectedCellId = cellId) }
    }

    fun insertGeneratedCode(code: String) {
        val cell = CellUi(id = UUID.randomUUID().toString(), cellType = "code", source = code)
        _state.update { current ->
            val index = current.cells.indexOfFirst { it.id == current.selectedCellId }
            val target = if (index < 0) current.cells.size else index + 1
            current.copy(cells = current.cells.toMutableList().apply { add(target, cell) }, dirty = true)
        }
    }

    // ---------- 执行 ----------

    fun runCell(cellId: String) {
        val kernel = sessions.active.value?.kernel
        if (kernel == null) {
            _state.update { it.copy(error = "尚未连接运行时：请先到「算力」页申请或连接实例") }
            return
        }
        val cell = cellOf(cellId)?.takeIf { it.isCode } ?: return
        if (cell.source.isBlank()) return
        updateCell(cellId) { it.copy(outputs = emptyList(), running = true, executionCount = null) }
        kernel.execute(cellId, cell.source)
    }

    fun runAll() {
        if (sessions.active.value == null) {
            _state.update { it.copy(error = "尚未连接运行时：请先到「算力」页申请或连接实例") }
            return
        }
        runQueue.clear()
        runQueue.addAll(_state.value.cells.filter { it.isCode && it.source.isNotBlank() }.map { it.id })
        runningAll = true
        runNext()
    }

    fun interrupt() {
        runQueue.clear()
        runningAll = false
        sessions.active.value?.kernel?.interrupt(viewModelScope)
        _state.update { it.copy(cells = it.cells.map { c -> c.copy(running = false, queued = false) }) }
    }

    fun restartKernel() {
        runQueue.clear()
        runningAll = false
        sessions.active.value?.kernel?.restart(viewModelScope)
        _state.update {
            it.copy(
                cells = it.cells.map { c -> c.copy(running = false, queued = false, executionCount = null) },
                kernelState = "重启中",
            )
        }
    }

    fun answerInput(value: String) {
        sessions.active.value?.kernel?.sendInputReply(value)
        _state.update { it.copy(inputRequest = null) }
    }

    private fun runNext() {
        val next = runQueue.removeFirstOrNull()
        if (next == null) {
            runningAll = false
            return
        }
        runCell(next)
    }

    private fun handleEvent(event: KernelEvent) {
        when (event) {
            KernelEvent.Connected -> _state.update { it.copy(kernelState = "已连接") }
            is KernelEvent.Disconnected -> _state.update { it.copy(kernelState = "已断开", error = "内核连接中断：${event.reason}") }
            is KernelEvent.CellQueued -> updateCell(event.cellId) { it.copy(queued = true) }
            is KernelEvent.Status -> _state.update {
                it.copy(kernelState = if (event.executionState == "busy") "执行中" else "空闲")
            }
            is KernelEvent.Stream -> event.cellId?.let { id -> appendStream(id, event.name, event.text) }
            is KernelEvent.Result -> event.cellId?.let { id ->
                appendOutput(id, dataToOutput(event.data))
                updateCell(id) { it.copy(executionCount = event.executionCount ?: it.executionCount) }
            }
            is KernelEvent.DisplayData -> event.cellId?.let { id -> appendOutput(id, dataToOutput(event.data)) }
            is KernelEvent.Error -> event.cellId?.let { id ->
                appendOutput(id, OutputUi.Error(event.ename, event.evalue, event.traceback))
            }
            is KernelEvent.InputRequest -> _state.update {
                it.copy(inputRequest = InputRequestUi(event.prompt, event.password, event.cellId))
            }
            is KernelEvent.ExecutionDone -> {
                event.cellId?.let { id ->
                    if (id != SECRETS_CELL) {
                        updateCell(id) { it.copy(running = false, queued = false, executionCount = event.executionCount ?: it.executionCount) }
                    }
                }
                if (runningAll && event.cellId != SECRETS_CELL) runNext()
            }
            is KernelEvent.KernelRestarted -> _state.update {
                it.copy(
                    cells = it.cells.map { c -> c.copy(running = false, queued = false) },
                    kernelState = "已重启",
                    error = null,
                )
            }
            is KernelEvent.Failed -> _state.update { it.copy(error = event.message) }
            else -> Unit
        }
    }

    private fun appendStream(cellId: String, stream: String, text: String) {
        if (cellId == SECRETS_CELL) return
        updateCell(cellId) { cell ->
            val outputs = cell.outputs.toMutableList()
            val last = outputs.lastOrNull()
            if (last is OutputUi.Text && last.stream == stream) {
                outputs[outputs.lastIndex] = last.copy(text = (last.text + text).takeLast(MAX_OUTPUT_CHARS))
            } else {
                outputs += OutputUi.Text(text.takeLast(MAX_OUTPUT_CHARS), stream)
            }
            cell.copy(outputs = outputs)
        }
    }

    private fun appendOutput(cellId: String, output: OutputUi?) {
        if (output == null || cellId == SECRETS_CELL) return
        updateCell(cellId) { cell ->
            val outputs = cell.outputs.toMutableList()
            outputs += output
            cell.copy(outputs = outputs.takeLast(40))
        }
    }

    private fun dataToOutput(data: Map<String, kotlinx.serialization.json.JsonElement>): OutputUi? {
        val png = data["image/png"] ?: data["image/jpeg"]
        if (png != null) {
            return OutputUi.Image(
                (png as? JsonPrimitive)?.content.orEmpty(),
                if (data.containsKey("image/png")) "image/png" else "image/jpeg",
            )
        }
        data["text/html"]?.let { return OutputUi.Html((it as? JsonPrimitive)?.content.orEmpty()) }
        data["text/plain"]?.let { return OutputUi.Plain((it as? JsonPrimitive)?.content.orEmpty()) }
        data["text/markdown"]?.let { return OutputUi.Plain((it as? JsonPrimitive)?.content.orEmpty()) }
        return null
    }

    private fun updateCell(cellId: String, transform: (CellUi) -> CellUi) {
        _state.update { current ->
            current.copy(
                cells = current.cells.map { if (it.id == cellId) transform(it) else it },
                dirty = true,
            )
        }
    }

    private fun cellOf(cellId: String): CellUi? = _state.value.cells.firstOrNull { it.id == cellId }

    // ---------- 文件 ----------

    fun newNotebook() {
        _state.value = NotebookUiState(cells = sampleNotebook())
    }

    /** 空白笔记本：一个空代码单元，用于「新建」入口。 */
    fun newBlank(title: String = "未命名.ipynb") {
        _state.value = NotebookUiState(
            title = title,
            cells = listOf(CellUi(id = UUID.randomUUID().toString(), cellType = "code", source = "")),
        )
    }

    fun loadFromJson(text: String, title: String) {
        runCatching { NotebookCodec.parse(text) }
            .onSuccess { document ->
                _state.value = NotebookUiState(
                    title = title,
                    cells = document.cells.map { cell ->
                        CellUi(
                            id = cell.id,
                            cellType = cell.cellType,
                            source = cell.source,
                            outputs = cell.outputs.mapNotNull { it.toOutputUi() },
                            executionCount = cell.executionCount,
                        )
                    },
                    dirty = false,
                )
            }
            .onFailure { _state.update { s -> s.copy(error = "不是有效的 .ipynb 文件：${it.message}") } }
    }

    fun documentJson(): String = NotebookCodec.serialize(
        NotebookDocument(
            metadata = NotebookMetadata(),
            cells = _state.value.cells.map { cell ->
                NotebookCell(
                    id = cell.id,
                    cellType = cell.cellType,
                    source = cell.source,
                    outputs = cell.outputs.map { it.toCellOutput() },
                    executionCount = cell.executionCount,
                )
            },
        ),
    )

    fun markSaved(title: String) {
        _state.update { it.copy(title = title, dirty = false) }
    }

    fun refreshDriveFiles() {
        viewModelScope.launch {
            _state.update { it.copy(driveLoading = true) }
            drive.listNotebooks()
                .onSuccess { files -> _state.update { it.copy(driveFiles = files, driveLoading = false) } }
                .onFailure { e -> _state.update { it.copy(driveLoading = false, error = "Drive：${e.message}") } }
        }
    }

    fun openDriveFile(file: DriveFile) {
        viewModelScope.launch {
            _state.update { it.copy(driveLoading = true) }
            drive.downloadText(file.id)
                .onSuccess { text ->
                    loadFromJson(text, file.name)
                    _state.update { it.copy(driveFileId = file.id, driveLoading = false) }
                }
                .onFailure { e -> _state.update { it.copy(driveLoading = false, error = "Drive 读取失败：${e.message}") } }
        }
    }

    fun saveToDrive() {
        viewModelScope.launch {
            _state.update { it.copy(driveLoading = true, progress = "正在写入 Drive…") }
            val current = _state.value
            drive.uploadNotebook(current.driveFileId, current.title, documentJson())
                .onSuccess { id ->
                    _state.update { it.copy(driveFileId = id, driveLoading = false, progress = null, dirty = false) }
                }
                .onFailure { e -> _state.update { it.copy(driveLoading = false, progress = null, error = "Drive 保存失败：${e.message}") } }
        }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    companion object {
        private const val SECRETS_CELL = "__secrets__"
        private const val MAX_OUTPUT_CHARS = 200_000

        fun factory(
            sessions: RuntimeSessionManager,
            drive: DriveRepository,
            secrets: SecretsRepository,
        ) = viewModelFactory {
            initializer { NotebookViewModel(sessions, drive, secrets) }
        }

        private fun sampleNotebook(): List<CellUi> = listOf(
            CellUi(
                id = UUID.randomUUID().toString(),
                cellType = "markdown",
                source = """
                    # 欢迎使用 Colab 原生客户端
                    这是纯原生渲染的 Markdown：支持 **粗体**、*斜体*、`行内代码`、公式 ${'$'}E=mc^2${'$'}。

                    - 单元格可编辑、可运行、可中断
                    - 输出支持文本、图片、错误堆栈
                    - 下方表单由 `#@param` 自动生成
                """.trimIndent(),
            ),
            CellUi(
                id = UUID.randomUUID().toString(),
                cellType = "code",
                source = """
                    #@title 训练参数
                    epochs = 10  #@param {type:"slider", min:1, max:100, step:1}
                    learning_rate = 0.001  #@param {type:"number"}
                    use_gpu = true  #@param {type:"boolean"}
                    model = "lstm"  #@param ["lstm", "gru", "transformer"]

                    print(f"epochs={epochs}, lr={learning_rate}, gpu={use_gpu}, model={model}")
                """.trimIndent(),
            ),
            CellUi(
                id = UUID.randomUUID().toString(),
                cellType = "code",
                source = """
                    import sys
                    print("Python", sys.version.split()[0])
                    print("内核已就绪 ✅")
                """.trimIndent(),
            ),
        )
    }
}
