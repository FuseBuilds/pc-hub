package dev.pchub.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.pchub.Desktop

/** The PC's desktop, filling the phone. */
@Composable
fun DesktopScreen(desktop: Desktop, onClose: () -> Unit, onTryAgain: () -> Unit, onChangeSignIn: () -> Unit) {
    val context = LocalContext.current
    val state = desktop.state
    val typing = WindowInsets.ime.getBottom(LocalDensity.current)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (state == Desktop.State.Open || state == Desktop.State.Reconnecting) {
            val view = remember(desktop) { DesktopView(context, desktop) }
            val rowHeight = with(LocalDensity.current) { KEY_ROW.roundToPx() }
            SideEffect { view.covered = if (typing > 0) typing + rowHeight else 0 }
            // Back closes the keyboard first by itself. After that it leaves, and the PC keeps everything open.
            BackHandler(onBack = onClose)
            AndroidView({ view }, Modifier.fillMaxSize().displayCutoutPadding())
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    // Android shows its own buttons beside the keyboard, even over a full-screen app.
                    .safeDrawingPadding()
                    .padding(end = 6.dp, bottom = if (typing > 0) KEY_ROW else 0.dp)
                    .clip(CircleShape)
                    .background(Palette.Ground.copy(alpha = 0.6f)),
            ) {
                ToolButton("Keyboard", { if (typing > 0) view.hideKeyboard() else view.showKeyboard() }) { drawKeyboard() }
                ToolButton("Close the desktop", onClose) { drawCross() }
            }
            if (typing > 0) KeyRow(view.keys, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
            if (state == Desktop.State.Reconnecting) Card { Waiting("Reconnecting to ${desktop.pc.name}", onClose) }
        } else {
            BackHandler(onBack = onClose)
            Card {
                when (state) {
                    Desktop.State.NewCertificate -> NewCertificate(desktop)
                    is Desktop.State.Ended -> Ended(state, onClose, onTryAgain, onChangeSignIn)
                    else -> Waiting("Opening ${desktop.pc.name}", onClose)
                }
            }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(24.dp).widthIn(max = 420.dp).clip(RoundedCornerShape(28.dp)).background(Palette.Sheet).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { content() }
    }
}

@Composable
private fun Message(text: String) =
    Text(text, style = MaterialTheme.typography.bodyLarge, color = Palette.Text, fontSize = 19.sp, textAlign = TextAlign.Center)

@Composable
private fun Waiting(text: String, onCancel: () -> Unit) {
    CircularProgressIndicator(color = Palette.Coral, trackColor = Palette.Raised)
    Message(text)
    TextButton(onCancel) { Text("Cancel") }
}

@Composable
private fun NewCertificate(desktop: Desktop) {
    Message("${desktop.pc.name} is showing a different security certificate from last time.")
    Text(
        "Windows makes a new one now and then, and after a reinstall. If you're on your home Wi-Fi, it's almost certainly that.",
        style = MaterialTheme.typography.bodyLarge,
        color = Palette.Soft,
        fontSize = 16.sp,
        textAlign = TextAlign.Center,
    )
    Row {
        TextButton({ desktop.answerCertificate(false) }) { Text("Don't connect") }
        TextButton({ desktop.answerCertificate(true) }) { Text("Connect") }
    }
}

@Composable
private fun Ended(state: Desktop.State.Ended, onClose: () -> Unit, onTryAgain: () -> Unit, onChangeSignIn: () -> Unit) {
    // Closed on purpose, so there is nothing to explain.
    if (state.problem == null) LaunchedEffect(Unit) { onClose() }
    Message(state.problem ?: "Closing")
    Row {
        TextButton(onClose) { Text("Close") }
        if (state.refused) TextButton(onChangeSignIn) { Text("Change sign-in") } else TextButton(onTryAgain) { Text("Try again") }
    }
}

@Composable
private fun ToolButton(name: String, onClick: () -> Unit, picture: DrawScope.() -> Unit) {
    Box(
        Modifier.size(52.dp).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) { Canvas(Modifier.size(24.dp)) { picture() } }
}

private fun DrawScope.drawKeyboard() {
    val u = size.width / 24f
    drawRoundRect(Palette.Text, Offset(1 * u, 5 * u), Size(22 * u, 14 * u), CornerRadius(3 * u), Stroke(2 * u))
    listOf(6f, 10f, 14f, 18f).forEach { drawCircle(Palette.Text, 1.2f * u, Offset(it * u, 10 * u)) }
    drawLine(Palette.Text, Offset(8 * u, 15 * u), Offset(16 * u, 15 * u), 2 * u, StrokeCap.Round)
}

private fun DrawScope.drawCross() {
    val u = size.width / 24f
    drawLine(Palette.Text, Offset(6 * u, 6 * u), Offset(18 * u, 18 * u), 2.2f * u, StrokeCap.Round)
    drawLine(Palette.Text, Offset(18 * u, 6 * u), Offset(6 * u, 18 * u), 2.2f * u, StrokeCap.Round)
}

private val KEY_ROW = 48.dp

/** The keys that a phone's keyboard lacks. Ctrl and Alt stay lit until the next key. */
@Composable
private fun KeyRow(keys: Keys, modifier: Modifier) {
    Row(modifier.fillMaxWidth().height(KEY_ROW).background(Palette.Sheet)) {
        val key = Modifier.weight(1f)
        Key("Esc", key) { keys.press(Keys.ESCAPE) }
        Key("Tab", key) { keys.press(Keys.TAB) }
        Key("Ctrl", key, keys.ctrl) { keys.ctrl = !keys.ctrl }
        Key("Alt", key, keys.alt) { keys.alt = !keys.alt }
        Key("Win", key) { keys.press(Keys.WINDOWS) }
        Key("←", key, name = "Left") { keys.press(Keys.LEFT) }
        Key("↑", key, name = "Up") { keys.press(Keys.UP) }
        Key("↓", key, name = "Down") { keys.press(Keys.DOWN) }
        Key("→", key, name = "Right") { keys.press(Keys.RIGHT) }
        Key("Del", key, name = "Delete") { keys.press(Keys.DELETE) }
    }
}

@Composable
private fun Key(label: String, modifier: Modifier, lit: Boolean = false, name: String = label, onClick: () -> Unit) {
    Box(
        modifier
            .height(KEY_ROW)
            .padding(horizontal = 2.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (lit) Palette.Coral else Palette.Raised)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = if (lit) Palette.OnCoral else Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
