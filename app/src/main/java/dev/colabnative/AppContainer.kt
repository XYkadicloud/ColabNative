package dev.colabnative

import android.content.Context
import dev.colabnative.core.auth.AuthRepository
import dev.colabnative.core.auth.TokenStore
import dev.colabnative.core.colabapi.ColabClient
import dev.colabnative.core.colabapi.RuntimeRepository
import dev.colabnative.core.jupyter.RuntimeSessionManager
import dev.colabnative.core.storage.DriveRepository
import dev.colabnative.feature.aisecrets.AiAssistant
import dev.colabnative.feature.aisecrets.SecretsRepository

/**
 * 轻量手写依赖容器（等价于 Koin single），避免注解处理器拖慢编译。
 * 所有对象都是进程内单例，网络客户端共享连接池。
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val tokenStore = TokenStore(appContext)

    val auth = AuthRepository(appContext, tokenStore)

    val colabClient = ColabClient(auth)

    val runtimes = RuntimeRepository(colabClient.api)

    val sessions = RuntimeSessionManager(runtimes, colabClient.runtimeHttpClient)

    val drive = DriveRepository(colabClient.httpClient)

    val secrets = SecretsRepository(appContext)

    val ai = AiAssistant(colabClient.runtimeHttpClient, secrets)
}
