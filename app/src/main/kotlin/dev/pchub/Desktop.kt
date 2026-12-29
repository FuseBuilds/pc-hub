package dev.pchub

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.freerdp.freerdpcore.services.LibFreeRDP
import java.util.concurrent.CompletableFuture

/** One Remote Desktop session. Open only so that a debug test can watch what is sent. The engine calls back on its own threads, and everything Compose reads is changed on the main one. */
open class Desktop(
    private val context: Context,
    val pc: SavedPc,
    private val signIn: SignIn,
    private val width: Int,
    private val height: Int,
    /** Called with the PC's certificate once Windows has accepted the sign-in, which proves it is the right PC. */
    private val onTrusted: (String) -> Unit,
) : LibFreeRDP.Listener {
    sealed interface State {
        data object Opening : State
        data object Open : State
        data object Reconnecting : State

        /** The PC shows a different certificate from last time, and the engine is waiting for an answer. */
        data object NewCertificate : State

        /** [refused] means Windows did not accept the username or password. */
        data class Ended(val problem: String?, val refused: Boolean = false) : State
    }

    var state by mutableStateOf<State>(State.Opening)
        private set

    /** The desktop as last painted. Null until it opens. */
    @Volatile
    var picture: Bitmap? = null
        private set

    /** The PC's own pointer picture. Null means the ordinary arrow. */
    class Pointer(val picture: Bitmap?, val hotX: Int, val hotY: Int)

    @Volatile
    var pointer: Pointer? = null
        private set

    /** Called on any thread when there is something new to draw. */
    @Volatile
    var onChanged: () -> Unit = {}

    private val main = Handler(Looper.getMainLooper())
    private val gate = Any()
    private var session = 0L
    private var live = false
    private var wasOpen = false
    private var closing = false
    private var certificate: String? = null
    private val answer = CompletableFuture<Boolean>()

    fun start() {
        val options = arrayOf(
            "PcHub", "/gdi:sw", "/client-hostname:PC-Hub", "/v:${pc.address}", "/u:${signIn.user}", "/d:${signIn.domain}",
            // Insists on the sign-in method that proves the PC's identity and never sends it the password in the open.
            "/sec:nla",
            "/size:${width}x$height", "/bpp:32", "/scale-desktop:200", "/scale-device:180",
            "/network:auto", "/gfx:AVC444,AVC420,RFX,progressive", "+fonts", "+wallpaper", "+themes", "+window-drag",
            "/disp", "-clipboard", "/audio-mode:2", "/kbd:unicode:on", "/auto-reconnect", "/log-level:WARN",
        )
        synchronized(gate) {
            session = LibFreeRDP.open(context, options, this)
            live = session != 0L && LibFreeRDP.connect(session)
            if (live) return
            if (session != 0L) LibFreeRDP.free(session)
        }
        state = State.Ended("The Remote Desktop engine didn't start.")
    }

    fun close() {
        closing = true
        answer.complete(false)
        withSession(LibFreeRDP::disconnect)
        if (state !is State.Ended) state = State.Ended(null)
    }

    fun answerCertificate(yes: Boolean) {
        closing = !yes
        state = if (yes) State.Opening else State.Ended(null)
        answer.complete(yes)
    }

    fun setForeground(foreground: Boolean) = withSession { LibFreeRDP.setForeground(it, foreground) }

    open fun mouse(x: Int, y: Int, flags: Int) = withSession { LibFreeRDP.sendMouse(it, x, y, flags) }

    open fun key(code: Int, down: Boolean) = withSession { LibFreeRDP.sendKey(it, code, down) }

    open fun character(character: Char) = withSession { LibFreeRDP.sendCharacter(it, character) }

    /** Asks Windows to reshape the desktop. Returns false if it is too early, so try again shortly. */
    open fun askForSize(width: Int, height: Int): Boolean = synchronized(gate) { live && LibFreeRDP.askForSize(session, width, height) }

    /** The engine frees the session a moment after it ends, so nothing may reach it from then on. */
    private inline fun withSession(action: (Long) -> Unit) = synchronized(gate) { if (live) action(session) }

    override fun onSignIn(username: StringBuilder, domain: StringBuilder, password: StringBuilder): Boolean {
        username.setLength(0)
        username.append(signIn.user)
        domain.setLength(0)
        domain.append(signIn.domain)
        password.setLength(0)
        password.append(signIn.password)
        return true
    }

    override fun onCertificate(fingerprint: String): Boolean {
        val known = certificate ?: pc.certificate
        if (known != null && known != fingerprint) {
            main.post { if (!closing) state = State.NewCertificate }
            if (!answer.get()) return false
        }
        certificate = fingerprint
        return true
    }

    override fun onConnected(width: Int, height: Int) {
        picture = blank(width, height)
        main.post {
            if (closing) return@post
            wasOpen = true
            certificate?.let(onTrusted)
            state = State.Open
        }
    }

    override fun onResized(width: Int, height: Int) {
        picture = blank(width, height)
        onChanged()
    }

    private fun blank(width: Int, height: Int) = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) }

    override fun onPainted(x: Int, y: Int, width: Int, height: Int) {
        LibFreeRDP.copyPicture(session, picture ?: return, x, y, width, height)
        onChanged()
        if (state == State.Reconnecting) main.post { if (state == State.Reconnecting) state = State.Open }
    }

    override fun onPointer(pixels: IntArray?, width: Int, height: Int, hotX: Int, hotY: Int) {
        pointer = when {
            pixels == null -> null
            pixels.isEmpty() -> Pointer(null, 0, 0)
            else -> Pointer(Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888), hotX, hotY)
        }
        onChanged()
    }

    override fun onReconnecting() {
        main.post { if (!closing) state = State.Reconnecting }
    }

    override fun onEnded(error: String) {
        synchronized(gate) { live = false }
        val ended = session
        main.post {
            if (!closing) {
                Log.w("PcHub", "Desktop ended: $error")
                state = explain(error)
            }
        }
        // The engine's thread makes this call just before it finishes, so give it time to finish.
        main.postDelayed({ LibFreeRDP.free(ended) }, 1000)
    }

    /** The engine gives its reasons in English sentences, listed in its errconnect.c. */
    private fun explain(error: String): State.Ended = when {
        "Logon failed" in error || "Wrong password" in error || "Credentials invalid" in error ->
            State.Ended("Windows refused the username or password.", refused = true)
        "locked out" in error -> State.Ended("Windows has locked this account for a while, after too many wrong passwords. Try again later.")
        "password" in error && ("expired" in error || "must be changed" in error) ->
            State.Ended("Windows says this password has expired. Change it, then enter the new one here.", refused = true)
        "Account restriction" in error || "not granted" in error || "privileges" in error ->
            State.Ended("Windows doesn't let this account use Remote Desktop.", refused = true)
        wasOpen && error.isEmpty() -> State.Ended("The PC closed the desktop.")
        wasOpen -> State.Ended("The connection to the PC was lost.")
        "connection failed" in error || "transport" in error -> State.Ended("The PC didn't answer.")
        else -> State.Ended("The desktop didn't open. The engine said: $error")
    }
}
