package dev.colabnative.feature.aisecrets

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * 网页版 Colab 的 Secrets 面板在外部客户端不可用（userdata.get 依赖前端注入）。
 * 这里用 Keystore 加密保存用户的 HF_TOKEN / WANDB_API_KEY 等，
 * 新内核启动后由客户端静默执行 os.environ.update({...}) 注入。
 */
class SecretsRepository(context: Context) {

    private val prefs = run {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            "colab_native_secrets",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun all(): Map<String, String> = prefs.all.entries
        .mapNotNull { (key, value) -> (value as? String)?.let { key to it } }
        .toMap()

    fun put(key: String, value: String) {
        if (key.isBlank()) return
        prefs.edit().putString(key.trim(), value).apply()
    }

    fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    var geminiApiKey: String?
        get() = prefs.getString(KEY_GEMINI, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_GEMINI, value?.trim()).apply()

    /** 生成注入脚本；值只存在于本地与内核进程内存中。 */
    fun initCode(): String {
        val env = all().filterKeys { it != KEY_GEMINI }
        if (env.isEmpty()) return ""
        val entries = env.entries.joinToString(", ") { (key, value) ->
            "\"${key.replace("\"", "\\\"")}\": \"${value.replace("\"", "\\\"")}\""
        }
        return "import os\nos.environ.update({$entries})\n"
    }

    private companion object {
        const val KEY_GEMINI = "__gemini_api_key__"
    }
}
