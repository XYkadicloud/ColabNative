package dev.colabnative.core.storage

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * 本机 Notebook 库：文件落在 filesDir/notebooks/<id>.ipynb，索引存在 SharedPreferences。
 *
 * 对应网页版首页的「最近打开的笔记本」：即使没有登录、没有运行时，
 * 也能新建 / 上传 / 打开 / 重命名 / 删除本地 .ipynb。
 */
@Serializable
data class LocalNotebook(
    val id: String,
    val name: String,
    val updatedAt: Long,
    /** local | sample | drive */
    val source: String = "local",
    val driveId: String? = null,
    val sizeBytes: Long = 0L,
)

class LocalNotebookStore(context: Context) {

    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "notebooks").apply { mkdirs() }
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("colab_local_notebooks", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    fun list(): List<LocalNotebook> {
        val raw = prefs.getString(KEY_INDEX, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<LocalNotebook>>(raw) }
            .getOrDefault(emptyList())
            .filter { File(dir, "${it.id}.ipynb").exists() }
            .sortedByDescending { it.updatedAt }
    }

    fun read(id: String): String? = runCatching {
        File(dir, "$id.ipynb").takeIf { it.exists() }?.readText()
    }.getOrNull()

    fun findByName(name: String): LocalNotebook? =
        list().firstOrNull { it.name.equals(name, ignoreCase = true) }

    fun create(name: String, content: String, source: String = "local", driveId: String? = null): LocalNotebook {
        val id = UUID.randomUUID().toString()
        val file = File(dir, "$id.ipynb")
        file.writeText(content)
        val notebook = LocalNotebook(
            id = id,
            name = name.ifBlank { "未命名.ipynb" },
            updatedAt = System.currentTimeMillis(),
            source = source,
            driveId = driveId,
            sizeBytes = file.length(),
        )
        persist(list().filterNot { it.id == id } + notebook)
        return notebook
    }

    fun update(id: String, content: String, name: String? = null): LocalNotebook? {
        val existing = list().firstOrNull { it.id == id } ?: return null
        val file = File(dir, "$id.ipynb")
        file.writeText(content)
        val updated = existing.copy(
            name = name ?: existing.name,
            updatedAt = System.currentTimeMillis(),
            sizeBytes = file.length(),
        )
        persist(list().map { if (it.id == id) updated else it })
        return updated
    }

    fun rename(id: String, name: String) {
        persist(list().map { if (it.id == id) it.copy(name = name, updatedAt = System.currentTimeMillis()) else it })
    }

    fun delete(id: String) {
        File(dir, "$id.ipynb").delete()
        persist(list().filterNot { it.id == id })
    }

    /** Drive 文件下载后落到本地缓存，重复打开直接命中。 */
    fun importDrive(file: DriveFile, content: String): LocalNotebook {
        val existing = list().firstOrNull { it.driveId == file.id }
        return if (existing != null) {
            update(existing.id, content, file.name) ?: existing
        } else {
            create(file.name.ifBlank { "Drive.ipynb" }, content, source = "drive", driveId = file.id)
        }
    }

    private fun persist(items: List<LocalNotebook>) {
        prefs.edit().putString(KEY_INDEX, json.encodeToString(items)).apply()
    }

    private companion object {
        const val KEY_INDEX = "index_v1"
    }
}
