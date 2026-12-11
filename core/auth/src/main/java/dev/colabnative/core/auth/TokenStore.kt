package dev.colabnative.core.auth

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * 凭据与用户配置的加密存储。
 *
 * 正常路径：Android Keystore 主密钥 + EncryptedSharedPreferences（AES256-SIV/GCM）。
 * 极少数机型 Keystore 异常时降级为普通存储并标记 degraded，避免应用启动即崩溃；
 * 设置页会提示用户「本机凭据保护已降级」。
 */
class TokenStore(context: Context) {

    private val prefs: SharedPreferences
    var degraded: Boolean = false
        private set

    init {
        prefs = try {
            val masterKey = MasterKey.Builder(context.applicationContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context.applicationContext,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Keystore 不可用，凭据存储降级", t)
            degraded = true
            context.applicationContext.getSharedPreferences(FILE_NAME + "_fallback", Context.MODE_PRIVATE)
        }
    }

    var accessToken: String?
        get() = prefs.getString(KEY_ACCESS, null)
        set(value) = prefs.edit().putString(KEY_ACCESS, value).apply()

    var refreshToken: String?
        get() = prefs.getString(KEY_REFRESH, null)
        set(value) = prefs.edit().putString(KEY_REFRESH, value).apply()

    var idToken: String?
        get() = prefs.getString(KEY_ID, null)
        set(value) = prefs.edit().putString(KEY_ID, value).apply()

    var expiresAtMillis: Long
        get() = prefs.getLong(KEY_EXPIRES, 0L)
        set(value) = prefs.edit().putLong(KEY_EXPIRES, value).apply()

    /** 用户自己的 GCP 项目 ID，用于 x-goog-user-project 请求头。 */
    var gcpProjectId: String?
        get() = prefs.getString(KEY_PROJECT, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_PROJECT, value?.trim()).apply()

    var accountLabel: String?
        get() = prefs.getString(KEY_ACCOUNT, null)
        set(value) = prefs.edit().putString(KEY_ACCOUNT, value).apply()

    val hasCredentials: Boolean
        get() = !refreshToken.isNullOrBlank()

    fun saveTokens(access: String?, refresh: String?, id: String?, expiresAt: Long) {
        prefs.edit()
            .putString(KEY_ACCESS, access)
            .putString(KEY_REFRESH, refresh ?: refreshToken)
            .putString(KEY_ID, id)
            .putLong(KEY_EXPIRES, expiresAt)
            .apply()
    }

    fun clearCredentials() {
        prefs.edit()
            .remove(KEY_ACCESS)
            .remove(KEY_REFRESH)
            .remove(KEY_ID)
            .remove(KEY_EXPIRES)
            .remove(KEY_ACCOUNT)
            .apply()
    }

    private companion object {
        const val TAG = "TokenStore"
        const val FILE_NAME = "colab_native_auth"
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_ID = "id_token"
        const val KEY_EXPIRES = "expires_at"
        const val KEY_PROJECT = "gcp_project_id"
        const val KEY_ACCOUNT = "account_label"
    }
}
