package dev.colabnative.core.jupyter

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.Base64

class JupyterHttpException(val code: Int, val body: String) :
    Exception("Jupyter HTTP $code: ${body.take(300)}")

@Serializable
data class JupyterKernel(
    val id: String = "",
    val name: String = "",
    @SerialName("execution_state") val executionState: String = "",
)

@Serializable
data class JupyterSession(
    val id: String = "",
    val path: String = "",
    val name: String = "",
    val type: String = "",
    val kernel: JupyterKernel? = null,
)

@Serializable
data class ContentEntry(
    val name: String = "",
    val path: String = "",
    val type: String = "",
    val size: Long = 0,
    val lastModified: String = "",
    val mimetype: String? = null,
    val format: String? = null,
    val writable: Boolean = true,
) {
    val isDirectory: Boolean get() = type == "directory"
    val isNotebook: Boolean get() = name.endsWith(".ipynb")
}

@Serializable
data class ContentListing(
    val type: String = "",
    val path: String = "",
    val content: List<ContentEntry> = emptyList(),
)

@Serializable
data class TerminalInfo(val name: String = "")

/**
 * Jupyter Server REST 客户端。所有请求都带 X-Colab-Runtime-Proxy-Token。
 * baseUrl 来自 Runtime.connectionInfo.url，token 约 1 小时过期。
 */
class JupyterRestClient(
    private val client: OkHttpClient,
    baseUrl: String,
    initialToken: String,
) {

    private val base = baseUrl.trimEnd('/')

    @Volatile
    var proxyToken: String = initialToken

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    // ---------- 会话 / 内核 ----------

    suspend fun listSessions(): List<JupyterSession> =
        json.decodeFromString(execute(builder("/api/sessions").get().build()))

    suspend fun createSession(notebookPath: String = "", kernelName: String = "python3"): JupyterSession {
        val payload = buildJsonObject {
            put("path", notebookPath)
            put("type", "notebook")
            put("name", "")
            put("kernel", buildJsonObject {
                put("name", kernelName)
            })
        }
        val request = builder("/api/sessions")
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return json.decodeFromString(execute(request))
    }

    suspend fun createKernel(name: String = "python3"): JupyterKernel {
        val payload = buildJsonObject { put("name", name) }
        val request = builder("/api/kernels")
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return json.decodeFromString(execute(request))
    }

    suspend fun interruptKernel(kernelId: String) {
        execute(builder("/api/kernels/$kernelId/interrupt").post(EMPTY_BODY).build())
    }

    suspend fun restartKernel(kernelId: String): JupyterKernel {
        val request = builder("/api/kernels/$kernelId/restart").post(EMPTY_BODY).build()
        return json.decodeFromString(execute(request))
    }

    // ---------- 文件 ----------

    suspend fun listContents(path: String = ""): ContentListing {
        val target = if (path.isBlank()) "" else "/${encodePath(path)}"
        return json.decodeFromString(execute(builder("/api/contents$target?content=1").get().build()))
    }

    suspend fun createDirectory(path: String) {
        val payload = buildJsonObject { put("type", "directory") }
        val request = builder("/api/contents/${encodePath(path)}")
            .put(payload.toString().toRequestBody(JSON))
            .build()
        execute(request)
    }

    suspend fun deletePath(path: String) {
        execute(builder("/api/contents/${encodePath(path)}").delete().build())
    }

    /** 单次请求 < 50MB；超出自动切片，最后一片 chunk=-1。 */
    suspend fun uploadFile(
        remotePath: String,
        bytes: ByteArray,
        onProgress: (Float) -> Unit = {},
    ) {
        val chunkSize = 40 * 1024 * 1024
        if (bytes.size <= chunkSize) {
            putContents(remotePath, bytes, null)
            onProgress(1f)
            return
        }
        var offset = 0
        var index = 1
        while (offset < bytes.size) {
            val end = minOf(offset + chunkSize, bytes.size)
            val isLast = end == bytes.size
            putContents(remotePath, bytes.copyOfRange(offset, end), if (isLast) -1 else index)
            offset = end
            index++
            onProgress(offset.toFloat() / bytes.size)
        }
    }

    private suspend fun putContents(remotePath: String, chunk: ByteArray, chunkIndex: Int?) {
        val payload = buildJsonObject {
            put("type", "file")
            put("format", "base64")
            put("content", Base64.getEncoder().encodeToString(chunk))
            if (chunkIndex != null) put("chunk", chunkIndex)
        }
        val request = builder("/api/contents/${encodePath(remotePath)}")
            .put(payload.toString().toRequestBody(JSON))
            .build()
        execute(request)
    }

    /** 支持 Range 断点续传，路径不带前导 /（如 content/model.pt）。 */
    suspend fun downloadFile(
        remotePath: String,
        destination: File,
        onProgress: (Long) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        val existing = if (destination.exists()) destination.length() else 0L
        val reqBuilder = builder("/files/${encodePath(remotePath)}")
        if (existing > 0) reqBuilder.header("Range", "bytes=$existing-")
        client.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw JupyterHttpException(response.code, response.body?.string().orEmpty())
            }
            val append = response.code == 206 && existing > 0
            destination.parentFile?.mkdirs()
            response.body?.byteStream()?.use { input ->
                FileOutputStream(destination, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = if (append) existing else 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        total += read
                        onProgress(total)
                    }
                }
            }
        }
    }

    // ---------- 终端 ----------

    suspend fun createTerminal(): TerminalInfo {
        val request = builder("/api/terminals").post(EMPTY_BODY).build()
        return json.decodeFromString(execute(request))
    }

    // ---------- WebSocket ----------

    fun channelsRequest(kernelId: String): Request =
        wsBuilder("/api/kernels/$kernelId/channels").build()

    fun terminalRequest(name: String): Request =
        wsBuilder("/terminals/websocket/$name").build()

    private fun wsBuilder(path: String): Request.Builder =
        Request.Builder()
            .url(websocketUrl(path))
            .header("X-Colab-Runtime-Proxy-Token", proxyToken)

    fun websocketUrl(path: String): String {
        val wsBase = when {
            base.startsWith("https://") -> "wss://" + base.removePrefix("https://")
            base.startsWith("http://") -> "ws://" + base.removePrefix("http://")
            else -> base
        }
        return wsBase + path
    }

    private fun builder(path: String): Request.Builder =
        Request.Builder()
            .url(if (path.startsWith("/api/") || path.startsWith("/files/") || path.startsWith("/terminals/")) base + path else "$base/$path")
            .header("X-Colab-Runtime-Proxy-Token", proxyToken)

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw JupyterHttpException(response.code, body)
            body
        }
    }

    private fun encodePath(path: String): String =
        path.trimStart('/').split('/').joinToString("/") {
            URLEncoder.encode(it, "UTF-8").replace("+", "%20")
        }

    private companion object {
        val JSON = "application/json".toMediaType()
        val EMPTY_BODY = ByteArray(0).toRequestBody(JSON)
    }
}
