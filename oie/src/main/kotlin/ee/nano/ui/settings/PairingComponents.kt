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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.ui.unit.sp
import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.sync.SyncViewModel
import ee.nano.util.NicknameKind
import ee.nano.util.displayNickname
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
fun RoleChangeRequestCard(
    request: RoleChangeRequest,
    onApprove: () -> Unit,
    onDeny: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(request.avatar, fontSize = 24.sp)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = AppStrings.get("settings.role.request_body", lang).replace("{name}", displayNickname(request.nickname, NicknameKind.CHILD, lang)),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDeny) {
                    Text(AppStrings.get("settings.role.deny", lang), color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onApprove) {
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
    onDeny: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(request.avatar, fontSize = 24.sp)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = AppStrings.get("notif.delete_request_body", lang).replace("{name}", displayNickname(request.nickname, NicknameKind.CHILD, lang)),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDeny) {
                    Text(AppStrings.get("action.cancel", lang))
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onApprove,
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
    status:    SyncViewModel.PairingStatus,
    onCopy:    () -> Unit,
    onRefresh: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.medium,
        colors   = CardDefaults.cardColors(
            containerColor = when (status) {
                SyncViewModel.PairingStatus.SUCCESS -> MaterialTheme.colorScheme.primaryContainer
                SyncViewModel.PairingStatus.FAILED,
                SyncViewModel.PairingStatus.EXPIRED -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.secondaryContainer
            }
        )
    ) {
        Column(
            modifier              = Modifier.padding(16.dp),
            horizontalAlignment   = Alignment.CenterHorizontally,
            verticalArrangement   = Arrangement.spacedBy(8.dp)
        ) {
            when (status) {
                SyncViewModel.PairingStatus.SUCCESS -> {
                    Text("🎉", fontSize = 32.sp)
                    Text(
                        text = AppStrings.get("settings.pairing_success", lang),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                SyncViewModel.PairingStatus.FAILED -> {
                    Text("⚠️", fontSize = 32.sp)
                    Text(
                        text = AppStrings.get("settings.pairing_failed", lang),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Button(
                        onClick = onRefresh,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text(AppStrings.get("settings.pairing_generate_new", lang))
                    }
                }
                SyncViewModel.PairingStatus.EXPIRED -> {
                    Text("⏰", fontSize = 32.sp)
                    Text(
                        text = AppStrings.get("settings.pairing_expired", lang),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Button(onClick = onRefresh) {
                        Text(AppStrings.get("settings.pairing_generate_new", lang))
                    }
                }
                else -> {
                    Text(
                        text       = AppStrings.get("settings.sharing_code_label", lang),
                        style      = MaterialTheme.typography.labelMedium,
                        color      = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.65f)
                    )
                    Text(
                        text       = code,
                        style      = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color      = MaterialTheme.colorScheme.onSecondaryContainer,
                        letterSpacing = 4.sp
                    )
                    Text(
                        text  = AppStrings.get("settings.sharing_code_desc", lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onCopy) {
                            Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(AppStrings.get("settings.copy_code", lang))
                        }
                        TextButton(onClick = onRefresh) { Text(AppStrings.get("settings.refresh_code", lang)) }
                    }
                }
            }
        }
    }
}
