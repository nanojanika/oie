package ee.nano.ui.navigation

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import ee.nano.domain.model.SystemMessage
import ee.nano.sync.DIALOG_MESSAGE_TYPES
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import androidx.compose.material3.MaterialTheme

internal fun dialogSystemMessage(messages: List<SystemMessage>, dismissed: Set<String> = emptySet()): SystemMessage? =
    messages.firstOrNull { it.type in DIALOG_MESSAGE_TYPES && it.id !in dismissed && systemMessageTextKeys(it.type) != null }

internal fun systemMessageTextKeys(type: String): Pair<String, String>? = when (type) {
    "removal" -> "settings.account.parent_removed_title" to "settings.account.parent_removed_body"
    "delete_approved" -> "settings.account.delete_approved_title" to "settings.account.delete_approved_body"
    "role_denied" -> "settings.role.denied_title" to "settings.role.denied_body"
    else -> null
}

@Composable
internal fun SystemMessageDialog(message: SystemMessage, onDismiss: (String) -> Unit) {
    val lang = LocalAppLanguage.current
    val (titleKey, bodyKey) = systemMessageTextKeys(message.type) ?: return
    AlertDialog(
        onDismissRequest = { onDismiss(message.id) },
        title = { Text(AppStrings.get(titleKey, lang)) },
        text = { Text(AppStrings.get(bodyKey, lang)) },
        confirmButton = {
            Button(onClick = { onDismiss(message.id) }, shape = MaterialTheme.shapes.small) {
                Text(AppStrings.get("action.ok", lang))
            }
        }
    )
}
