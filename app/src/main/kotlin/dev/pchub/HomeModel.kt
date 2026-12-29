package dev.pchub

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the home screen shows and does. */
class HomeModel(app: Application) : AndroidViewModel(app) {
    private class Live(val power: Power = Power.Checking, val note: String? = null, val since: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow())

    private val store = PcStore(app)
    private var saved by mutableStateOf(store.load())
    private val live = mutableStateMapOf<String, Live>()
    private val misses = mutableMapOf<String, Int>()
    private var watching: Job? = null

    private var pickedId by mutableStateOf<String?>(null)

    /** Set when a PC is ready to open. The activity opens Windows App, then calls [opened]. */
    var toOpen by mutableStateOf<SavedPc?>(null)
        private set

    val pcs: List<PcView>
        get() = saved.map { pc ->
            val now = live[pc.id] ?: Live()
            PcView(pc.id, pc.name, pc.computer, now.power, now.note ?: describe(now.power), pc.shortcut != null)
        }
    val selected: PcView? get() = pcs.find { it.id == pickedId } ?: pcs.firstOrNull()

    private fun describe(power: Power) = when (power) {
        Power.Checking -> "Checking"
        Power.On -> "On and ready"
        Power.Waking -> "Waking up"
        Power.Stopping -> "Shutting down"
        Power.Off -> "Switched off"
    }

    fun find(id: String) = saved.find { it.id == id }

    fun select(id: String) {
        pickedId = id
    }

    /** Adds a PC, or refreshes its details if it was added before. */
    fun add(pc: SavedPc) {
        val before = find(pc.id)
        change(if (before == null) saved + pc else saved.map { if (it.id == pc.id) pc.copy(name = it.name, shortcut = it.shortcut) else it })
        pickedId = pc.id
    }

    fun rename(id: String, name: String) = edit(id) { it.copy(name = name.trim().ifEmpty { it.computer }) }

    fun link(id: String, shortcut: String) = edit(id) { it.copy(shortcut = shortcut) }

    fun remove(id: String) {
        change(saved.filter { it.id != id })
        live.remove(id)
    }

    private fun edit(id: String, how: (SavedPc) -> SavedPc) = change(saved.map { if (it.id == id) how(it) else it })

    private fun change(pcs: List<SavedPc>) {
        saved = pcs
        store.save(pcs)
    }

    /** Checks every PC again and again while the app is on screen. */
    fun startWatching() {
        if (watching?.isActive == true) return
        watching = viewModelScope.launch {
            while (true) {
                coroutineScope { saved.forEach { launch { check(it) } } }
                delay(2.seconds)
            }
        }
    }

    fun stopWatching() {
        watching?.cancel()
    }

    private suspend fun check(pc: SavedPc) {
        val ready = Network.isReady(pc.address)
        val now = live[pc.id] ?: Live()
        misses[pc.id] = if (ready) 0 else (misses[pc.id] ?: 0) + 1
        when (now.power) {
            Power.Waking -> when {
                ready -> set(pc, Power.On)
                now.since.elapsedNow() > 4.minutes -> set(pc, Power.Off, "Didn't wake up. Try again.")
                else -> Network.wake(pc.id)
            }
            Power.Stopping -> when {
                !ready && misses[pc.id]!! >= 2 -> set(pc, Power.Off)
                now.since.elapsedNow() > 2.minutes -> set(pc, Power.On, "Still on. It didn't shut down.")
            }
            // One missed answer can be a Wi-Fi hiccup, so it takes two to call a PC off.
            Power.On -> if (!ready && misses[pc.id]!! >= 2) set(pc, Power.Off)
            Power.Off, Power.Checking -> if (ready) set(pc, Power.On) else if (now.power == Power.Checking) set(pc, Power.Off)
        }
    }

    /** The big button. Opens the selected PC if it is on, or wakes it if it is off. Waking never opens it. */
    fun press() {
        val pc = selected?.let { find(it.id) } ?: return
        when (live[pc.id]?.power ?: Power.Checking) {
            Power.On -> open(pc)
            Power.Off -> {
                set(pc, Power.Waking)
                viewModelScope.launch { Network.wake(pc.id) }
            }
            Power.Checking, Power.Waking, Power.Stopping -> Unit
        }
    }

    private fun open(pc: SavedPc) {
        set(pc, Power.On, if (pc.shortcut == null) "On, but not linked to Windows App" else "Opening Remote Desktop")
        toOpen = pc
    }

    fun opened(problem: String? = null) {
        val pc = toOpen ?: return
        toOpen = null
        if (problem != null) set(pc, Power.On, problem)
    }

    fun clearNotes() {
        live.keys.toList().forEach { id -> live[id]?.let { if (it.power == Power.On && it.note != null) live[id] = Live(Power.On) } }
    }

    fun shutDown() {
        val pc = selected?.let { find(it.id) } ?: return
        set(pc, Power.Stopping)
        viewModelScope.launch {
            try {
                Network.shutDown(pc.address, pc.hostKey)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("PcHub", "Shut down failed", e)
                set(pc, Power.On, "Couldn't shut down. Has this PC been set up?")
            }
        }
    }

    private fun set(pc: SavedPc, power: Power, note: String? = null) {
        live[pc.id] = Live(power, note)
    }
}
