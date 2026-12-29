package dev.pchub.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import dev.pchub.R

/** The app's colours. */
object Palette {
    val Ground = Color(0xFF1A141D)
    val Sheet = Color(0xFF261D2A)
    val Raised = Color(0xFF38293B)
    val Picked = Color(0xFF402F44)
    val Text = Color(0xFFF8F1F4)
    val Soft = Color(0xFFCBB9C6)
    val Faint = Color(0xFFBBA9B7)
    val Coral = Color(0xFFFF9478)
    val CoralText = Color(0xFFFFB39E)
    val CoralLine = Color(0xFFFFC3B1)
    val OnCoral = Color(0xFF32100A)
    val Ember = Color(0xFF5A3540)
    val OnEmber = Color(0xFFFFE3DA)
}

@OptIn(ExperimentalTextApi::class)
private fun outfit(weight: FontWeight) =
    Font(R.font.outfit, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

private val Outfit = FontFamily(outfit(FontWeight.Normal), outfit(FontWeight.Medium), outfit(FontWeight.SemiBold))

@Composable
fun PcHubTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Coral,
            onPrimary = Palette.OnCoral,
            background = Palette.Ground,
            onBackground = Palette.Text,
            surface = Palette.Ground,
            onSurface = Palette.Text,
        ),
        typography = base.copy(bodyLarge = base.bodyLarge.copy(fontFamily = Outfit)),
        content = content,
    )
}
