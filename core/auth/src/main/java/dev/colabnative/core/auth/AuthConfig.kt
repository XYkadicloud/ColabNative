package dev.colabnative.core.auth

/**
 * OAuth / API 端点与 Scope 配置。
 *
 * 使用前必须在 Google Cloud Console 创建「Android 应用」类型的 OAuth 客户端，
 * 包名 dev.colabnative + SHA-1 签名指纹，并把 CLIENT_ID 替换为真实值。
 */
object AuthConfig {
    /**
     * 构建时由 -PcolabClientId=... 注入（见 core/auth/build.gradle.kts）。
     * 没注入时是占位值，App 会以「本地模式」运行，只提示未配置。
     */
    val CLIENT_ID: String = BuildConfig.CLIENT_ID

    /**
     * Google Android OAuth 的回调 scheme 必须是「反转的 client id」，
     * 即 com.googleusercontent.apps.<client-id 前缀>。
     * app/build.gradle.kts 会用同一个属性生成 manifest 的 intent-filter，二者天然一致。
     */
    val REDIRECT_SCHEME: String =
        "com.googleusercontent.apps." + CLIENT_ID.removeSuffix(".apps.googleusercontent.com")
    val REDIRECT_URI: String = "$REDIRECT_SCHEME:/oauth2redirect"

    val configured: Boolean
        get() = CLIENT_ID.endsWith(".apps.googleusercontent.com") && !CLIENT_ID.startsWith("REPLACE_")

    /** Colab 运行时全量控制（创建/销毁/连接）。 */
    const val SCOPE_COLAB = "https://www.googleapis.com/auth/colaboratory"

    /** 只读整个 Drive，用于在首页列出用户的 .ipynb（受限 Scope，测试用户可用）。 */
    const val SCOPE_DRIVE_READONLY = "https://www.googleapis.com/auth/drive.readonly"

    /** 写入本应用创建的文件（保存回 Drive 时用）。 */
    const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"

    val SCOPES = listOf(SCOPE_COLAB, SCOPE_DRIVE_READONLY, SCOPE_DRIVE_FILE)

    const val AUTHORIZATION_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
    const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"

    const val COLAB_API_BASE = "https://colaboratory.googleapis.com/"
    const val DRIVE_API_BASE = "https://www.googleapis.com/drive/v3/"
    const val DRIVE_UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3/"
    const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/"

    const val SUBSCRIPTION_URL = "https://colab.research.google.com/signup"
}
