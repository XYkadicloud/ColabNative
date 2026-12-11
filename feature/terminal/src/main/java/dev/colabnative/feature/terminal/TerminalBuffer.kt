package dev.colabnative.feature.terminal

/**
 * 极简终端缓冲区：处理 \n、\r（行内覆盖）、\b，并原样保留 ANSI 序列交给渲染层着色。
 * 足以支撑 pip install、nvidia-smi、训练日志这类输出。
 */
class TerminalBuffer(private val maxLines: Int = 2000) {

    private val lines = ArrayDeque<String>()
    private val current = StringBuilder()
    private var cursor = 0

    fun append(chunk: String) {
        var i = 0
        while (i < chunk.length) {
            val char = chunk[i]
            when {
                char == '\u001b' -> {
                    val start = i
                    i++
                    if (i < chunk.length && chunk[i] == '[') {
                        i++
                        while (i < chunk.length && !chunk[i].isLetter()) i++
                        if (i < chunk.length) i++
                    }
                    val sequence = chunk.substring(start, i)
                    if (cursor < current.length) {
                        current.insert(cursor, sequence)
                    } else {
                        current.append(sequence)
                    }
                    cursor += sequence.length
                }

                char == '\r' -> {
                    cursor = 0
                    i++
                }

                char == '\n' -> {
                    pushLine()
                    i++
                }

                char == '\b' -> {
                    if (cursor > 0) {
                        current.deleteCharAt(cursor - 1)
                        cursor--
                    }
                    i++
                }

                char == '\u0007' -> i++

                else -> {
                    if (cursor < current.length) {
                        current.setCharAt(cursor, char)
                    } else {
                        current.append(char)
                    }
                    cursor++
                    i++
                }
            }
        }
    }

    private fun pushLine() {
        lines.addLast(current.toString())
        while (lines.size > maxLines) lines.removeFirst()
        current.clear()
        cursor = 0
    }

    fun snapshot(): List<String> = lines.toList() + current.toString()

    fun clear() {
        lines.clear()
        current.clear()
        cursor = 0
    }
}
