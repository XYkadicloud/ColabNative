package dev.colabnative.core.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.GrantTypeValues
import net.openid.appauth.ResponseTypeValues
import net.openid.appauth.TokenRequest
import net.openid.appauth.TokenResponse
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AuthState(
    val signedIn: Boolean = false,
    val accountLabel: String? = null,
    val gcpProjectId: String? = null,
    val expiresAtMillis: Long = 0L,
    val degradedStorage: Boolean = false,
    val configured: Boolean = AuthConfig.configured,
)

/**
 * OAuth 2.0 + PKCE（RFC 8252）。授权页通过 Custom Tabs 打开，绝不内嵌 WebView。
 */
class AuthRepository(
    context: Context,
    private val store: TokenStore,
) : AccessTokenProvider {

    private val appContext = context.applicationContext
    private val authService = AuthorizationService(appContext)
    private val refreshing = AtomicBoolean(false)

    private val _state = MutableStateFlow(snapshot())
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private fun snapshot() = AuthState(
        signedIn = store.hasCredentials,
        accountLabel = store.accountLabel,
        gcpProjectId = store.gcpProjectId,
        expiresAtMillis = store.expiresAtMillis,
        degradedStorage = store.degraded,
    )

    fun refreshState() {
        _state.value = snapshot()
    }

    /** 构造 Custom Tabs 授权 Intent，交由 Activity 用 registerForActivityResult 启动。 */
    fun authorizationIntent(): Intent {
        val configuration = AuthorizationServiceConfiguration(
            Uri.parse(AuthConfig.AUTHORIZATION_ENDPOINT),
            Uri.parse(AuthConfig.TOKEN_ENDPOINT),
        )
        val request = AuthorizationRequest.Builder(
            configuration,
            AuthConfig.CLIENT_ID,
            ResponseTypeValues.CODE,
            Uri.parse(AuthConfig.REDIRECT_URI),
        )
            .setScope(AuthConfig.SCOPES.joinToString(" "))
            .setPrompt("select_account")
            .build()

        return authService.getAuthorizationRequestIntent(request)
    }

    /** 处理 OAuth 回调 Intent（MainActivity 收到 onNewIntent / onCreate 时调用）。 */
    suspend fun handleAuthorizationResponse(intent: Intent?): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            requireNotNull(intent) { "授权回调为空" }
            val response = AuthorizationResponse.fromIntent(intent)
            val error = AuthorizationException.fromIntent(intent)
            if (response == null) throw error ?: IllegalStateException("无法解析授权结果")

            val tokenResponse = awaitToken(response.createTokenExchangeRequest())
            persist(tokenResponse)
            store.accountLabel = intent.getStringExtra("account") ?: "Google 账号"
            _state.value = snapshot()
        }
    }

    private suspend fun awaitToken(request: TokenRequest): TokenResponse =
        suspendCancellableCoroutine { cont ->
            authService.performTokenRequest(request) { response, ex ->
                when {
                    response != null -> cont.resume(response)
                    else -> cont.resumeWithException(ex ?: IllegalStateException("令牌交换失败"))
                }
            }
        }

    private fun persist(response: TokenResponse) {
        val expiresAt = response.accessTokenExpirationTime ?: (System.currentTimeMillis() + 3_500_000)
        store.saveTokens(
            access = response.accessToken,
            refresh = response.refreshToken,
            id = response.idToken,
            expiresAt = expiresAt,
        )
    }

    /**
     * 返回有效 access token：剩余有效期 < 5 分钟时自动用 refresh_token 续期。
     * 刷新失败（例如用户撤销授权）会清空本地凭据并要求重新登录。
     */
    override suspend fun accessToken(): String? = withContext(Dispatchers.IO) {
        val current = store.accessToken
        val expiresAt = store.expiresAtMillis
        if (!current.isNullOrBlank() && expiresAt - System.currentTimeMillis() > 5 * 60_000) {
            return@withContext current
        }
        val refresh = store.refreshToken ?: return@withContext null
        if (!refreshing.compareAndSet(false, true)) {
            return@withContext store.accessToken
        }
        try {
            val configuration = AuthorizationServiceConfiguration(
                Uri.parse(AuthConfig.AUTHORIZATION_ENDPOINT),
                Uri.parse(AuthConfig.TOKEN_ENDPOINT),
            )
            val request = TokenRequest.Builder(configuration, AuthConfig.CLIENT_ID)
                .setGrantType(GrantTypeValues.REFRESH_TOKEN)
                .setRefreshToken(refresh)
                .setScopes(AuthConfig.SCOPES)
                .build()

            val response = suspendCancellableCoroutine<TokenResponse> { cont ->
                authService.performTokenRequest(request) { tokenResponse, ex ->
                    when {
                        tokenResponse != null -> cont.resume(tokenResponse)
                        else -> cont.resumeWithException(ex ?: IllegalStateException("令牌刷新失败"))
                    }
                }
            }
            persist(response)
            _state.value = snapshot()
            store.accessToken
        } catch (t: Throwable) {
            store.clearCredentials()
            _state.value = snapshot()
            null
        } finally {
            refreshing.set(false)
        }
    }

    fun setGcpProjectId(projectId: String) {
        store.gcpProjectId = projectId
        _state.value = snapshot()
    }

    fun signOut() {
        store.clearCredentials()
        _state.value = snapshot()
    }

    fun dispose() {
        authService.dispose()
    }
}
