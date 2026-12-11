package dev.colabnative.feature.runtime

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colabnative.core.colabapi.Runtime
import dev.colabnative.core.colabapi.RuntimeRepository
import dev.colabnative.core.colabapi.RuntimeSpec
import dev.colabnative.core.colabapi.Subscription
import dev.colabnative.core.jupyter.RuntimeSessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RuntimeUiState(
    val loading: Boolean = true,
    val subscription: Subscription? = null,
    val specs: List<RuntimeSpec> = emptyList(),
    val active: Runtime? = null,
    val progress: String? = null,
    val error: String? = null,
    val connected: Boolean = false,
)

class RuntimeViewModel(
    private val runtimes: RuntimeRepository,
    private val sessions: RuntimeSessionManager,
) : ViewModel() {

    private val _state = MutableStateFlow(RuntimeUiState())
    val state: StateFlow<RuntimeUiState> = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            sessions.active.collect { active ->
                _state.update { current ->
                    current.copy(
                        active = active?.runtime ?: current.active,
                        connected = active != null,
                    )
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            val subscription = runtimes.subscription()
            val specs = runtimes.specs()
            val existing = sessions.active.value?.runtime
                ?: runtimes.runtimes().getOrNull()?.firstOrNull { it.isActive }

            _state.update {
                it.copy(
                    loading = false,
                    subscription = subscription.getOrNull() ?: it.subscription,
                    specs = specs.getOrNull() ?: it.specs,
                    active = existing,
                    error = (subscription.exceptionOrNull() ?: specs.exceptionOrNull())?.message,
                )
            }
        }
    }

    fun create(spec: RuntimeSpec) {
        if (_state.value.progress != null) return
        viewModelScope.launch {
            _state.update { it.copy(progress = "正在申请 ${spec.key.uppercase()}…", error = null) }
            sessions.connect(spec.key) { message ->
                _state.update { it.copy(progress = message) }
            }.onSuccess { active ->
                _state.update { it.copy(active = active.runtime, progress = null, connected = true) }
            }.onFailure { error ->
                _state.update { it.copy(progress = null, error = error.message) }
            }
        }
    }

    fun resume(runtime: Runtime) {
        viewModelScope.launch {
            _state.update { it.copy(progress = "正在连接已有运行时…", error = null) }
            sessions.attach(runtime)
                .onSuccess { _state.update { s -> s.copy(progress = null, connected = true) } }
                .onFailure { e -> _state.update { s -> s.copy(progress = null, error = e.message) } }
        }
    }

    fun release() {
        val active = _state.value.active ?: return
        viewModelScope.launch {
            _state.update { it.copy(progress = "正在释放 ${active.acceleratorLabel}…") }
            sessions.detach()
            runtimes.deleteRuntime(active.name) { message ->
                _state.update { it.copy(progress = message) }
            }.onSuccess {
                _state.update { it.copy(active = null, connected = false, progress = null) }
            }.onFailure { e ->
                _state.update { it.copy(progress = null, error = e.message) }
            }
        }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    companion object {
        fun factory(runtimes: RuntimeRepository, sessions: RuntimeSessionManager) = viewModelFactory {
            initializer { RuntimeViewModel(runtimes, sessions) }
        }
    }
}
