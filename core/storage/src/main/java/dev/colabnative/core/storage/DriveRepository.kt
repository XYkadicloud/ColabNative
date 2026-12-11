package dev.colabnative.core.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.util.UUID

@Serializable
data class DriveFile(
    val id: String = "",
    val name: String = "",
    @SerialName("modifiedTime") val modifiedTime: String = "",
    val size: String = "",
)

@Serializable
private data class DriveFileList(val files: List<DriveFile> = emptyList())

/**
 * Google Drive（drive.file 非敏感 Scope）：只读写用户通过 Picker/SAF 选择过的文件。
 * 打开 .ipynb、编辑后回写、另存为新文件都走这里。
 */
class DriveRepository(private val client: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun listNotebooks(): Result<List<DriveFile>> = runCatching {
        val url = "https://www.googleapis.com/drive/v3/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", "trashed = false and name contains '.ipynb'")
            .addQueryParameter("fields", "files(id,name,modifiedTime,size)")
            .addQueryParameter("orderBy", "modifiedTime desc")
            .addQueryParameter("pageSize", "50")
            .build()
        val response = execute(Request.Builder().url(url).get().build())
        json.decodeFromString<DriveFileList>(response).files
    }

    suspend fun downloadText(fileId: String): Result<String> = runCatching {
        val url = "https://www.googleapis.com/drive/v3/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
        execute(Request.Builder().url(url).get().build())
    }

    /** fileId 为 null 时新建，否则覆盖更新。 */
    suspend fun uploadNotebook(
        fileId: String?,
        name: String,
        content: String,
    ): Result<String> = runCatching {
        val boundary = "colab_native_${UUID.randomUUID()}"
        val metadata = buildString {
            append("{\"name\":\"")
            append(name.replace("\"", "\\\""))
            append("\",\"mimeType\":\"application/x-ipynb+json\"")
            if (fileId == null) append(",\"parents\":[\"root\"]")
            append("}")
        }.toByteArray()

        val url = if (fileId == null) {
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id"
        } else {
            "https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=multipart&fields=id"
        }
        val method = if (fileId == null) "POST" else "PATCH"
        val request = Request.Builder()
            .url(url)
            .method(method, RelatedBody(metadata, content.toByteArray(), boundary))
            .build()
        val body = execute(request)
        Regex("\"id\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.get(1)
            ?: error("Drive 未返回文件 id")
    }

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("Drive HTTP ${response.code}: ${body.take(300)}")
            body
        }
    }

    private class RelatedBody(
        private val metadata: ByteArray,
        private val content: ByteArray,
        private val boundary: String,
    ) : RequestBody() {
        override fun contentType() = "multipart/related; boundary=$boundary".toMediaType()

        override fun writeTo(sink: BufferedSink) {
            sink.writeUtf8("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n")
            sink.write(metadata)
            sink.writeUtf8("\r\n--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n")
            sink.write(content)
            sink.writeUtf8("\r\n--$boundary--")
        }
    }
}
