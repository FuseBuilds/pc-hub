package dev.pchub.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.pchub.PcView
import dev.pchub.Power

@Composable
fun HomeScreen(
    pcs: List<PcView>,
    selected: PcView?,
    onSelect: (String) -> Unit,
    onPress: () -> Unit,
    onShutDown: () -> Unit,
    onAdd: () -> Unit,
    onSignIn: (String) -> Unit,
    onLink: (String) -> Unit,
    onWindowsApp: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    CompositionLocalProvider(
        LocalContentColor provides Palette.Text,
        LocalTextStyle provides MaterialTheme.typography.bodyLarge,
    ) {
        Column(Modifier.fillMaxSize().background(Palette.Ground)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().statusBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Header(selected, onAdd, onEdit = { editing = selected?.id })
                Spacer(Modifier.weight(1f))
                BigButton(selected?.power, if (selected == null) onAdd else onPress)
                Spacer(Modifier.height(28.dp))
                // Keeps its space when hidden, so the big button never moves.
                Box(Modifier.height(56.dp)) {
                    if (selected?.power == Power.On) ShutDownButton(onShutDown)
                }
                Spacer(Modifier.weight(1f))
            }
            if (selected != null) PcList(pcs, selected.id, onSelect, onHold = { editing = it })
        }
        pcs.find { it.id == editing }?.let { pc ->
            EditPc(
                pc,
                onClose = { editing = null },
                onRename = { onRename(pc.id, it) },
                onSignIn = { onSignIn(pc.id) },
                onLink = { onLink(pc.id) },
                onWindowsApp = { onWindowsApp(pc.id) },
                onRemove = { onRemove(pc.id) },
            )
        }
    }
}

@Composable
private fun Header(pc: PcView?, onAdd: () -> Unit, onEdit: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 28.dp, end = 24.dp, top = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                pc?.name ?: "PC Hub",
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = pc != null, onClickLabel = "Change this PC", onClick = onEdit)
                    .semantics { heading() },
                fontSize = 40.sp,
                lineHeight = 44.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.02).em,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (pc != null) ComputerName(pc)
            Spacer(Modifier.height(6.dp))
            Text(
                pc?.status ?: "No PCs yet",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = Palette.Soft,
                fontSize = 18.sp,
            )
        }
        Canvas(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Palette.Raised)
                .clickable(role = Role.Button, onClickLabel = "Add a PC", onClick = onAdd)
                .semantics { contentDescription = "Add a PC" },
        ) {
            val arm = 7.dp.toPx()
            val pen = 2.2f.dp.toPx()
            drawLine(Palette.Text, center - Offset(arm, 0f), center + Offset(arm, 0f), pen, StrokeCap.Round)
            drawLine(Palette.Text, center - Offset(0f, arm), center + Offset(0f, arm), pen, StrokeCap.Round)
        }
    }
}

/** The PC's real name, in small text. Left out when you have not chosen another name, as it would only repeat it. */
@Composable
private fun ComputerName(pc: PcView) {
    if (pc.computer == pc.name) return
    Text(pc.computer, color = Palette.Faint, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** [power] is null when there are no PCs yet. While a PC is busy this only shows progress and can't be pressed. */
@Composable
private fun BigButton(power: Power?, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "press")
    val fill by animateColorAsState(
        when (power) {
            Power.On, null -> Palette.Coral
            Power.Waking, Power.Stopping -> Palette.Ember
            Power.Off, Power.Checking -> Palette.Raised
        },
        tween(600),
        label = "fill",
    )
    val ink by animateColorAsState(
        when (power) {
            Power.On, null -> Palette.OnCoral
            Power.Waking, Power.Stopping -> Palette.OnEmber
            Power.Off, Power.Checking -> Palette.Text
        },
        tween(600),
        label = "ink",
    )
    Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
        PowerRing(power ?: Power.On)
        Column(
            Modifier
                .size(236.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(CircleShape)
                .background(fill)
                .clickable(touch, ripple(), enabled = power == null || power == Power.On || power == Power.Off, role = Role.Button) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onClick()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            LargeMonitor(ink, showPrompt = power == Power.On)
            Text(
                when (power) {
                    null -> "Add a PC"
                    Power.Checking -> "Checking"
                    Power.On -> "Connect"
                    Power.Waking -> "Waking"
                    Power.Stopping -> "Shutting down"
                    Power.Off -> "Wake"
                },
                color = ink,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** A full ring when the PC is on, a turning arc while it wakes or stops, and only the track when it is off. */
@Composable
private fun PowerRing(power: Power) {
    val sweep by animateFloatAsState(
        when (power) {
            Power.On -> 360f
            Power.Waking, Power.Stopping -> 100f
            Power.Off, Power.Checking -> 0f
        },
        tween(700),
        label = "sweep",
    )
    val turn = if (power == Power.Waking || power == Power.Stopping) {
        val forever = rememberInfiniteTransition(label = "waking")
        forever.animateFloat(0f, 360f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "turn").value
    } else {
        0f
    }
    Canvas(Modifier.fillMaxSize()) {
        val width = 8.dp.toPx()
        val topLeft = Offset(width, width)
        val ring = Size(size.width - width * 2, size.height - width * 2)
        drawArc(Palette.Raised, 0f, 360f, false, topLeft, ring, style = Stroke(width))
        if (sweep > 0f) {
            drawArc(Palette.Coral, turn - 90f, sweep, false, topLeft, ring, style = Stroke(width, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun LargeMonitor(color: Color, showPrompt: Boolean) {
    Canvas(Modifier.size(84.dp, 70.dp)) {
        val u = size.width / 84f
        val pen = Stroke(5 * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(color, Offset(4 * u, 4 * u), Size(76 * u, 48 * u), CornerRadius(8 * u), pen)
        drawLine(color, Offset(42 * u, 52 * u), Offset(42 * u, 66 * u), 5 * u, StrokeCap.Round)
        drawLine(color, Offset(26 * u, 66 * u), Offset(58 * u, 66 * u), 5 * u, StrokeCap.Round)
        if (showPrompt) {
            val arrow = Path().apply {
                moveTo(34 * u, 19 * u)
                lineTo(43 * u, 28 * u)
                lineTo(34 * u, 37 * u)
            }
            drawPath(arrow, color, style = pen)
            drawLine(color, Offset(48 * u, 37 * u), Offset(56 * u, 37 * u), 5 * u, StrokeCap.Round)
        }
    }
}

@Composable
private fun ShutDownButton(onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier
            .height(56.dp)
            .clip(CircleShape)
            .background(Palette.Raised)
            .clickable(role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .padding(start = 22.dp, end = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Canvas(Modifier.size(22.dp)) {
            val u = size.width / 22f
            val pen = 2.4f * u
            drawLine(Palette.Text, Offset(11 * u, 2 * u), Offset(11 * u, 10 * u), pen, StrokeCap.Round)
            drawArc(
                Palette.Text, -46f, 272f, false, Offset(3 * u, 3 * u), Size(16 * u, 16 * u),
                style = Stroke(pen, cap = StrokeCap.Round),
            )
        }
        Text("Shut down", fontSize = 19.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun PcList(pcs: List<PcView>, selectedId: String, onSelect: (String) -> Unit, onHold: (String) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
            .background(Palette.Sheet)
            .navigationBarsPadding()
            .heightIn(max = 370.dp)
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        pcs.forEach { pc -> PcRow(pc, pc.id == selectedId, onClick = { onSelect(pc.id) }, onHold = { onHold(pc.id) }) }
    }
}

@Composable
private fun PcRow(pc: PcView, picked: Boolean, onClick: () -> Unit, onHold: () -> Unit) {
    val back by animateColorAsState(if (picked) Palette.Picked else Palette.Sheet, label = "row")
    val screen by animateColorAsState(
        when (pc.power) {
            Power.On -> Palette.Coral
            Power.Waking, Power.Stopping -> Color(0xFF8A4A48)
            Power.Off, Power.Checking -> Color.Transparent
        },
        tween(500),
        label = "screen",
    )
    val line = when (pc.power) {
        Power.On -> Palette.CoralLine
        Power.Waking, Power.Stopping -> Color(0xFFD99A8B)
        Power.Off, Power.Checking -> Color(0xFF8D7A8B)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 88.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(back)
            .combinedClickable(role = Role.Tab, onLongClickLabel = "Change this PC", onLongClick = onHold, onClick = onClick)
            .semantics { this.selected = picked }
            .padding(start = 18.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Canvas(Modifier.size(44.dp, 36.dp)) {
            val u = size.width / 44f
            val corner = CornerRadius(5 * u)
            val topLeft = Offset(1.5f * u, 1.5f * u)
            val panel = Size(41 * u, 25 * u)
            drawRoundRect(screen, topLeft, panel, corner)
            drawRoundRect(line, topLeft, panel, corner, Stroke(3 * u))
            drawLine(line, Offset(22 * u, 27 * u), Offset(22 * u, 34 * u), 3 * u)
            drawLine(line, Offset(14 * u, 34 * u), Offset(30 * u, 34 * u), 3 * u, StrokeCap.Round)
        }
        Column(Modifier.weight(1f)) {
            Text(pc.name, fontSize = 21.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ComputerName(pc)
        }
        Text(
            when (pc.power) {
                Power.Checking -> "Checking"
                Power.On -> "On"
                Power.Waking -> "Waking"
                Power.Stopping -> "Stopping"
                Power.Off -> "Off"
            },
            color = if (pc.power == Power.Off || pc.power == Power.Checking) Palette.Faint else Palette.CoralText,
            fontSize = 17.sp,
        )
    }
}
