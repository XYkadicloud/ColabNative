package dev.colabnative.core.colabapi

import kotlinx.coroutines.delay
import kotlinx.serialization.json.jsonObject
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID

/**
 * 算力控制面仓库：查询规格、复用/创建/销毁运行时、等待异步 Operation。
 */
class RuntimeRepository(
    private val api: ColabApi,
) {

    suspend fun subscription(): Result<Subscription> = wrap { api.getSubscription() }

    suspend fun specs(): Result<List<RuntimeSpec>> = wrap {
        api.listRuntimeSpecs().runtimeSpecs.sortedBy { it.key }
    }

    suspend fun runtimes(): Result<List<Runtime>> = wrap { api.listRuntimes().runtimes }

    suspend fun runtime(name: String): Result<Runtime> = wrap { api.getRuntime(name) }

    /**
     * 获取一个可用运行时：
     * 1) 已有同规格 ACTIVE 运行时 → 直接复用（省配额）；
     * 2) 已有其它规格运行中 → 提示先释放；
     * 3) 否则创建，requestId 固定，DEADLINE_EXCEEDED 时幂等重试。
     */
    suspend fun ensureRuntime(
        specKey: String,
        onProgress: (String) -> Unit = {},
    ): Result<Runtime> = wrap {
        val existing = api.listRuntimes().runtimes
        val active = existing.firstOrNull { it.isActive }
        if (active != null) {
            if (specKey.isBlank() || active.specKey == specKey) {
                onProgress("复用已有运行时 ${active.id}")
                return@wrap active
            }
            throw ColabException(
                "已有运行中的 ${active.acceleratorLabel} 实例，请先在算力页释放，再申请 ${specKey.uppercase()}",
                ColabErrorKind.Capacity,
            )
        }

        val requestId = UUID.randomUUID().toString()
        var attempt = 0
        while (true) {
            attempt++
            onProgress(if (attempt == 1) "正在申请 ${specKey.uppercase()}…" else "重试分配机器（第 $attempt 次）…")
            val operation = try {
                api.createRuntime(requestId, CreateRuntimeRequest(runtimeSpec = "runtimespecs/$specKey"))
            } catch (e: HttpException) {
                throw mapHttp(e)
            }

            val finished = awaitOperation(operation, onProgress)
            if (finished.error.code == GrpcCode.DEADLINE_EXCEEDED && attempt < 3) {
                delay(2_000)
                continue
            }
            if (finished.error.code != GrpcCode.OK) throw mapOperation(finished.error)

            onProgress("机器已分配，等待内核就绪…")
            repeat(20) {
                val list = api.listRuntimes().runtimes
                list.firstOrNull { it.isActive }?.let { return@wrap it }
                delay(2_000)
            }
            throw ColabException("运行时创建成功但未在 40 秒内就绪，请稍后刷新", ColabErrorKind.Timeout)
        }
        @Suppress("UNREACHABLE_CODE")
        throw ColabException("无法创建运行时", ColabErrorKind.Unknown)
    }

    suspend fun deleteRuntime(name: String, onProgress: (String) -> Unit = {}): Result<Unit> = wrap {
        onProgress("正在释放运行时…")
        val op = api.deleteRuntime(name)
        awaitOperation(op, onProgress)
        Unit
    }

    /** Proxy Token 约 1 小时过期，前端在过期前 5 分钟或遇 404 时调用。 */
    suspend fun refreshConnection(name: String): Result<Runtime> = wrap { api.getRuntime(name) }

    private suspend fun awaitOperation(
        initial: Operation,
        onProgress: (String) -> Unit,
    ): Operation {
        var op = initial
        var waited = 0L
        while (!op.done && waited < OPERATION_TIMEOUT_MS) {
            delay(POLL_INTERVAL_MS)
            waited += POLL_INTERVAL_MS
            onProgress("分配中… ${waited / 1000}s")
            op = try {
                api.getOperation(op.name)
            } catch (e: HttpException) {
                if (e.code() == 404) return op.copy(done = true, error = OperationError(GrpcCode.NOT_FOUND, "操作已过期", "NOT_FOUND"))
                throw mapHttp(e)
            }
        }
        return op
    }

    private fun mapHttp(e: HttpException): ColabException {
        val kind = when (e.code()) {
            401 -> ColabErrorKind.Auth
            403 -> ColabErrorKind.Permission
            404 -> ColabErrorKind.NotFound
            429 -> ColabErrorKind.Capacity
            in 500..599 -> ColabErrorKind.Network
            else -> ColabErrorKind.Unknown
        }
        val hint = when (kind) {
            ColabErrorKind.Auth -> "登录状态已失效，请重新登录"
            ColabErrorKind.Permission -> "403：请确认已在设置页填写启用了 Colab API 的 GCP 项目 ID，且账号具备 Colab 权限"
            ColabErrorKind.Capacity -> "当前配额已用尽或并发超限，请稍后重试"
            else -> "请求失败（HTTP ${e.code()}）"
        }
        return ColabException(hint, kind, cause = e)
    }

    private fun mapOperation(error: OperationError): ColabException {
        val kind = when (error.code) {
            GrpcCode.FAILED_PRECONDITION, GrpcCode.RESOURCE_EXHAUSTED -> ColabErrorKind.Capacity
            GrpcCode.PERMISSION_DENIED -> ColabErrorKind.Permission
            GrpcCode.UNAUTHENTICATED -> ColabErrorKind.Auth
            GrpcCode.NOT_FOUND -> ColabErrorKind.NotFound
            GrpcCode.DEADLINE_EXCEEDED -> ColabErrorKind.Timeout
            else -> ColabErrorKind.Unknown
        }
        val hint = when (kind) {
            ColabErrorKind.Capacity -> "当前没有空闲的 GPU/TPU 容量，或账号配额不足；建议降级规格或稍后再试"
            ColabErrorKind.Permission -> "没有权限使用该规格（可能需要 Colab Pro/Pro+）"
            ColabErrorKind.Timeout -> "分配超时，可稍后重试或换用其它规格"
            else -> error.message.ifBlank { "运行时操作失败" }
        }
        return ColabException(hint, kind, error.code)
    }

    private inline fun <T> wrap(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: ColabException) {
        Result.failure(e)
    } catch (e: HttpException) {
        Result.failure(mapHttp(e))
    } catch (e: IOException) {
        Result.failure(ColabException("网络不可用：${e.message}", ColabErrorKind.Network, cause = e))
    } catch (e: Exception) {
        Result.failure(ColabException(e.message ?: "未知错误", ColabErrorKind.Unknown, cause = e))
    }

    private companion object {
        const val POLL_INTERVAL_MS = 2_000L
        const val OPERATION_TIMEOUT_MS = 180_000L
    }
}
