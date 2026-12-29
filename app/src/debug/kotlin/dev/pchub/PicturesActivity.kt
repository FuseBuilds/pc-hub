package dev.pchub

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.pchub.ui.DesktopScreen
import dev.pchub.ui.HomeScreen
import dev.pchub.ui.Palette
import dev.pchub.ui.PcHubTheme

/** Shows the app's screens with made-up PCs, for the pictures in the README. Connects to nothing. Debug builds only. */
class PicturesActivity : ComponentActivity() {
    private inner class Pretend : Desktop(this@PicturesActivity, SavedPc("0", "Study", "STUDY-PC", "", ""), SignIn("", ""), 0, 0, {}) {
        override fun mouse(x: Int, y: Int, flags: Int) {}
        override fun key(code: Int, down: Boolean) {}
        override fun character(character: Char) {}
        override fun askForSize(width: Int, height: Int): Boolean {
            onResized(width, height)
            draw(this)
            return true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.insetsController?.hide(android.view.WindowInsets.Type.systemBars())
        val screen = intent.getStringExtra("screen")
        val pcs = listOf(
            PcView("0", "Study", "STUDY-PC", Power.On, "On and ready", true, true, "sam"),
            PcView("1", "Living room", "LIVING-ROOM-PC", Power.Off, "Switched off", true, true, "sam"),
            PcView("2", "Workshop", "WORKSHOP-PC", Power.Off, "Switched off", true, true, "sam"),
        )
        val desktop = Pretend()
        desktop.onConnected(1280, 2652)
        draw(desktop)
        setContent {
            PcHubTheme {
                if (screen == "desktop") DesktopScreen(desktop, { finish() }, {}, {})
                else Box(Modifier.fillMaxSize().background(Palette.Ground).padding(top = 36.dp)) {
                    HomeScreen(pcs, pcs[if (screen == "off") 1 else 0], {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {})
                }
            }
        }
    }

    /** A simple drawing of a desktop: a background, a window with a note, and a taskbar. */
    private fun draw(desktop: Desktop) = Canvas(desktop.picture!!).run {
        val wide = width.toFloat()
        val high = height.toFloat()
        val pen = Paint(Paint.ANTI_ALIAS_FLAG)
        fun box(left: Float, top: Float, right: Float, bottom: Float, round: Float, color: Int) {
            pen.color = color
            drawRoundRect(left, top, right, bottom, round, round, pen)
        }
        pen.shader = LinearGradient(0f, 0f, wide, high, intArrayOf(Color.rgb(24, 42, 92), Color.rgb(92, 62, 140), Color.rgb(230, 126, 110)), null, Shader.TileMode.CLAMP)
        drawRect(0f, 0f, wide, high, pen)
        pen.shader = null
        for ((row, name) in listOf("Photos", "Music", "Projects").withIndex()) {
            val top = 90f + row * 230
            box(70f, top + 14, 140f, top + 50, 12f, Color.rgb(240, 190, 80))
            box(70f, top + 28, 190f, top + 118, 12f, Color.rgb(255, 212, 110))
            pen.color = Color.WHITE
            pen.textSize = 36f
            pen.textAlign = Paint.Align.CENTER
            drawText(name, 130f, top + 166, pen)
        }
        pen.textAlign = Paint.Align.LEFT
        box(110f, 860f, wide - 110, 1760f, 24f, Color.rgb(250, 250, 252))
        box(110f, 860f, wide - 110, 960f, 24f, Color.rgb(226, 229, 238))
        drawRect(110f, 930f, wide - 110, 960f, pen)
        pen.color = Color.rgb(40, 44, 60)
        pen.textSize = 40f
        drawText("Weekend list", 150f, 924f, pen)
        pen.strokeWidth = 4f
        drawLine(wide - 190, 896f, wide - 164, 922f, pen)
        drawLine(wide - 164, 896f, wide - 190, 922f, pen)
        pen.textSize = 46f
        for ((row, line) in listOf("Back up the photos", "Fix the shelf in the workshop", "Find a film for Saturday", "Water the tomatoes").withIndex()) drawText("\u2022  $line", 170f, 1060f + row * 88, pen)
        box(0f, high - 110, wide, high, 0f, Color.rgb(28, 30, 48))
        for ((place, color) in listOf(Color.rgb(90, 170, 255), Color.rgb(255, 212, 110), Color.rgb(130, 210, 150), Color.rgb(240, 130, 130)).withIndex()) {
            val left = wide / 2 - 190 + place * 100
            box(left, high - 86, left + 62, high - 24, 14f, color)
        }
    }
}
