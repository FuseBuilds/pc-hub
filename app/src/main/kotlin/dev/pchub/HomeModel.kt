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

/** What the home screen shows and does, and the open desktop. */
class HomeModel(app: Application) : AndroidViewModel(app) {
    private class Live(val power: Power = Power.Checking, val note: String? = null, val since: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow())

    private val store = PcStore(app)
    private var saved by mutableStateOf(store.load())
    private val live = mutableStateMapOf<String, Live>()
    private val misses = mutableMapOf<String, Int>()
    private var watching: Job? = null

    private val signIns = SignIns(app)
    private var signedIn by mutableStateOf(saved.map(SavedPc::id).filter(signIns::has).toSet())
    private var pickedId by mutableStateOf<String?>(null)

    /** The Remote Desktop session on screen, if any. It outlives a change of app, so you can come back to it. */
    var desktop by mutableStateOf<Desktop?>(null)
        private set
    private var leaving: Job? = null

    /** Set when Connect is tapped. The activity opens the PC, then calls [opened]. */
    var toOpen by mutableStateOf<SavedPc?>(null)
        private set

    val pcs: List<PcView>
        get() = saved.map { pc ->
            val now = live[pc.id] ?: Live()
            PcView(pc.id, pc.name, pc.computer, now.power, now.note ?: describe(now.power), pc.shortcut != null, pc.id in signedIn, usernameFor(pc))
        }
    val selected: PcView? get() = pcs.find { it.id == pickedId } ?: pcs.firstOrNull()

    /** Most likely the same person uses every PC, so another PC's username is a good guess. */
    private fun usernameFor(pc: SavedPc) = pc.username ?: saved.firstNotNullOfOrNull { it.username }.orEmpty()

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
        change(if (before == null) saved + pc else saved.map { if (it.id == pc.id) pc.copy(name = it.name, shortcut = it.shortcut, certificate = it.certificate, username = pc.username ?: it.username) else it })
        pickedId = pc.id
    }

    fun rename(id: String, name: String) = edit(id) { it.copy(name = name.trim().ifEmpty { it.computer }) }

    fun link(id: String, shortcut: String) = edit(id) { it.copy(shortcut = shortcut) }

    fun remove(id: String) {
        change(saved.filter { it.id != id })
        live.remove(id)
        signIns.forget(id)
        signedIn = signedIn - id
    }

    /** Needs a recent fingerprint, like [signInFor]. */
    fun saveSignIn(id: String, signIn: SignIn) {
        signIns.save(id, signIn)
        signedIn = signedIn + id
        edit(id) { it.copy(username = signIn.username) }
    }

    fun signInFor(id: String): SignIn? = signIns.load(id).also { if (it == null) signedIn = signedIn - id }

    fun openDesktop(pc: SavedPc, signIn: SignIn, width: Int, height: Int) {
        closeDesktop()
        desktop = Desktop(getApplication(), pc, signIn, width, height) { certificate -> edit(pc.id) { it.copy(certificate = certificate) } }.also(Desktop::start)
    }

    fun closeDesktop() {
        desktop?.close()
        desktop = null
    }

    override fun onCleared() = closeDesktop()

    private fun edit(id: String, how: (SavedPc) -> SavedPc) = change(saved.map { if (it.id == id) how(it) else it })

    private fun change(pcs: List<SavedPc>) {
        saved = pcs
        store.save(pcs)
    }

    /** Checks every PC again and again while the app is on screen. */
    fun startWatching() {
        leaving?.cancel()
        desktop?.setForeground(true)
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
        desktop?.setForeground(false)
        // The PC keeps everything open, so there is no need to hold an unused connection.
        leaving = viewModelScope.launch {
            delay(10.minutes)
            closeDesktop()
        }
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
            Power.On -> toOpen = pc
            Power.Off -> {
                set(pc, Power.Waking)
                viewModelScope.launch { Network.wake(pc.id) }
            }
            Power.Checking, Power.Waking, Power.Stopping -> Unit
        }
    }

    fun opened() {
        toOpen = null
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
