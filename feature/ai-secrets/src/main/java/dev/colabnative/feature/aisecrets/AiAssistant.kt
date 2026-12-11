package dev.colabnative.feature.aisecrets

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 原生 AI 编程助手：用户自带 Gemini API Key，客户端直接调用 generateContent。
 * 不依赖网页版 Colab AI，也不会把代码发到除 Google 之外的第三方。
 */
class AiAssistant(
    private val client: OkHttpClient,
    private val secrets: SecretsRepository,
) {

    private val json = Json { ignoreUnknownKeys = true }

    /** 复用连接池，但给 Gemini 单独设置 60s 读超时（运行时客户端是 0 = 不超时）。 */
    private val http = client.newBuilder()
        .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    suspend fun ask(
        question: String,
        cellCode: String? = null,
        errorTrace: String? = null,
        notebookContext: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val key = secrets.geminiApiKey ?: error("请先在设置页填写 Gemini API Key")
            val prompt = buildString {
                appendLine("你是运行在 Android 原生 Colab 客户端里的 Python 编程助手。")
                appendLine("要求：回答简洁，代码块可直接粘贴进单元格；不要编造不存在的 API。")
                if (!notebookContext.isNullOrBlank()) {
                    appendLine("\n<notebook>")
                    appendLine(notebookContext.take(6000))
                    appendLine("</notebook>")
                }
                if (!cellCode.isNullOrBlank()) {
                    appendLine("\n<current_cell>")
                    appendLine(cellCode.take(4000))
                    appendLine("</current_cell>")
                }
                if (!errorTrace.isNullOrBlank()) {
                    appendLine("\n<traceback>")
                    appendLine(errorTrace.take(4000))
                    appendLine("</traceback>")
                }
                appendLine("\n用户问题：$question")
            }

            val payload = buildJsonObject {
                put("system_instruction", buildJsonObject {
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", "You are a precise Python/Colab assistant.") }) })
                })
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray { add(buildJsonObject { put("text", prompt) }) })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("temperature", 0.3)
                    put("maxOutputTokens", 2048)
                })
            }

            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$key")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) error("Gemini HTTP ${response.code}: ${body.take(300)}")
                val root = json.parseToJsonElement(body).jsonObject
                root["candidates"]?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("content")?.jsonObject
                    ?.get("parts")?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("text")?.jsonPrimitive?.content
                    ?: error("模型未返回内容")
            }
        }
    }

    fun hasKey(): Boolean = !secrets.geminiApiKey.isNullOrBlank()
}
