package dev.colabnative.feature.notebook

import dev.colabnative.core.jupyter.CellOutput
import kotlinx.serialization.json.JsonPrimitive

/** 单元格输出的可渲染形态。 */
sealed interface OutputUi {
    data class Text(val text: String, val stream: String) : OutputUi
    data class Image(val base64: String, val mime: String) : OutputUi
    data class Html(val html: String) : OutputUi
    data class Plain(val text: String) : OutputUi
    data class Error(val ename: String, val evalue: String, val traceback: List<String>) : OutputUi
}

data class CellUi(
    val id: String,
    val cellType: String,
    val source: String,
    val outputs: List<OutputUi> = emptyList(),
    val executionCount: Int? = null,
    val running: Boolean = false,
    val queued: Boolean = false,
) {
    val isCode: Boolean get() = cellType == "code"
    val isMarkdown: Boolean get() = cellType == "markdown"
}

fun OutputUi.toCellOutput(): CellOutput = when (this) {
    is OutputUi.Text -> CellOutput(outputType = "stream", name = stream, text = text)
    is OutputUi.Image -> CellOutput(outputType = "display_data", data = mapOf(mime to JsonPrimitive(base64)))
    is OutputUi.Html -> CellOutput(outputType = "display_data", data = mapOf("text/html" to JsonPrimitive(html)))
    is OutputUi.Plain -> CellOutput(outputType = "execute_result", data = mapOf("text/plain" to JsonPrimitive(text)))
    is OutputUi.Error -> CellOutput(outputType = "error", ename = ename, evalue = evalue, traceback = traceback)
}

fun CellUi.toCellOutput(): CellOutput = when (val last = outputs.lastOrNull()) {
    null -> CellOutput(outputType = "stream", name = "stdout", text = "")
    is OutputUi.Text -> CellOutput(outputType = "stream", name = last.stream, text = last.text)
    is OutputUi.Image -> CellOutput(
        outputType = "display_data",
        data = mapOf(last.mime to JsonPrimitive(last.base64)),
    )
    is OutputUi.Error -> CellOutput(
        outputType = "error",
        ename = last.ename,
        evalue = last.evalue,
        traceback = last.traceback,
    )
    is OutputUi.Html -> CellOutput(outputType = "display_data", data = mapOf("text/html" to JsonPrimitive(last.html)))
    is OutputUi.Plain -> CellOutput(outputType = "execute_result", data = mapOf("text/plain" to JsonPrimitive(last.text)))
}

fun CellOutput.toOutputUi(): OutputUi? = when (outputType) {
    "stream" -> OutputUi.Text(text, name.ifBlank { "stdout" })
    "error" -> OutputUi.Error(ename, evalue, traceback)
    else -> {
        val image = data["image/png"] ?: data["image/jpeg"]
        val html = data["text/html"]
        val plain = data["text/plain"]
        when {
            image != null -> OutputUi.Image((image as? JsonPrimitive)?.content.orEmpty(), if (data.containsKey("image/png")) "image/png" else "image/jpeg")
            html != null -> OutputUi.Html((html as? JsonPrimitive)?.content.orEmpty())
            plain != null -> OutputUi.Plain((plain as? JsonPrimitive)?.content.orEmpty())
            else -> null
        }
    }
}
