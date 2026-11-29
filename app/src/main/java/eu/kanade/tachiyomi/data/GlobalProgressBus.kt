package eu.kanade.tachiyomi.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide progress banner. Any long-running task (library update, sync, backup) can publish
 * a short label and optional progress; the home scaffold renders it above the content.
 */
object GlobalProgressBus {

    data class State(
        val label: String,
        val completed: Int? = null,
        val total: Int? = null,
    )

    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state.asStateFlow()

    fun start(label: String) {
        _state.value = State(label)
    }

    fun progress(label: String, completed: Int, total: Int) {
        _state.value = State(label, completed, total.takeIf { it > 0 })
    }

    fun finish() {
        _state.value = null
    }
}
