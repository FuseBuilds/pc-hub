package dev.pchub.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.pchub.PcView

/** Opens when a PC's row is held, or its name at the top is tapped. */
@Composable
fun EditPc(pc: PcView, onClose: () -> Unit, onRename: (String) -> Unit, onLink: () -> Unit, onRemove: () -> Unit) {
    var name by rememberSaveable(pc.id) { mutableStateOf(pc.name) }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Palette.Sheet,
        title = { Text("Change this PC") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }, supportingText = { Text("Computer name: ${pc.computer}") })
                TextButton({ onClose(); onLink() }, Modifier.padding(top = 12.dp)) {
                    Text(if (pc.linked) "Link to Windows App again" else "Link to Windows App")
                }
                TextButton({ onClose(); onRemove() }) { Text("Remove from PC Hub") }
            }
        },
        confirmButton = { TextButton({ onRename(name); onClose() }) { Text("Save") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

/** Windows App lists every PC saved in it, so make sure the right one was picked. */
@Composable
fun LinkQuestion(pcName: String, shortcutName: String, onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        containerColor = Palette.Sheet,
        title = { Text("Is this the right PC?") },
        text = { Text("Connect will open \"$shortcutName\" whenever you choose $pcName.") },
        confirmButton = { TextButton(onYes) { Text("Yes") } },
        dismissButton = { TextButton(onNo) { Text("Pick again") } },
    )
}
