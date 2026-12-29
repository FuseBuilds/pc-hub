package dev.pchub.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shown until the fingerprint is accepted. It gives away nothing about the PCs. */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Palette.Ground),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
    ) {
        Text("PC Hub", style = MaterialTheme.typography.bodyLarge, color = Palette.Text, fontSize = 40.sp, fontWeight = FontWeight.Medium)
        Box(
            Modifier
                .height(56.dp)
                .clip(CircleShape)
                .background(Palette.Coral)
                .clickable(role = Role.Button, onClick = onUnlock)
                .padding(horizontal = 36.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Unlock", style = MaterialTheme.typography.bodyLarge, color = Palette.OnCoral, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
