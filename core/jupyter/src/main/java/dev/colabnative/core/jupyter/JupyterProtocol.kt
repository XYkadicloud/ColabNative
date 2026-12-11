package dev.colabnative.core.jupyter

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import java.util.UUID

@Serializable
data class JupyterHeader(
    val msg_id: String = "",
    val username: String = "colab-native",
    val session: String = "",
    val msg_type: String = "",
    val version: String = "5.3",
    val date: String = "",
)

data class JupyterMessage(
    val header: JupyterHeader,
    val parentHeader: JupyterHeader?,
    val channel: String,
    val content: JsonObject,
)

data class OutboundMessage(val msgId: String, val payload: String)

/** Jupyter Messaging Protocol 5.3 的编解码。 */
object JupyterCodec {

    val json = Json { ignoreUnknownKeys = true; isLenient = true; explicitNulls = false }

    fun encode(msgType: String, session: String, content: JsonObject): OutboundMessage {
        val msgId = UUID.randomUUID().toString()
        val root = buildJsonObject {
            put("header", buildJsonObject {
                put("msg_id", msgId)
                put("username", "colab-native")
                put("session", session)
                put("msg_type", msgType)
                put("version", "5.3")
                put("date", Instant.now().toString())
            })
            put("parent_header", buildJsonObject { })
            put("metadata", buildJsonObject { })
            put("content", content)
            put("buffers", kotlinx.serialization.json.JsonArray(emptyList()))
            put("channel", "shell")
        }
        return OutboundMessage(msgId, root.toString())
    }

    fun decode(text: String, channel: String): JupyterMessage? = runCatching {
        val root = json.parseToJsonElement(text).jsonObject
        val header = root["header"]?.let { decodeHeader(it.jsonObject) } ?: return null
        val parent = (root["parent_header"] as? JsonObject)?.takeIf { it.isNotEmpty() }?.let { decodeHeader(it) }
        val content = root["content"] as? JsonObject ?: JsonObject(emptyMap())
        JupyterMessage(header, parent, channel, content)
    }.getOrNull()

    private fun decodeHeader(obj: JsonObject) = JupyterHeader(
        msg_id = obj["msg_id"]?.jsonPrimitive?.content.orEmpty(),
        username = obj["username"]?.jsonPrimitive?.content.orEmpty(),
        session = obj["session"]?.jsonPrimitive?.content.orEmpty(),
        msg_type = obj["msg_type"]?.jsonPrimitive?.content.orEmpty(),
        version = obj["version"]?.jsonPrimitive?.content.orEmpty(),
        date = obj["date"]?.jsonPrimitive?.content.orEmpty(),
    )

    fun contentOf(message: JupyterMessage): JsonObject = message.content

    fun textOf(content: JsonObject, key: String): String =
        (content[key] as? JsonPrimitive)?.content.orEmpty()

    fun intOf(content: JsonObject, key: String): Int? =
        (content[key] as? JsonPrimitive)?.content?.toIntOrNull()
}

/** 内核事件：由 WebSocket 的 iopub / shell / stdin 通道翻译而来。 */
sealed interface KernelEvent {
    data object Connected : KernelEvent
    data class Disconnected(val reason: String) : KernelEvent
    data class CellQueued(val cellId: String) : KernelEvent
    data class Status(val executionState: String, val cellId: String?) : KernelEvent
    data class Stream(val cellId: String?, val name: String, val text: String) : KernelEvent
    data class Result(
        val cellId: String?,
        val data: Map<String, JsonElement>,
        val executionCount: Int?,
    ) : KernelEvent
    data class DisplayData(val cellId: String?, val data: Map<String, JsonElement>) : KernelEvent
    data class Error(
        val cellId: String?,
        val ename: String,
        val evalue: String,
        val traceback: List<String>,
    ) : KernelEvent
    data class InputRequest(val cellId: String?, val prompt: String, val password: Boolean) : KernelEvent
    data class ExecutionDone(val cellId: String?, val executionCount: Int?, val ok: Boolean) : KernelEvent
    data class Completion(val matches: List<String>, val cursorStart: Int, val cursorEnd: Int) : KernelEvent
    data class KernelRestarted(val cellId: String?) : KernelEvent
    data class Failed(val message: String) : KernelEvent
}
