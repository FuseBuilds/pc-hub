package dev.pchub.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.pchub.Desktop
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Shows the PC's desktop and turns the whole of it into a laptop trackpad:
 * one finger moves the pointer, a tap clicks, two fingers scroll, a two-finger tap right-clicks, a pinch zooms, and a tap
 * followed at once by a drag holds the left button. While zoomed in, two fingers move the view and do not scroll.
 */
@SuppressLint("ViewConstructor")
class DesktopView(context: Context, private val desktop: Desktop) : View(context) {
    /** Types into the PC, including the modifier keys that wait for the next key. */
    val keys = Keys(desktop)

    /** How much of the bottom the keyboard hides, in pixels. */
    var covered = 0
        set(value) {
            if (field == value) return
            field = value
            follow()
        }

    private val density = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    // Where the PC's pointer is, in the PC's own pixels.
    private var pointerX = 0f
    private var pointerY = 0f

    private var zoom = 1f
    private var left = 0f
    private var top = 0f

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        keepScreenOn = true
        contentDescription = "The desktop of ${desktop.pc.name}"
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        desktop.onChanged = ::postInvalidateOnAnimation
        requestFocus()
    }

    override fun onDetachedFromWindow() {
        letGo()
        desktop.onChanged = {}
        removeCallbacks(reshape)
        super.onDetachedFromWindow()
    }

    // ---- Drawing

    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private val arrow = Path().apply {
        moveTo(0f, 0f); lineTo(0f, 17f); lineTo(4f, 13.2f); lineTo(6.6f, 19f); lineTo(9f, 18f); lineTo(6.4f, 12.2f); lineTo(12f, 12f); close()
    }
    private val arrowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val arrowEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
        strokeJoin = Paint.Join.ROUND
    }

    private fun scale(): Float {
        val picture = desktop.picture ?: return 1f
        return min(width.toFloat() / picture.width, height.toFloat() / picture.height) * zoom
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        follow()
        // Waits for the phone to finish turning.
        removeCallbacks(reshape)
        triesLeft = 20
        postDelayed(reshape, 250)
    }

    /** Gives the desktop the same shape as the phone. Windows takes the request only once the session has settled. */
    private val reshape = object : Runnable {
        override fun run() {
            val picture = desktop.picture ?: return
            val (wide, high) = desktopSize(width, height)
            if (picture.width == wide && picture.height == high) return
            if (!desktop.askForSize(wide, high) && --triesLeft > 0) postDelayed(this, 500)
        }
    }
    private var triesLeft = 0

    /** The desktop's size when it was last drawn, to notice when Windows changes it. */
    private var drawnWidth = 0
    private var drawnHeight = 0

    private fun noticeNewSize(width: Int, height: Int) {
        if (width == drawnWidth && height == drawnHeight) return
        // Keeps the pointer in the same part of the desktop. It starts in the middle.
        pointerX = if (drawnWidth == 0) width / 2f else pointerX * width / drawnWidth
        pointerY = if (drawnHeight == 0) height / 2f else pointerY * height / drawnHeight
        drawnWidth = width
        drawnHeight = height
        zoom = 1f
        follow()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        val picture = desktop.picture ?: return
        noticeNewSize(picture.width, picture.height)
        val scale = scale()
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(scale, scale)
        canvas.drawBitmap(picture, 0f, 0f, smooth)
        canvas.restore()

        canvas.save()
        canvas.translate(left + pointerX * scale, top + pointerY * scale)
        val pointer = desktop.pointer
        if (pointer == null) {
            canvas.scale(1.2f * density, 1.2f * density)
            canvas.drawPath(arrow, arrowFill)
            canvas.drawPath(arrow, arrowEdge)
        } else if (pointer.picture != null) {
            // Stays big enough to see when the desktop is shrunk to fit an upright phone.
            val size = max(scale, 0.8f)
            canvas.scale(size, size)
            canvas.drawBitmap(pointer.picture, -pointer.hotX.toFloat(), -pointer.hotY.toFloat(), smooth)
        }
        canvas.restore()
    }

    /** Moves the view just enough to keep the pointer in sight, clear of the edges and the keyboard. */
    private fun follow() {
        val picture = desktop.picture ?: return
        val scale = scale()
        left = place(left, pointerX * scale, picture.width * scale, width.toFloat())
        top = place(top, pointerY * scale, picture.height * scale, (height - covered).toFloat())
        invalidate()
    }

    private fun place(start: Float, pointer: Float, content: Float, room: Float): Float {
        val margin = margin(room)
        return within(min(max(start, margin - pointer), room - margin - pointer), content, room)
    }

    private fun margin(room: Float) = min(56 * density, room / 4)

    /** Stops the view going past the desktop's edges, and centres a desktop that fits. */
    private fun within(start: Float, content: Float, room: Float) =
        if (content <= room) (room - content) / 2 else start.coerceIn(room - content, 0f)

    /** After the view is moved, brings the pointer along if it would be left out of sight. */
    private fun bringPointer() {
        val picture = desktop.picture ?: return
        val scale = scale()
        val room = (height - covered).toFloat()
        left = within(left, picture.width * scale, width.toFloat())
        top = within(top, picture.height * scale, room)
        val x = pull(pointerX * scale, left, picture.width * scale, width.toFloat()) / scale
        val y = pull(pointerY * scale, top, picture.height * scale, room) / scale
        if (x != pointerX || y != pointerY) {
            pointerX = x.coerceIn(0f, picture.width - 1f)
            pointerY = y.coerceIn(0f, picture.height - 1f)
            send(MOVE)
        }
        invalidate()
    }

    private fun pull(pointer: Float, start: Float, content: Float, room: Float): Float {
        if (content <= room) return pointer
        val margin = margin(room)
        // At the desktop's own edge the pointer may go right up to it.
        val low = if (start >= 0f) 0f else margin - start
        val high = if (start <= room - content) content else room - margin - start
        return if (pointer < low) low else if (pointer > high) high else pointer
    }

    // ---- Trackpad

    private var fingers = 0
    private var moved = false
    private var downAt = 0L
    private var lastX = 0f
    private var lastY = 0f
    private var lastTime = 0L
    private var span = 0f
    private var startSpan = 0f
    private var twoFingers = TwoFingers.Undecided
    private var scrollX = 0f
    private var scrollY = 0f
    private var holding = false
    private val release = Runnable { letGo() }

    private enum class TwoFingers { Undecided, Scrolling, Moving, Zooming }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fingers = 1
                moved = false
                downAt = event.eventTime
                mark(event)
                // A finger landing right after a tap keeps the button held, so moving it now drags.
                removeCallbacks(release)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount == 2 && !(holding && moved)) {
                    fingers = 2
                    twoFingers = TwoFingers.Undecided
                    letGo()
                    startSpan = spanOf(event)
                    span = startSpan
                    scrollX = 0f
                    scrollY = 0f
                    mark(event)
                } else {
                    // A third finger, or a second one during a drag. Ignores them all until they lift.
                    fingers = 3
                }
            }
            MotionEvent.ACTION_MOVE -> when {
                fingers == 1 && event.pointerCount == 1 -> slide(event)
                fingers == 2 && event.pointerCount == 2 -> pair(event)
            }
            MotionEvent.ACTION_UP -> {
                val quick = event.eventTime - downAt < TAP_MS
                when {
                    fingers == 1 && !moved && quick -> tap()
                    fingers == 2 && !moved && quick -> {
                        button(RIGHT, true)
                        button(RIGHT, false)
                    }
                    else -> letGo()
                }
            }
            MotionEvent.ACTION_CANCEL -> letGo()
        }
        return true
    }

    private fun middleX(event: MotionEvent) = if (event.pointerCount >= 2) (event.getX(0) + event.getX(1)) / 2 else event.x
    private fun middleY(event: MotionEvent) = if (event.pointerCount >= 2) (event.getY(0) + event.getY(1)) / 2 else event.y
    private fun spanOf(event: MotionEvent) = hypot(event.getX(0) - event.getX(1), event.getY(0) - event.getY(1))

    private fun mark(event: MotionEvent) {
        lastX = middleX(event)
        lastY = middleY(event)
        lastTime = event.eventTime
    }

    private fun slide(event: MotionEvent) {
        val dx = event.x - lastX
        val dy = event.y - lastY
        if (!moved) {
            if (hypot(dx, dy) < slop) return
            // Starts from here, so the pointer does not jump by the distance it took to notice.
            moved = true
            mark(event)
            return
        }
        // Slow movements are precise, and quick ones cross the screen.
        val speed = hypot(dx, dy) / density / max(1L, event.eventTime - lastTime)
        val gain = 0.8f + min(speed * 0.9f, 1.7f)
        mark(event)
        val picture = desktop.picture ?: return
        val scale = scale()
        pointerX = (pointerX + dx * gain / scale).coerceIn(0f, picture.width - 1f)
        pointerY = (pointerY + dy * gain / scale).coerceIn(0f, picture.height - 1f)
        send(MOVE)
        follow()
    }

    private fun pair(event: MotionEvent) {
        val newSpan = spanOf(event)
        val dx = middleX(event) - lastX
        val dy = middleY(event) - lastY
        if (twoFingers == TwoFingers.Undecided) {
            val pinched = abs(newSpan - startSpan)
            val slid = hypot(dx, dy)
            if (max(pinched, slid) < slop) return
            moved = true
            twoFingers = if (pinched > slid * 1.5f) TwoFingers.Zooming else if (zoom > 1.02f) TwoFingers.Moving else TwoFingers.Scrolling
            span = newSpan
            mark(event)
            return
        }
        mark(event)
        if (twoFingers != TwoFingers.Scrolling) {
            left += dx
            top += dy
            if (twoFingers == TwoFingers.Zooming) {
                val before = scale()
                zoom = (zoom * newSpan / max(span, 1f)).coerceIn(1f, 5f)
                // Keeps what is between the fingers between them.
                val grown = scale() / before
                left = lastX - (lastX - left) * grown
                top = lastY - (lastY - top) * grown
            }
            span = newSpan
            bringPointer()
        } else {
            val perPixel = WHEEL_NOTCH / (40 * density)
            scrollY = wheel(WHEEL, scrollY + dy * perPixel)
            scrollX = wheel(WHEEL_ACROSS, scrollX - dx * perPixel)
        }
    }

    /** Sends whole steps of a wheel turn, and returns what is left over. */
    private fun wheel(kind: Int, turn: Float): Float {
        val steps = (turn / WHEEL_STEP).toInt()
        if (steps == 0) return turn
        val amount = (steps * WHEEL_STEP).coerceIn(-240, 240)
        send(kind or (if (amount < 0) WHEEL_BACK else 0) or (amount and 0xFF))
        return turn - steps * WHEEL_STEP
    }

    /** Presses at once and lets go a moment later, which leaves time for a second touch to turn it into a drag. */
    private fun tap() {
        letGo()
        button(LEFT, true)
        holding = true
        postDelayed(release, HOLD_MS)
    }

    private fun letGo() {
        removeCallbacks(release)
        if (!holding) return
        holding = false
        button(LEFT, false)
    }

    private fun button(which: Int, down: Boolean) = send(which or if (down) DOWN else 0)

    private fun send(flags: Int) = desktop.mouse(max(0, pointerX.roundToInt()), max(0, pointerY.roundToInt()), flags)

    // ---- Typing

    fun showKeyboard() {
        requestFocus()
        windowInsetsController?.show(android.view.WindowInsets.Type.ime())
    }

    fun hideKeyboard() {
        windowInsetsController?.hide(android.view.WindowInsets.Type.ime())
    }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(info: EditorInfo): InputConnection {
        // The visible-password type stops the keyboard from guessing words, which would arrive as rewrites of earlier text.
        info.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        info.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_ACTION_NONE
        return Typing()
    }

    /** Passes on what the phone's keyboard types. Text it is still composing is sent too, and corrected with Backspace. */
    private inner class Typing : BaseInputConnection(this, false) {
        private var composing = ""

        private fun replaceWith(text: String) {
            val same = composing.commonPrefixWith(text).length
            repeat(composing.length - same) { keys.press(Keys.BACKSPACE) }
            keys.type(text.substring(same))
        }

        override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
            replaceWith(text.toString())
            composing = text.toString()
            return true
        }

        override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
            replaceWith(text.toString())
            composing = ""
            return true
        }

        override fun finishComposingText(): Boolean {
            composing = ""
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            repeat(beforeLength) { keys.press(Keys.BACKSPACE) }
            repeat(afterLength) { keys.press(Keys.DELETE) }
            return true
        }

        override fun performEditorAction(actionCode: Int): Boolean {
            keys.press(Keys.ENTER)
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN) onKeyDown(event.keyCode, event)
            return true
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = keys.press(event) || super.onKeyDown(keyCode, event)

    private companion object {
        // Mouse messages, from FreeRDP's input.h.
        const val MOVE = 0x0800
        const val DOWN = 0x8000
        const val LEFT = 0x1000
        const val RIGHT = 0x2000
        const val WHEEL = 0x0200
        const val WHEEL_ACROSS = 0x0400
        const val WHEEL_BACK = 0x0100
        const val WHEEL_NOTCH = 120f
        const val WHEEL_STEP = 30

        const val TAP_MS = 250L
        const val HOLD_MS = 180L
    }
}

/** The nearest size to this that Windows accepts and video handles well. */
fun desktopSize(width: Int, height: Int): Pair<Int, Int> = width.coerceIn(200, 8192) / 4 * 4 to height.coerceIn(200, 8192) / 4 * 4

/** Sends typing to the PC. Ctrl and Alt wait for the next key, as a phone can't hold two at once. */
class Keys(private val desktop: Desktop) {
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)

    fun press(key: Int) = press(key, ctrl, alt)

    private fun press(key: Int, withCtrl: Boolean, withAlt: Boolean) {
        if (withCtrl) desktop.key(CTRL, true)
        if (withAlt) desktop.key(ALT, true)
        desktop.key(key, true)
        desktop.key(key, false)
        if (withAlt) desktop.key(ALT, false)
        if (withCtrl) desktop.key(CTRL, false)
        ctrl = false
        alt = false
    }

    fun type(text: String) = text.forEach { type(it, ctrl, alt) }

    private fun type(character: Char, withCtrl: Boolean, withAlt: Boolean) {
        val plain = character.uppercaseChar()
        when {
            character == '\n' -> press(ENTER, withCtrl, withAlt)
            character == '\t' -> press(TAB, withCtrl, withAlt)
            // Shortcuts need the real key. Letters and digits have the same code as their capital.
            (withCtrl || withAlt) && (plain in 'A'..'Z' || plain in '0'..'9') -> press(plain.code, withCtrl, withAlt)
            else -> {
                desktop.character(character)
                ctrl = false
                alt = false
            }
        }
    }

    /** A key from a real keyboard, or one that the phone's keyboard sends as a key. Returns false if it isn't for the PC. */
    fun press(event: KeyEvent): Boolean {
        val withCtrl = ctrl || event.isCtrlPressed
        val withAlt = alt || event.metaState and KeyEvent.META_ALT_LEFT_ON != 0
        val key = when (event.keyCode) {
            KeyEvent.KEYCODE_DEL -> BACKSPACE
            KeyEvent.KEYCODE_FORWARD_DEL -> DELETE
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> ENTER
            KeyEvent.KEYCODE_TAB -> TAB
            KeyEvent.KEYCODE_ESCAPE -> ESCAPE
            KeyEvent.KEYCODE_DPAD_LEFT -> LEFT
            KeyEvent.KEYCODE_DPAD_UP -> UP
            KeyEvent.KEYCODE_DPAD_RIGHT -> RIGHT
            KeyEvent.KEYCODE_DPAD_DOWN -> DOWN
            else -> {
                val character = event.getUnicodeChar(event.metaState and KeyEvent.META_CTRL_MASK.inv() and KeyEvent.META_ALT_LEFT_ON.inv())
                if (character <= 0 || character > 0xFFFF) return false
                type(character.toChar(), withCtrl, withAlt)
                return true
            }
        }
        press(key, withCtrl, withAlt)
        return true
    }

    /** Windows virtual key codes. 0x100 marks the keys that Windows calls extended. */
    companion object {
        const val BACKSPACE = 0x08
        const val TAB = 0x09
        const val ENTER = 0x0D
        const val ESCAPE = 0x1B
        const val LEFT = 0x125
        const val UP = 0x126
        const val RIGHT = 0x127
        const val DOWN = 0x128
        const val DELETE = 0x12E
        const val WINDOWS = 0x15B
        const val CTRL = 0xA2
        const val ALT = 0xA4
    }
}
