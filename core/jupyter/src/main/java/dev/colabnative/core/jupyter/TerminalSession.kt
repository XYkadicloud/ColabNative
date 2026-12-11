package dev.colabnative.core.jupyter

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * Jupyter Terminal：POST /api/terminals 创建 PTY，再连 /terminals/websocket/{name}。
 * 协议是 JSON 数组：客户端发 ["stdin", "ls\n"] / ["resize", cols, rows]，
 * 服务端推 ["stdout", "..."]。
 */
class TerminalSession(
    private val httpClient: OkHttpClient,
    private val rest: JupyterRestClient,
) {

    private val _output = MutableSharedFlow<String>(
        replay = 0,
        extraBufferCapacity = 512,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val output: SharedFlow<String> = _output.asSharedFlow()

    private var socket: WebSocket? = null

    @Volatile
    var name: String? = null
        private set

    @Volatile
    var connected: Boolean = false
        private set

    suspend fun start(): Result<Unit> = runCatching {
        val info = rest.createTerminal()
        name = info.name
        socket = httpClient.newWebSocket(rest.terminalRequest(info.name), listener)
        Unit
    }

    fun sendInput(data: String) {
        if (data.isEmpty()) return
        socket?.send(buildJsonArray {
            add("stdin")
            add(data)
        }.toString())
    }

    fun resize(cols: Int, rows: Int) {
        socket?.send(buildJsonArray {
            add("resize")
            add(cols)
            add(rows)
        }.toString())
    }

    fun close() {
        socket?.close(1000, "closed")
        socket = null
        connected = false
    }

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            connected = true
            _output.tryEmit("\u001b[32m● 终端已连接\u001b[0m\r\n")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val payload = runCatching {
                val array = kotlinx.serialization.json.Json.parseToJsonElement(text) as JsonArray
                array.getOrNull(1)?.jsonPrimitive?.content.orEmpty()
            }.getOrDefault(text)
            if (payload.isNotEmpty()) _output.tryEmit(payload)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            connected = false
            _output.tryEmit("\r\n\u001b[31m● 连接中断：${t.message}\u001b[0m\r\n")
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            connected = false
            _output.tryEmit("\r\n\u001b[33m● 终端已关闭\u001b[0m\r\n")
        }
    }
}
