package dev.pchub

import android.content.pm.ActivityInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import dev.pchub.ui.DesktopScreen
import dev.pchub.ui.DesktopView
import dev.pchub.ui.PcHubTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Plays gestures and typing on a pretend desktop and logs what the PC would be sent. Connects to nothing. Debug builds only. */
class TrackpadTestActivity : ComponentActivity() {
    private val sent = mutableListOf<String>()

    private inner class Pretend : Desktop(this@TrackpadTestActivity, SavedPc("0", "Test", "Test", "", ""), SignIn("", ""), 0, 0, {}) {
        override fun mouse(x: Int, y: Int, flags: Int) = note(
            when {
                flags == 0x0800 -> "move $x,$y"
                flags and 0x0600 != 0 -> (if (flags and 0x0200 != 0) "wheel " else "across ") + (flags and 0xFF).let { if (flags and 0x100 != 0) it - 256 else it }
                else -> (if (flags and 0x1000 != 0) "left" else "right") + if (flags and 0x8000 != 0) " down" else " up"
            },
        )
        override fun key(code: Int, down: Boolean) = note("key ${code.toString(16)} ${if (down) "down" else "up"}")
        override fun character(character: Char) = note("char $character")
        override fun askForSize(width: Int, height: Int): Boolean {
            Log.i("PcHubTest", "asked for ${width}x$height")
            onResized(width, height)
            fill(this)
            return true
        }
        private fun note(what: String) {
            // Only the last of a run of moves matters.
            if (what.startsWith("move") && sent.lastOrNull()?.startsWith("move") == true) sent.removeAt(sent.lastIndex)
            sent += what
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.insetsController?.hide(android.view.WindowInsets.Type.systemBars())
        if (intent.getBooleanExtra("sideways", false)) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        val desktop = Pretend()
        desktop.onConnected(1280, 2672)
        fill(desktop)
        setContent { PcHubTheme { DesktopScreen(desktop, { finish() }, {}, {}) } }
        lifecycleScope.launch {
            delay(1200)
            val view = find(window.decorView)!!
            val x = view.width * 0.4f
            val y = view.height * 0.5f
            fun check(name: String) {
                Log.i("PcHubTest", "$name: ${sent.joinToString(" | ")}")
                sent.clear()
            }
            play(view, 200, listOf(x to y), listOf(x + 200 to y + 60)); check("drag one finger")
            play(view, 60, listOf(x to y), listOf(x to y)); delay(400); check("tap")
            play(view, 60, listOf(x to y), listOf(x to y)); delay(80)
            play(view, 60, listOf(x to y), listOf(x to y)); delay(400); check("double tap")
            play(view, 60, listOf(x to y), listOf(x to y)); delay(80)
            play(view, 300, listOf(x to y), listOf(x + 150 to y)); delay(300); check("tap then drag")
            play(view, 60, listOf(x to y, x + 200 to y), listOf(x to y, x + 200 to y)); delay(300); check("two-finger tap")
            play(view, 250, listOf(x to y, x + 200 to y), listOf(x to y - 300, x + 200 to y - 300)); delay(300); check("two fingers up")
            play(view, 250, listOf(x to y, x + 200 to y), listOf(x to y + 300, x + 200 to y + 300)); delay(300); check("two fingers down")
            play(view, 300, listOf(x to y, x + 100 to y), listOf(x - 100 to y, x + 200 to y)); delay(300); check("pinch out")
            play(view, 300, listOf(x to y, x + 200 to y), listOf(x + 250 to y + 300, x + 450 to y + 300)); delay(300); check("two fingers when zoomed")
            play(view, 200, listOf(x to y), listOf(x - 200 to y)); check("drag when zoomed")

            val typing = view.onCreateInputConnection(EditorInfo())
            typing.commitText("Hi £", 1); check("type")
            typing.setComposingText("teh", 1); typing.commitText("the ", 1); check("corrected word")
            typing.commitText("\n", 1); check("enter")
            view.keys.ctrl = true; typing.commitText("c", 1); typing.commitText("c", 1); check("ctrl then c, c")
            view.keys.alt = true; view.keys.press(dev.pchub.ui.Keys.TAB); check("alt then tab")
            Log.i("PcHubTest", "done")
            view.showKeyboard()
        }
    }

    private fun fill(desktop: Desktop) = Canvas(desktop.picture!!).run {
        drawColor(Color.rgb(0, 90, 140))
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 44f }
        for (x in 0..2700 step 300) for (y in 0..2700 step 200) drawText("$x,$y", x.toFloat(), y + 40f, pen)
    }

    private fun find(view: View): DesktopView? = view as? DesktopView ?: (view as? ViewGroup)?.let { group ->
        (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it)) }
    }

    /** Moves one or two fingers from one place to another in [millis]. */
    private suspend fun play(view: View, millis: Long, from: List<Pair<Float, Float>>, to: List<Pair<Float, Float>>) {
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, count: Int, part: Float) {
            val ids = Array(count) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
            val at = Array(count) {
                MotionEvent.PointerCoords().apply {
                    x = from[it].first + (to[it].first - from[it].first) * part
                    y = from[it].second + (to[it].second - from[it].second) * part
                    pressure = 1f
                    size = 1f
                }
            }
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, count, ids, at, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        send(MotionEvent.ACTION_DOWN, 1, 0f)
        if (from.size == 2) send(MotionEvent.ACTION_POINTER_DOWN or second, 2, 0f)
        val steps = (millis / 10).toInt()
        for (step in 1..steps) {
            delay(10)
            send(MotionEvent.ACTION_MOVE, from.size, step / steps.toFloat())
        }
        if (from.size == 2) send(MotionEvent.ACTION_POINTER_UP or second, 2, 1f)
        send(MotionEvent.ACTION_UP, 1, 1f)
    }
}
