package dev.colabnative.core.jupyter

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.util.UUID

/**
 * nbformat v4。`source` / `text` 在规范里既可以是字符串，也可以是按行拆分的数组，
 * 这里统一映射为 String，序列化时按行写回数组，保证与 Colab / Jupyter 互通。
 */
object MultilineStringSerializer : KSerializer<String> {
    override val descriptor = PrimitiveSerialDescriptor("MultilineString", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: String) {
        val lines = value.split("\n").mapIndexed { index, line ->
            if (index == value.split("\n").lastIndex) line else "$line\n"
        }
        encoder.encodeSerializableValue(ListSerializer(String.serializer()), lines)
    }

    override fun deserialize(decoder: Decoder): String {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeString()
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonPrimitive -> element.content
            is JsonArray -> element.joinToString("") { runCatching { it.jsonPrimitive.content }.getOrDefault("") }
            else -> ""
        }
    }
}

@Serializable
data class NotebookDocument(
    val nbformat: Int = 4,
    @SerialName("nbformat_minor") val nbformatMinor: Int = 0,
    val metadata: NotebookMetadata = NotebookMetadata(),
    val cells: List<NotebookCell> = emptyList(),
) {
    fun withCell(cell: NotebookCell): NotebookDocument =
        copy(cells = cells.map { if (it.id == cell.id) cell else it })

    fun removeCell(cellId: String): NotebookDocument =
        copy(cells = cells.filterNot { it.id == cellId })

    fun addCell(cell: NotebookCell, afterId: String? = null): NotebookDocument {
        val index = cells.indexOfFirst { it.id == afterId }
        val target = if (index < 0) cells.size else index + 1
        return copy(cells = cells.toMutableList().apply { add(target, cell) })
    }

    fun moveCell(cellId: String, delta: Int): NotebookDocument {
        val from = cells.indexOfFirst { it.id == cellId }
        if (from < 0) return this
        val to = (from + delta).coerceIn(0, cells.lastIndex)
        if (to == from) return this
        val list = cells.toMutableList()
        list.add(to, list.removeAt(from))
        return copy(cells = list)
    }
}

@Serializable
data class NotebookMetadata(
    val kernelspec: KernelSpec = KernelSpec(),
    @SerialName("language_info") val languageInfo: LanguageInfo = LanguageInfo(),
    val colab: JsonElement? = null,
)

@Serializable
data class KernelSpec(
    val name: String = "python3",
    @SerialName("display_name") val displayName: String = "Python 3",
)

@Serializable
data class LanguageInfo(
    val name: String = "python",
    val version: String = "3.11",
)

@Serializable
data class CellMetadata(
    val id: String? = null,
    val collapsed: Boolean = false,
    val tags: List<String> = emptyList(),
    val colab: JsonElement? = null,
)

@Serializable
data class NotebookCell(
    val id: String = UUID.randomUUID().toString(),
    @SerialName("cell_type") val cellType: String = "code",
    @Serializable(with = MultilineStringSerializer::class) val source: String = "",
    val metadata: CellMetadata = CellMetadata(),
    val outputs: List<CellOutput> = emptyList(),
    @SerialName("execution_count") val executionCount: Int? = null,
) {
    val isCode: Boolean get() = cellType == "code"
    val isMarkdown: Boolean get() = cellType == "markdown"

    companion object {
        fun code(source: String = "") = NotebookCell(cellType = "code", source = source)
        fun markdown(source: String = "") = NotebookCell(cellType = "markdown", source = source)
    }
}

@Serializable
data class CellOutput(
    @SerialName("output_type") val outputType: String = "stream",
    val name: String = "",
    @Serializable(with = MultilineStringSerializer::class) val text: String = "",
    val data: Map<String, JsonElement> = emptyMap(),
    val ename: String = "",
    val evalue: String = "",
    val traceback: List<String> = emptyList(),
    @SerialName("execution_count") val executionCount: Int? = null,
)

object NotebookCodec {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        prettyPrint = true
    }

    fun parse(text: String): NotebookDocument = json.decodeFromString(NotebookDocument.serializer(), text)

    fun serialize(document: NotebookDocument): String =
        json.encodeToString(NotebookDocument.serializer(), document)
}
