package com.embel.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.ImeAction
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type

/** A question before a step that can't be taken back: its title, what happens, and the step. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String?,
    action: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
    dismissText: String = "Cancel",
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.bgPaper,
        shape = EmbelShapes.card,
        title = { Text(title, style = Type.titleSmall, color = Palette.text) },
        text = message?.let { { Text(it, style = Type.body, color = Palette.text) } },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(action, style = Type.label, color = if (destructive) Palette.textDanger else Palette.text)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissText, style = Type.label, color = Palette.text) }
        },
    )
}

/** A short text to type, such as a new name: one field, Cancel and the action. */
@Composable
fun TextDialog(
    title: String,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    action: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    message: String? = null,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.bgPaper,
        shape = EmbelShapes.card,
        title = { Text(title, style = Type.titleSmall, color = Palette.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                if (message != null) Text(message, style = Type.small, color = Palette.textMuted)
                EmbelField(
                    label = label,
                    value = value,
                    onValueChange = onValueChange,
                    focusRequester = focus,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onConfirm(); onDismiss() }),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }, enabled = value.isNotBlank()) {
                Text(action, style = Type.label, color = if (value.isNotBlank()) Palette.text else Palette.textDisabled)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", style = Type.label, color = Palette.text) }
        },
    )
}
