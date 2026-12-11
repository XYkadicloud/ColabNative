package dev.colabnative.core.auth

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

/** 供网络层拉取有效 access token（必要时自动刷新）。 */
fun interface AccessTokenProvider {
    suspend fun accessToken(): String?
}

/**
 * 给所有 Google API 请求注入 Bearer Token 与 x-goog-user-project。
 * 没有 x-goog-user-project 时，colaboratory.googleapis.com 会直接返回 403。
 */
class GoogleApiInterceptor(
    private val tokenProvider: AccessTokenProvider,
    private val projectIdProvider: () -> String?,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val token = runBlocking { tokenProvider.accessToken() }
        val builder = chain.request().newBuilder()
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        projectIdProvider()?.let { builder.header("x-goog-user-project", it) }
        return chain.proceed(builder.build())
    }
}
