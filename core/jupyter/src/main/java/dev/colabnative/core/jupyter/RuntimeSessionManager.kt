package dev.colabnative.core.jupyter

import dev.colabnative.core.colabapi.Runtime
import dev.colabnative.core.colabapi.RuntimeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

data class ActiveRuntime(
    val runtime: Runtime,
    val kernel: KernelSession,
    val rest: JupyterRestClient,
    val attachedAt: Long,
) {
    val label: String get() = runtime.acceleratorLabel
}

/**
 * 连接生命周期管理：申请/复用运行时 → 建立 Jupyter 会话 → 维护 Proxy Token。
 * Notebook / 终端 / 文件三个页面共享同一个 ActiveRuntime。
 */
class RuntimeSessionManager(
    private val runtimes: RuntimeRepository,
    private val httpClient: OkHttpClient,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _active = MutableStateFlow<ActiveRuntime?>(null)
    val active: StateFlow<ActiveRuntime?> = _active.asStateFlow()

    private var tokenJob: Job? = null

    suspend fun connect(specKey: String, onProgress: (String) -> Unit = {}): Result<ActiveRuntime> {
        val runtime = runtimes.ensureRuntime(specKey, onProgress)
            .getOrElse { return Result.failure(it) }
        return attach(runtime)
    }

    suspend fun attach(runtime: Runtime): Result<ActiveRuntime> = runCatching {
        check(runtime.isActive) { "运行时尚未就绪（${runtime.stateLabel}）" }
        detach()
        val rest = JupyterRestClient(httpClient, runtime.connectionInfo.url, runtime.connectionInfo.token)
        val kernel = KernelSession(httpClient, rest)
        kernel.ensureKernel().getOrThrow()
        val active = ActiveRuntime(runtime, kernel, rest, System.currentTimeMillis())
        _active.value = active
        kernel.connect(scope)
        scheduleTokenRefresh(runtime.name)
        active
    }

    suspend fun refreshToken(): Result<Unit> = runCatching {
        val current = _active.value ?: error("尚未连接运行时")
        val refreshed = runtimes.refreshConnection(current.runtime.name).getOrThrow()
        current.rest.proxyToken = refreshed.connectionInfo.token
        _active.value = current.copy(runtime = refreshed)
    }

    fun createTerminal(): Result<TerminalSession> = runCatching {
        val current = _active.value ?: error("尚未连接运行时")
        TerminalSession(httpClient, current.rest)
    }

    fun detach() {
        tokenJob?.cancel()
        tokenJob = null
        _active.value?.kernel?.close()
        _active.value = null
    }

    private fun scheduleTokenRefresh(runtimeName: String) {
        tokenJob?.cancel()
        tokenJob = scope.launch {
            while (isActive) {
                val current = _active.value ?: break
                val expiresAt = current.runtime.connectionInfo.expiresAtMillis
                val remaining = if (expiresAt > 0) expiresAt - System.currentTimeMillis() else 30 * 60_000L
                // 距过期 5 分钟时续期，最少等 60 秒
                delay((remaining - 5 * 60_000L).coerceAtLeast(60_000L))
                val refreshed = runtimes.refreshConnection(runtimeName).getOrNull() ?: continue
                current.rest.proxyToken = refreshed.connectionInfo.token
                _active.value = current.copy(runtime = refreshed)
            }
        }
    }
}
