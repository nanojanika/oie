package ee.nano.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.sync.PairingStatus
import ee.nano.ui.theme.AppIcons
import ee.nano.util.NicknameKind
import ee.nano.util.displayNickname
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.pairingCode
import ee.nano.ui.theme.Spacing

@Composable
fun RoleChangeRequestCard(
    request: RoleChangeRequest,
    onApprove: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDeny: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = modifier.fillMaxWidth().padding(vertical = Spacing.xs),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
        )
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(request.avatar, fontSize = EmojiSize.AvatarSmall)
                Spacer(Modifier.width(Spacing.md))
                Text(
                    text = AppStrings.get("settings.role.request_body", lang).replace("{name}", displayNickname(request.nickname, NicknameKind.CHILD, lang)),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDeny, enabled = enabled) {
                    Text(
                        AppStrings.get("settings.role.deny", lang),
                        color = if (enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    )
                }
                Spacer(Modifier.width(Spacing.sm))
                Button(onClick = onApprove, enabled = enabled) {
                    Text(AppStrings.get("settings.role.approve", lang))
                }
            }
        }
    }
}

@Composable
fun AccountDeletionRequestCard(
    request: AccountDeletionRequest,
    onApprove: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDeny: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = modifier.fillMaxWidth().padding(vertical = Spacing.xs),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        )
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(request.avatar, fontSize = EmojiSize.AvatarSmall)
                Spacer(Modifier.width(Spacing.md))
                Text(
                    text = AppStrings.get("notif.delete_request_body", lang).replace("{name}", displayNickname(request.nickname, NicknameKind.CHILD, lang)),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDeny, enabled = enabled) {
                    Text(AppStrings.get("action.cancel", lang))
                }
                Spacer(Modifier.width(Spacing.sm))
                Button(
                    onClick = onApprove,
                    enabled = enabled,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(AppStrings.get("settings.role.approve", lang))
                }
            }
        }
    }
}

@Composable
fun PairingCodeCard(
    code:      String,
    status:    PairingStatus,
    onCopy:    () -> Unit,
    modifier:  Modifier = Modifier,
    enabled:   Boolean = true,
    onRefresh: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val refresh = onRefresh.takeIf { enabled }
    val copy = onCopy.takeIf { enabled }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.medium,
        colors   = CardDefaults.cardColors(
            containerColor = when (status) {
                PairingStatus.SUCCESS -> MaterialTheme.colorScheme.primaryContainer
                PairingStatus.FAILED,
                PairingStatus.EXPIRED -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.secondaryContainer
            }
        )
    ) {
        Column(
            modifier              = Modifier.padding(Spacing.lg),
            horizontalAlignment   = Alignment.CenterHorizontally,
            verticalArrangement   = Arrangement.spacedBy(Spacing.sm)
        ) {
            when (status) {
                PairingStatus.SUCCESS -> {
                    Text("🎉", fontSize = EmojiSize.Display)
                    Text(
                        text = AppStrings.get("settings.pairing_success", lang),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    TextButton(onClick = { refresh?.invoke() }, enabled = refresh != null) {
                        Text(AppStrings.get("settings.pairing_generate_new", lang))
                    }
                }
                PairingStatus.FAILED -> PairingCodeEnded("⚠️", "settings.pairing_failed", lang, refresh, failed = true)
                PairingStatus.EXPIRED -> PairingCodeEnded("⏰", "settings.pairing_expired", lang, refresh, failed = false)
                else -> PairingCodeShown(code, lang, copy, refresh)
            }
        }
    }
}

@Composable
private fun PairingCodeEnded(emoji: String, messageKey: String, lang: AppLanguage, onRefresh: (() -> Unit)?, failed: Boolean) {
    Text(emoji, fontSize = EmojiSize.Display)
    Text(
        text = AppStrings.get(messageKey, lang),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = if (failed) TextAlign.Center else null,
        color = MaterialTheme.colorScheme.onErrorContainer
    )
    Button(
        onClick = { onRefresh?.invoke() },
        enabled = onRefresh != null,
        colors = if (failed) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            else ButtonDefaults.buttonColors()
    ) {
        Text(AppStrings.get("settings.pairing_generate_new", lang))
    }
}

@Composable
private fun PairingCodeShown(code: String, lang: AppLanguage, onCopy: (() -> Unit)?, onRefresh: (() -> Unit)?) {
    Text(
        text       = AppStrings.get("settings.sharing_code_label", lang),
        style      = MaterialTheme.typography.labelMedium,
        color      = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.65f)
    )
    Text(
        text       = code,
        style      = MaterialTheme.typography.pairingCode,
        color      = MaterialTheme.colorScheme.onSecondaryContainer
    )
    Text(
        text  = AppStrings.get("settings.sharing_code_desc", lang),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.65f),
        textAlign = TextAlign.Center
    )
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        OutlinedButton(onClick = { onCopy?.invoke() }, enabled = onCopy != null) {
            Icon(AppIcons.ContentCopy, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(Spacing.xs))
            Text(AppStrings.get("settings.copy_code", lang))
        }
        TextButton(onClick = { onRefresh?.invoke() }, enabled = onRefresh != null) { Text(AppStrings.get("settings.refresh_code", lang)) }
    }
}
