package dev.pchub.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.pchub.PcView
import dev.pchub.SignIn

/** Opens when a PC's row is held, or its name at the top is tapped. */
@Composable
fun EditPc(
    pc: PcView,
    onClose: () -> Unit,
    onRename: (String) -> Unit,
    onSignIn: () -> Unit,
    onLink: () -> Unit,
    onWindowsApp: () -> Unit,
    onRemove: () -> Unit,
) {
    var name by rememberSaveable(pc.id) { mutableStateOf(pc.name) }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Palette.Sheet,
        title = { Text("Change this PC") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }, supportingText = { Text("Computer name: ${pc.computer}") })
                TextButton({ onClose(); onSignIn() }, Modifier.padding(top = 12.dp)) {
                    Text(if (pc.signedIn) "Change Windows sign-in" else "Add Windows sign-in")
                }
                if (pc.linked) TextButton({ onClose(); onWindowsApp() }) { Text("Open in Windows App") }
                TextButton({ onClose(); onLink() }) {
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
        text = { Text("\"Open in Windows App\" will open \"$shortcutName\" for $pcName.") },
        confirmButton = { TextButton(onYes) { Text("Yes") } },
        dismissButton = { TextButton(onNo) { Text("Pick again") } },
    )
}

/** Asks once for the Windows username and password, so that Connect never has to. */
@Composable
fun SignInQuestion(pc: PcView, onClose: () -> Unit, onSave: (SignIn) -> Unit, onWindowsApp: () -> Unit) {
    // Not saveable, so the password never leaves memory.
    var username by remember { mutableStateOf(pc.username) }
    var password by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    // With the username filled in, only the password is left to type.
    val passwordBox = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (pc.username.isNotEmpty()) passwordBox.requestFocus() }
    val ready = username.isNotBlank() && password.isNotEmpty()
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Palette.Sheet,
        title = { Text("Sign in to ${pc.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    username,
                    { username = it },
                    singleLine = true,
                    label = { Text("Windows username") },
                    supportingText = { Text("Your Microsoft account email, or the PC's own username") },
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Email, ImeAction.Next),
                )
                OutlinedTextField(
                    password,
                    { password = it },
                    Modifier.focusRequester(passwordBox),
                    singleLine = true,
                    label = { Text("Password") },
                    supportingText = { Text("Not your PIN. Saved encrypted on this phone.") },
                    visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Password, ImeAction.Done),
                    trailingIcon = { TextButton({ shown = !shown }) { Text(if (shown) "Hide" else "Show") } },
                )
                if (pc.linked) TextButton(onWindowsApp) { Text("Use Windows App instead") }
            }
        },
        confirmButton = { TextButton({ onSave(SignIn(username.trim(), password)) }, enabled = ready) { Text("Save") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}
