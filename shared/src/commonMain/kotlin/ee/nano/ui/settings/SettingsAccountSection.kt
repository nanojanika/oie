package ee.nano.ui.settings

import ee.nano.app.LocalBuildFlags
import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.domain.model.UserProfile
import ee.nano.ui.common.rememberAccessibilityAnnouncer
import ee.nano.ui.diary.SectionLabel
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.Spacing

@Composable
internal fun SettingsAccountSection(
    profile: UserProfile,
    isFirebase: Boolean,
    lang: AppLanguage,
    onEditProfile: () -> Unit
) {
    val debugBuild = LocalBuildFlags.current.debug
    if (profile.nickname.isBlank()) {
        SetupProfileCard(lang, onEditProfile)
    } else {
        ProfileCard(profile, lang, onEditProfile)
    }

    if (!isFirebase) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors   = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer
            )
        ) {
            Text(
                text    = AppStrings.get(firebaseWarningKey(debugBuild), lang),
                style   = MaterialTheme.typography.bodySmall,
                color   = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(Spacing.md)
            )
        }
    }
}

internal fun firebaseWarningKey(debugBuild: Boolean): String =
    if (debugBuild) "settings.firebase_warning_debug" else "settings.firebase_warning"

@Composable
private fun SetupProfileCard(lang: AppLanguage, onEditProfile: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.large,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(
            modifier              = Modifier.padding(Spacing.lg),
            verticalArrangement   = Arrangement.spacedBy(Spacing.sm)
        ) {
            Text(
                text       = AppStrings.get("settings.setup_profile", lang),
                style      = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color      = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text  = AppStrings.get("settings.setup_profile_desc", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
            )
            Button(
                onClick  = onEditProfile,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(AppStrings.get("settings.setup_btn", lang))
            }
        }
    }
}

@Composable
private fun ProfileCard(profile: UserProfile, lang: AppLanguage, onEditProfile: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.large,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Row(
            modifier              = Modifier.padding(Spacing.lg),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg)
        ) {
            Text(profile.avatar, fontSize = EmojiSize.Hero)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = profile.nickname,
                    style      = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color      = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text  = if (profile.isParent) AppStrings.get("settings.role.parent", lang)
                            else AppStrings.get("settings.role.child", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.70f)
                )
            }
            IconButton(onClick = onEditProfile) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = AppStrings.get("settings.edit_profile_cd", lang),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
internal fun SettingsRelationRequests(
    roleChangeRequests: List<RoleChangeRequest>,
    accountDeletionRequests: List<AccountDeletionRequest>,
    lang: AppLanguage,
    enabled: Boolean,
    onApproveRoleChange: (String) -> Unit,
    onDenyRoleChange: (String) -> Unit,
    onApproveAccountDeletion: (String) -> Unit,
    onDenyAccountDeletion: (String) -> Unit
) {
    if (roleChangeRequests.isNotEmpty() || accountDeletionRequests.isNotEmpty()) {
        if (roleChangeRequests.isNotEmpty()) {
            SectionLabel(AppStrings.get("settings.role.request_title", lang))
            roleChangeRequests.forEach { req ->
                RoleChangeRequestCard(
                    request = req,
                    enabled = enabled,
                    onApprove = { onApproveRoleChange(req.uid) },
                    onDeny = { onDenyRoleChange(req.uid) }
                )
            }
        }
        if (accountDeletionRequests.isNotEmpty()) {
            SectionLabel(AppStrings.get("settings.account.delete_title", lang))
            accountDeletionRequests.forEach { req ->
                AccountDeletionRequestCard(
                    request = req,
                    enabled = enabled,
                    onApprove = { onApproveAccountDeletion(req.uid) },
                    onDeny = { onDenyAccountDeletion(req.uid) }
                )
            }
        }
        HorizontalDivider(Modifier.padding(vertical = Spacing.sm))
    }
}

@Composable
internal fun SettingsErrorCard(lastError: String?, lang: AppLanguage, modifier: Modifier = Modifier, onDismiss: () -> Unit) {
    lastError?.let { err ->
        Card(
            modifier = modifier.fillMaxWidth(),
            colors   = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer
            )
        ) {
            Row(
                modifier              = Modifier.padding(Spacing.md),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text     = AppStrings.get(err, lang),
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { onDismiss() }) {
                    Text(AppStrings.get("action.ok", lang))
                }
            }
        }
    }
}

@Composable
internal fun AccountDeletionBanner(running: Boolean, lang: AppLanguage, modifier: Modifier = Modifier) {
    val text = AppStrings.get("settings.account.deleting", lang)
    AccountDeletionAnnouncementEffect(running, text)
    if (running) {
        Card(
            modifier = modifier.padding(start = Spacing.lg, top = Spacing.lg, end = Spacing.lg).fillMaxWidth(),
            colors   = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            )
        ) {
            AccountDeletionStatusRow(text, MaterialTheme.colorScheme.onSecondaryContainer, Modifier.padding(Spacing.md))
        }
    }
}

@Composable
internal fun AccountDeletionStatus(running: Boolean, lang: AppLanguage, color: Color, modifier: Modifier = Modifier) {
    val text = AppStrings.get("settings.account.deleting", lang)
    AccountDeletionAnnouncementEffect(running, text)
    if (running) AccountDeletionStatusRow(text, color, modifier.padding(bottom = Spacing.sm))
}

@Composable
private fun AccountDeletionAnnouncementEffect(running: Boolean, text: String) {
    val announceForAccessibility = rememberAccessibilityAnnouncer()
    var announced by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(running) {
        if (!running) {
            announced = false
        } else if (!announced) {
            announced = true
            announceForAccessibility(text)
        }
    }
}

@Composable
private fun AccountDeletionStatusRow(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier              = modifier.semantics(mergeDescendants = true) { },
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp).clearAndSetSemantics { }, color = color, strokeWidth = 2.dp)
        Text(
            text  = text,
            style = MaterialTheme.typography.bodySmall,
            color = color
        )
    }
}
