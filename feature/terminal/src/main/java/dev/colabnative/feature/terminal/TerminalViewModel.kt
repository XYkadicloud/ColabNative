package dev.colabnative.feature.terminal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colabnative.core.jupyter.RuntimeSessionManager
import dev.colabnative.core.jupyter.TerminalSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TerminalUiState(
    val lines: List<String> = emptyList(),
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val error: String? = null,
)

class TerminalViewModel(
    private val sessions: RuntimeSessionManager,
) : ViewModel() {

    private val buffer = TerminalBuffer()
    private val _state = MutableStateFlow(TerminalUiState())
    val state: StateFlow<TerminalUiState> = _state.asStateFlow()

    private var session: TerminalSession? = null
    private var collector: Job? = null

    fun connect() {
        if (session != null) return
        val created = sessions.createTerminal()
        val terminal = created.getOrElse { error ->
            _state.update { it.copy(error = "无法创建终端：${error.message}") }
            return
        }
        session = terminal
        _state.update { it.copy(connecting = true, error = null) }
        viewModelScope.launch {
            terminal.start()
                .onFailure { e -> _state.update { it.copy(connecting = false, error = e.message) } }
            collector = viewModelScope.launch {
                terminal.output.collect { chunk ->
                    buffer.append(chunk)
                    _state.update { it.copy(lines = buffer.snapshot(), connected = terminal.connected, connecting = false) }
                }
            }
        }
    }

    fun send(text: String) {
        if (text.isEmpty()) return
        session?.sendInput(text)
    }

    fun sendKey(key: TerminalKey) {
        send(key.sequence)
    }

    fun clear() {
        buffer.clear()
        _state.update { it.copy(lines = listOf()) }
    }

    fun disconnect() {
        collector?.cancel()
        collector = null
        session?.close()
        session = null
        _state.update { it.copy(connected = false) }
    }

    override fun onCleared() {
        super.onCleared()
        disconnect()
    }

    companion object {
        fun factory(sessions: RuntimeSessionManager) = viewModelFactory {
            initializer { TerminalViewModel(sessions) }
        }
    }
}

enum class TerminalKey(val label: String, val sequence: String) {
    CtrlC("Ctrl+C", "\u0003"),
    CtrlD("Ctrl+D", "\u0004"),
    CtrlL("Ctrl+L", "\u000C"),
    Tab("Tab", "\t"),
    Esc("Esc", "\u001b"),
    Up("↑", "\u001b[A"),
    Down("↓", "\u001b[B"),
    Right("→", "\u001b[C"),
    Left("←", "\u001b[D"),
    Enter("Enter", "\r"),
}
