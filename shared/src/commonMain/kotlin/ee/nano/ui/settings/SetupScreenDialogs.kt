package ee.nano.ui.settings

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import ee.nano.domain.model.UserProfile
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

internal enum class SetupDialog { ROLE_CHANGE, REQUEST_DELETION, DELETE_ACCOUNT }

@Composable
internal fun SetupDialogs(
    open: SetupDialog?,
    onClose: () -> Unit,
    existingProfile: UserProfile?,
    onRequestRoleChange: (() -> Unit)?,
    onRequestAccountDeletion: (() -> Unit)?,
    onDeleteAccount: (() -> Unit)?
) {
    val lang = LocalAppLanguage.current
    when (open) {
        SetupDialog.ROLE_CHANGE -> SetupConfirmDialog(
            title = AppStrings.get("settings.role.change_title", lang),
            body = AppStrings.get("settings.role.change_body", lang),
            confirmLabel = AppStrings.get("settings.role.send_request_btn", lang),
            onConfirm = {
                onRequestRoleChange?.invoke()
                onClose()
            },
            onDismiss = onClose
        )
        SetupDialog.REQUEST_DELETION -> SetupConfirmDialog(
            title = AppStrings.get("settings.account.delete_title", lang),
            body = AppStrings.get("settings.account.disconnect_confirm_body", lang),
            confirmLabel = AppStrings.get("settings.account.disconnect_btn", lang),
            onConfirm = {
                onRequestAccountDeletion?.invoke()
                onClose()
            },
            onDismiss = onClose
        )
        SetupDialog.DELETE_ACCOUNT -> {
            val approved = existingProfile?.isInactive == true
            SetupConfirmDialog(
                title = AppStrings.get(if (approved) "settings.account.delete_approved_title" else "settings.account.delete_title", lang),
                body = AppStrings.get(if (approved) "settings.account.delete_approved_body" else "settings.account.delete_body", lang),
                confirmLabel = AppStrings.get("settings.account.delete_confirm", lang),
                confirmColors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                onConfirm = {
                    onClose()
                    onDeleteAccount?.invoke()
                },
                onDismiss = onClose
            )
        }
        null -> Unit
    }
}

@Composable
private fun SetupConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmColors: ButtonColors = ButtonDefaults.buttonColors()
) {
    val lang = LocalAppLanguage.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            Button(onClick = onConfirm, colors = confirmColors, shape = MaterialTheme.shapes.small) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}
