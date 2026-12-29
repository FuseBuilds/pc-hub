package dev.pchub

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What the home screen shows and does.
 *
 * The PCs are samples and nothing here reaches a real PC yet. Wake, connect and shut down come with version 1.
 */
class HomeModel : ViewModel() {
    var pcs by mutableStateOf(
        listOf(
            Pc("study", "Study", Power.On),
            Pc("downstairs", "Downstairs", Power.Waking),
            Pc("workshop", "Workshop", Power.Off),
        ),
    )
        private set

    var selectedId by mutableStateOf(pcs.first().id)
        private set

    val selected: Pc get() = pcs.first { it.id == selectedId }

    fun select(id: String) {
        selectedId = id
    }

    /** Opens the selected PC, waking it first if it is off. */
    fun connect() {
        val id = selectedId
        if (selected.power != Power.Off) {
            update(id) { it.copy(power = Power.On, note = OPENING) }
            return
        }
        update(id) { it.copy(power = Power.Waking, note = null) }
        viewModelScope.launch {
            delay(4.seconds)
            update(id) { if (it.power == Power.Waking) it.copy(power = Power.On, note = OPENING) else it }
        }
    }

    fun shutDown() = update(selectedId) { it.copy(power = Power.Off, note = "Shutting down") }

    private fun update(id: String, change: (Pc) -> Pc) {
        pcs = pcs.map { if (it.id == id) change(it) else it }
    }

    private companion object {
        const val OPENING = "Opening Remote Desktop"
    }
}
