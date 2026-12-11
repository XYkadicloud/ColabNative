package dev.colabnative.core.colabapi

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import dev.colabnative.core.auth.AuthConfig
import dev.colabnative.core.auth.AuthRepository
import dev.colabnative.core.auth.GoogleApiInterceptor
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

class ColabClient(auth: AuthRepository) {

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        coerceInputValues = true
    }

    /** 控制面 HTTP：自动注入 Bearer + x-goog-user-project。 */
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(GoogleApiInterceptor(auth) { auth.state.value.gcpProjectId })
        .build()

    /** 执行面（Jupyter REST / WebSocket）：不走 Google 鉴权，改由 Proxy Token 头鉴权。 */
    val runtimeHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    val api: ColabApi = Retrofit.Builder()
        .baseUrl(AuthConfig.COLAB_API_BASE)
        .client(httpClient)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(ColabApi::class.java)
}
