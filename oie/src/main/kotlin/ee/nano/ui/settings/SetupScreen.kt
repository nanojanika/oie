package ee.nano.ui.settings

import ee.nano.domain.model.AVATAR_OPTIONS
import ee.nano.domain.model.UserProfile
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pending
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(
    existingProfile: UserProfile? = null,
    onCancel: (() -> Unit)? = null,
    roleChangePending: Boolean = false,
    onRequestRoleChange: (() -> Unit)? = null,
    onDeleteAccount: (() -> Unit)? = null,
    onRequestAccountDeletion: (() -> Unit)? = null,
    hasLinkedParents: Boolean = false,
    linkedParentsLoaded: Boolean = true,
    hasOwnRemoteData: Boolean = false,
    accountDeletionInProgress: Boolean = false,
    onComplete: (UserProfile) -> Unit
) {
    val isEditMode = existingProfile != null
    val lang = LocalAppLanguage.current

    var nickname by rememberSaveable { mutableStateOf(existingProfile?.nickname ?: "") }
    var avatar by rememberSaveable { mutableStateOf(existingProfile?.avatar ?: AVATAR_OPTIONS.first()) }
    var role by rememberSaveable { mutableStateOf(existingProfile?.role ?: UserProfile.ROLE_CHILD) }
    var showRoleChangeDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteAccountDialog by rememberSaveable { mutableStateOf(false) }
    var showRequestDeletionDialog by rememberSaveable { mutableStateOf(false) }

    if (showRoleChangeDialog) {
        AlertDialog(
            onDismissRequest = { showRoleChangeDialog = false },
            title = { Text(AppStrings.get("settings.role.change_title", lang)) },
            text = { Text(AppStrings.get("settings.role.change_body", lang)) },
            confirmButton = {
                Button(
                    onClick = {
                        onRequestRoleChange?.invoke()
                        showRoleChangeDialog = false
                    }
                ) {
                    Text(AppStrings.get("settings.role.send_request_btn", lang))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRoleChangeDialog = false }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    if (showRequestDeletionDialog) {
        AlertDialog(
            onDismissRequest = { showRequestDeletionDialog = false },
            title = { Text(AppStrings.get("settings.account.delete_title", lang)) },
            text = { Text(AppStrings.get("settings.account.disconnect_confirm_body", lang)) },
            confirmButton = {
                Button(
                    onClick = {
                        onRequestAccountDeletion?.invoke()
                        showRequestDeletionDialog = false
                    }
                ) {
                    Text(AppStrings.get("settings.account.disconnect_btn", lang))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRequestDeletionDialog = false }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            title = { Text(if (existingProfile?.isInactive == true) AppStrings.get("settings.account.delete_approved_title", lang) else AppStrings.get("settings.account.delete_title", lang)) },
            text = { Text(if (existingProfile?.isInactive == true) AppStrings.get("settings.account.delete_approved_body", lang) else AppStrings.get("settings.account.delete_body", lang)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAccountDialog = false
                        onDeleteAccount?.invoke()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(AppStrings.get("settings.account.delete_confirm", lang))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountDialog = false }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    BackHandler(enabled = onCancel != null) { onCancel?.invoke() }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color    = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {

            if (isEditMode && onCancel != null) {
                Row(
                    modifier          = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onCancel) {
                        Icon(
                            imageVector        = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = AppStrings.get("setup.back", lang)
                        )
                    }
                    Text(
                        text       = AppStrings.get("setup.edit_profile", lang),
                        style      = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                if (!(isEditMode && onCancel != null)) {
                    Spacer(Modifier.height(32.dp))
                }

                if (!isEditMode) {
                    Text("🌸", fontSize = 64.sp)
                }

                if (!(isEditMode && onCancel != null)) {
                    Text(
                        text       = if (isEditMode) AppStrings.get("setup.edit_profile", lang)
                                     else AppStrings.get("setup.welcome", lang),
                        style      = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign  = TextAlign.Center
                    )
                }

                Text(
                    text      = if (isEditMode) AppStrings.get("setup.edit_subtitle", lang)
                                else AppStrings.get("setup.subtitle", lang),
                    style     = MaterialTheme.typography.bodyLarge,
                    color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value         = nickname,
                    onValueChange = { nickname = it.take(30) },
                    label         = { Text(AppStrings.get("setup.your_name", lang)) },
                    placeholder   = { Text(AppStrings.get("setup.name_placeholder", lang)) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )

                Text(
                    text       = AppStrings.get("setup.choose_avatar", lang),
                    style      = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    modifier   = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier              = Modifier.fillMaxWidth().selectableGroup()
                ) {
                    AVATAR_OPTIONS.forEach { emoji ->
                        AvatarOption(
                            emoji    = emoji,
                            selected = emoji == avatar,
                            onClick  = { avatar = emoji }
                        )
                    }
                }

                if (!isEditMode) {
                    Text(
                        text       = AppStrings.get("setup.role_question", lang),
                        style      = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        modifier   = Modifier.fillMaxWidth()
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier              = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            UserProfile.ROLE_CHILD  to AppStrings.get("setup.role.child", lang),
                            UserProfile.ROLE_PARENT to AppStrings.get("setup.role.parent", lang)
                        ).forEach { (r, label) ->
                            FilterChip(
                                selected = role == r,
                                onClick  = { role = r },
                                label    = { Text(label) },
                                colors   = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                if (isEditMode && existingProfile?.isChild == true) {
                    Button(
                        onClick = { showRoleChangeDialog = true },
                        enabled = !roleChangePending && hasLinkedParents,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary
                        )
                    ) {
                        if (roleChangePending) {
                            Icon(Icons.Default.Pending, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(AppStrings.get("settings.role.pending", lang))
                        } else {
                            Text(AppStrings.get("settings.role.change_btn", lang))
                        }
                    }
                    if (!roleChangePending && !hasLinkedParents && linkedParentsLoaded) {
                        Text(
                            text = AppStrings.get("settings.role.needs_parent", lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (isEditMode) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        val isChildWithParents = existingProfile?.isChild == true && hasLinkedParents
                        val isInactive = existingProfile?.isInactive == true
                        val isPending = existingProfile?.pendingDeletion == true

                        if (isChildWithParents && isPending && !isInactive && hasOwnRemoteData) {
                            Text(
                                text = AppStrings.get("settings.account.delete_pending_approval", lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (isChildWithParents && !isInactive && hasOwnRemoteData) {
                                    showRequestDeletionDialog = true
                                } else {
                                    showDeleteAccountDialog = true
                                }
                            },
                            enabled = !accountDeletionInProgress &&
                                !(isChildWithParents && isPending && !isInactive && hasOwnRemoteData),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isInactive || (isChildWithParents && !hasOwnRemoteData)) AppStrings.get("settings.account.delete_confirm", lang)
                                else AppStrings.get("settings.account.delete_btn", lang)
                            )
                        }
                    }
                }

                Button(
                    onClick  = {
                        val base = existingProfile ?: UserProfile()
                        onComplete(
                            base.copy(
                                nickname = nickname.trim(),
                                avatar   = avatar,
                                role     = if (isEditMode) base.role else role
                            )
                        )
                    },
                    enabled  = nickname.isNotBlank() && !accountDeletionInProgress,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text  = if (isEditMode) AppStrings.get("setup.save_btn", lang)
                                else AppStrings.get("setup.start_btn", lang),
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                if (isEditMode && onCancel != null) {
                    TextButton(
                        onClick  = { onCancel() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text  = AppStrings.get("setup.cancel_btn", lang),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun AvatarOption(
    emoji:    String,
    selected: Boolean,
    onClick:  () -> Unit
) {
    val borderColor = avatarOptionBorderColor(selected, MaterialTheme.colorScheme)
    val bgColor     = if (selected) MaterialTheme.colorScheme.primaryContainer
                      else MaterialTheme.colorScheme.surfaceVariant

    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(bgColor)
            .border(2.dp, borderColor, CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(emoji, fontSize = 26.sp)
    }
}
