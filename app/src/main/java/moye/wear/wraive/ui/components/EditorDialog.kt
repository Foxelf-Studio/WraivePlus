package moye.wear.wraive.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogContent
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import moye.wear.wraive.ui.tr

/** A new editor session starts on opening, never on the closing animation frame. */
internal data class DialogSession<T>(val value: T, val revision: Int)

private class DialogSessionHolder<T>(var session: DialogSession<T>, var wasVisible: Boolean)

@Composable
internal fun <T> rememberDialogSession(visible: Boolean, value: T): DialogSession<T> {
    val holder = remember { DialogSessionHolder(DialogSession(value, 0), false) }
    if (visible && !holder.wasVisible) {
        holder.session = DialogSession(value, holder.session.revision + 1)
    }
    holder.wasVisible = visible
    return holder.session
}

/** Single-button dialog for messages the user only needs to acknowledge. */
@Composable
fun WearNoticeDialog(
    visible: Boolean,
    title: String,
    message: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = { Text(tr(title)) },
        text = { Text(tr(message), color = MaterialTheme.colorScheme.onSurfaceVariant) },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = onDismiss) {
                Icon(Icons.Default.Check, contentDescription = tr("知道了"))
            }
        }
    )
}

@Composable
fun ConfirmActionDialog(
    visible: Boolean,
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val session = rememberDialogSession(visible, Triple(title, message, confirmLabel))
    val (shownTitle, shownMessage, shownConfirmLabel) = session.value
    var confirming by remember(session.revision) { mutableStateOf(false) }
    val confirmAction = rememberUpdatedState(onConfirm)
    Dialog(visible = visible && !confirming,
        onDismissRequest = { if (!confirming) onDismiss() }) {
        // Destructive actions can remove this entire route. Run them only once
        // the confirmation's own exit transition has actually completed.
        DisposableEffect(Unit) {
            onDispose {
                if (confirming) {
                    confirming = false
                    confirmAction.value()
                }
            }
        }
        AlertDialogContent(
            title = { Text(tr(shownTitle)) },
            text = { Text(tr(shownMessage), color = MaterialTheme.colorScheme.onSurfaceVariant) },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(
                    onClick = { if (visible && !confirming) confirming = true },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Icon(Icons.Default.Delete, contentDescription = tr(shownConfirmLabel))
                }
            },
            dismissButton = {
                AlertDialogDefaults.DismissButton(onClick = { if (!confirming) onDismiss() }) {
                    Icon(Icons.Default.Close, contentDescription = tr("取消"))
                }
            }
        )
    }
}

@Composable
fun FullScreenEditor(
    visible: Boolean,
    title: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    saveEnabled: Boolean = true,
    onClosed: () -> Unit = {},
    marqueeTitle: Boolean = false,
    content: WearFisheyeScope.() -> Unit
) {
    val afterClose = rememberUpdatedState(onClosed)
    val isVisible = rememberUpdatedState(visible)
    Dialog(visible = visible, onDismissRequest = onDismiss) {
        // This content is disposed by Wear Dialog only AFTER its exit transition.
        // A parent route disappearing while still open is not a completed close.
        DisposableEffect(Unit) { onDispose { if (!isVisible.value) afterClose.value() } }
        WearListScreen(
            title = title,
            marqueeTitle = marqueeTitle,
            edgeButton = {
                EdgeButton(
                    onClick = { if (visible) onSave() },
                    enabled = saveEnabled && visible,
                    modifier = Modifier.hapticTap(saveEnabled)
                ) { Text(tr("保存")) }
            }
        ) {
            content()
            item(key = "editor-cancel") {
                WearActionButton("取消", { if (visible) onDismiss() }, icon = Icons.Default.Close,
                    enabled = visible)
            }
        }
    }
}

@Composable
fun WearTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    maxLines: Int = 3,
    password: Boolean = false,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(tr(label), style = MaterialTheme.typography.bodySmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis) },
        textStyle = MaterialTheme.typography.bodyMedium,
        maxLines = maxLines,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        shape = RoundedCornerShape(24.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            cursorColor = MaterialTheme.colorScheme.primary,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline
        ),
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp)
    )
}
