package dev.colabnative.core.jupyter

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 一个运行时对应一个内核会话：
 * - 通过 REST 复用 / 创建 session，拿到 kernel_id；
 * - 通过 WebSocket 连接 /api/kernels/{id}/channels，收发 Jupyter 消息；
 * - 用 msg_id → cellId 的映射，把 iopub 流式输出准确回填到发起执行的单元格。
 */
class KernelSession(
    private val httpClient: OkHttpClient,
    private val rest: JupyterRestClient,
    private val sessionId: String = UUID.randomUUID().toString(),
) {

    private val _events = MutableSharedFlow<KernelEvent>(
        replay = 0,
        extraBufferCapacity = 512,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<KernelEvent> = _events.asSharedFlow()

    private val pendingCells = ConcurrentHashMap<String, String>()
    private val connecting = AtomicBoolean(false)

    @Volatile
    private var socket: WebSocket? = null

    @Volatile
    var kernelId: String? = null
        private set

    @Volatile
    var executionState: String = "unknown"
        private set

    private var reconnectJob: Job? = null

    suspend fun ensureKernel(notebookPath: String = ""): Result<String> = runCatching {
        kernelId?.let { return@runCatching it }
        // 优先复用已有 session 的 kernel；没有则直接建 kernel（不依赖 Notebook 文件路径）
        val existing = rest.listSessions().firstOrNull { it.kernel != null }
        val id = existing?.kernel?.id
            ?: rest.createKernel().id.takeIf { it.isNotBlank() }
            ?: error("内核创建失败：服务端未返回 kernel id")
        kernelId = id
        id
    }

    fun connect(scope: CoroutineScope) {
        val id = kernelId ?: return
        if (socket != null || !connecting.compareAndSet(false, true)) return
        val request = rest.channelsRequest(id)
        socket = httpClient.newWebSocket(request, listener)
        if (reconnectJob?.isActive != true) {
            reconnectJob = scope.launch {
                while (true) {
                    delay(15_000)
                    if (socket == null && kernelId != null) {
                        connecting.set(false)
                        connect(scope)
                    }
                }
            }
        }
    }

    fun execute(cellId: String, code: String, silent: Boolean = false) {
        val message = JupyterCodec.encode(
            "execute_request",
            sessionId,
            buildJsonObject {
                put("code", code)
                put("silent", silent)
                put("store_history", !silent)
                put("user_expressions", buildJsonObject { })
                put("allow_stdin", true)
                put("stop_on_error", false)
            },
        )
        pendingCells[message.msgId] = cellId
        _events.tryEmit(KernelEvent.CellQueued(cellId))
        send(message.payload)
    }

    fun interrupt(scope: CoroutineScope) {
        val id = kernelId ?: return
        scope.launch {
            runCatching { rest.interruptKernel(id) }
                .onFailure { _events.tryEmit(KernelEvent.Failed("中断失败：${it.message}")) }
        }
    }

    fun restart(scope: CoroutineScope) {
        val id = kernelId ?: return
        scope.launch {
            runCatching { rest.restartKernel(id) }
                .onSuccess {
                    executionState = "starting"
                    _events.tryEmit(KernelEvent.KernelRestarted(null))
                }
                .onFailure { _events.tryEmit(KernelEvent.Failed("重启失败：${it.message}")) }
        }
    }

    fun sendInputReply(value: String) {
        val message = JupyterCodec.encode(
            "input_reply",
            sessionId,
            buildJsonObject { put("value", value) },
        )
        send(message.payload)
    }

    fun requestCompletion(code: String, cursorPos: Int) {
        val message = JupyterCodec.encode(
            "complete_request",
            sessionId,
            buildJsonObject {
                put("code", code)
                put("cursor_pos", cursorPos)
            },
        )
        send(message.payload)
    }

    fun inspect(code: String, cursorPos: Int) {
        val message = JupyterCodec.encode(
            "inspect_request",
            sessionId,
            buildJsonObject {
                put("code", code)
                put("cursor_pos", cursorPos)
                put("detail_level", 0)
            },
        )
        send(message.payload)
    }

    /** 新内核启动后注入 Secrets 环境变量（替代不可用的 userdata.get）。 */
    fun injectEnvironment(env: Map<String, String>) {
        if (env.isEmpty()) return
        val code = buildString {
            appendLine("import os")
            append("os.environ.update(")
            append(env.entries.joinToString(", ", "{" , "}") { (k, v) ->
                "\"${k.replace("\"", "\\\"")}\": \"${v.replace("\"", "\\\"")}\""
            })
            appendLine(")")
        }
        execute(cellId = "__secrets__", code = code, silent = true)
    }

    private fun send(payload: String) {
        val current = socket
        if (current == null || !current.send(payload)) {
            _events.tryEmit(KernelEvent.Failed("WebSocket 未连接，消息未发送"))
            val id = kernelId ?: return
            socket = null
            connecting.set(false)
            socket = httpClient.newWebSocket(rest.channelsRequest(id), listener)
            socket?.send(payload)
        }
    }

    fun close() {
        reconnectJob?.cancel()
        reconnectJob = null
        reconnectJob = null
        socket?.close(1000, "client closed")
        socket = null
        kernelId = null
        connecting.set(false)
    }

    private val listener = object : WebSocketListener() {

        override fun onOpen(webSocket: WebSocket, response: Response) {
            connecting.set(false)
            _events.tryEmit(KernelEvent.Connected)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val message = JupyterCodec.decode(text, "iopub") ?: return
            val parentId = message.parentHeader?.msg_id
            val cellId = parentId?.let { pendingCells[it] }
            val content = message.content

            when (message.header.msg_type) {
                "status" -> {
                    val state = JupyterCodec.textOf(content, "execution_state")
                    executionState = state
                    _events.tryEmit(KernelEvent.Status(state, cellId))
                }

                "stream" -> _events.tryEmit(
                    KernelEvent.Stream(cellId, JupyterCodec.textOf(content, "name"), JupyterCodec.textOf(content, "text")),
                )

                "execute_result" -> _events.tryEmit(
                    KernelEvent.Result(
                        cellId,
                        (content["data"] as? JsonObject).toMimeMap(),
                        JupyterCodec.intOf(content, "execution_count"),
                    ),
                )

                "display_data" -> _events.tryEmit(
                    KernelEvent.DisplayData(cellId, (content["data"] as? JsonObject).toMimeMap()),
                )

                "error" -> _events.tryEmit(
                    KernelEvent.Error(
                        cellId,
                        JupyterCodec.textOf(content, "ename"),
                        JupyterCodec.textOf(content, "evalue"),
                        (content["traceback"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.content } ?: emptyList(),
                    ),
                )

                "input_request" -> _events.tryEmit(
                    KernelEvent.InputRequest(
                        cellId,
                        JupyterCodec.textOf(content, "prompt"),
                        content["password"]?.jsonPrimitive?.content?.toBoolean() ?: false,
                    ),
                )

                "execute_reply" -> {
                    val count = JupyterCodec.intOf(content, "execution_count")
                    val ok = JupyterCodec.textOf(content, "status") == "ok"
                    if (parentId != null) pendingCells.remove(parentId)
                    _events.tryEmit(KernelEvent.ExecutionDone(cellId, count, ok))
                }

                "complete_reply" -> _events.tryEmit(
                    KernelEvent.Completion(
                        (content["matches"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.content } ?: emptyList(),
                        JupyterCodec.intOf(content, "cursor_start") ?: 0,
                        JupyterCodec.intOf(content, "cursor_end") ?: 0,
                    ),
                )
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            socket = null
            connecting.set(false)
            _events.tryEmit(KernelEvent.Disconnected(t.message ?: "连接中断"))
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            socket = null
            connecting.set(false)
            _events.tryEmit(KernelEvent.Disconnected(reason.ifBlank { "已断开" }))
        }
    }
}

private fun JsonObject?.toMimeMap(): Map<String, JsonElement> =
    this?.entries?.associate { (key, value) -> key to value } ?: emptyMap()
