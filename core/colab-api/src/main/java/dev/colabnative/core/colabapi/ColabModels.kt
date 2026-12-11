package dev.colabnative.core.colabapi

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import java.time.Instant

@Serializable
data class Subscription(
    val name: String = "",
    val plan: String = "",
    val acceleratorTier: String = "",
)

@Serializable
data class RuntimeSpec(
    val name: String = "",
    val displayName: String = "",
    val description: String = "",
    val acceleratorType: String = "",
    val maxRunDurationSeconds: Long = 0,
    val eligible: Boolean = false,
) {
    /** runtimespecs/t4 → t4 */
    val key: String get() = name.substringAfterLast('/')
}

@Serializable
data class AcceleratorInfo(
    val type: String = "",
    val model: String = "",
    val count: Int = 0,
)

@Serializable
data class ConnectionInfo(
    val url: String = "",
    val token: String = "",
    val expireTime: String = "",
) {
    val expiresAtMillis: Long
        get() = runCatching { Instant.parse(expireTime).toEpochMilli() }.getOrDefault(0L)

    val isExpiringSoon: Boolean
        get() = expiresAtMillis in 1..(System.currentTimeMillis() + 5 * 60_000)
}

@Serializable
data class Runtime(
    val name: String = "",
    val displayName: String = "",
    val runtimeSpec: String = "",
    val state: String = "STATE_UNSPECIFIED",
    val connectionInfo: ConnectionInfo = ConnectionInfo(),
    val acceleratorInfo: List<AcceleratorInfo> = emptyList(),
    val expireTime: String = "",
    val errorMessage: String = "",
) {
    val id: String get() = name.substringAfterLast('/')
    val specKey: String get() = runtimeSpec.substringAfterLast('/')
    val isActive: Boolean get() = state == "ACTIVE" && connectionInfo.url.isNotBlank()
    val isBusy: Boolean get() = state in setOf("CONNECTING", "CREATING", "ASSIGNING", "STARTING")
    val isTerminal: Boolean get() = state in setOf("DELETING", "DELETED", "ERROR")
    val acceleratorLabel: String
        get() = acceleratorInfo.firstOrNull()?.let { info ->
            listOf(info.model.ifBlank { info.type }, "×${info.count}").joinToString(" ")
        } ?: "CPU"
    val stateLabel: String
        get() = when (state) {
            "ACTIVE" -> "运行中"
            "CONNECTING" -> "连接中"
            "CREATING" -> "创建中"
            "ASSIGNING" -> "分配机器"
            "STARTING" -> "启动中"
            "DELETING" -> "释放中"
            "ERROR" -> "异常"
            else -> state
        }
}

@Serializable
data class Operation(
    val name: String = "",
    val done: Boolean = false,
    val error: OperationError = OperationError(),
    val response: JsonObject? = null,
)

@Serializable
data class OperationError(
    val code: Int = 0,
    val message: String = "",
    val status: String = "",
)

@Serializable
data class ListRuntimeSpecsResponse(
    val runtimeSpecs: List<RuntimeSpec> = emptyList(),
    val nextPageToken: String = "",
)

@Serializable
data class ListRuntimesResponse(
    val runtimes: List<Runtime> = emptyList(),
    val nextPageToken: String = "",
)

/**
 * 创建请求只带 runtimeSpec：Google API 对只读字段（name/state/connectionInfo）
 * 可能直接拒绝，因此不复用 Runtime 作为请求体。
 */
@Serializable
data class CreateRuntimeRequest(
    val runtimeSpec: String = "",
)

/** gRPC 状态码，用于把后端错误翻译成可操作的提示。 */
object GrpcCode {
    const val OK = 0
    const val INVALID_ARGUMENT = 3
    const val DEADLINE_EXCEEDED = 4
    const val NOT_FOUND = 5
    const val PERMISSION_DENIED = 7
    const val RESOURCE_EXHAUSTED = 8
    const val FAILED_PRECONDITION = 9
    const val ABORTED = 10
    const val UNAUTHENTICATED = 16
    const val INTERNAL = 13
    const val UNAVAILABLE = 14
}

enum class ColabErrorKind { Auth, Permission, Capacity, Timeout, NotFound, Network, Unknown }

class ColabException(
    override val message: String,
    val kind: ColabErrorKind = ColabErrorKind.Unknown,
    val grpcCode: Int = 0,
    cause: Throwable? = null,
) : Exception(message, cause)
