package ee.nano.ui.settings

import ee.nano.domain.enum.UserRole
import ee.nano.domain.enum.UserRole.CHILD
import ee.nano.domain.enum.UserRole.PARENT
import ee.nano.domain.model.Nickname
import ee.nano.domain.model.AVATAR_OPTIONS
import ee.nano.domain.model.UserProfile
import ee.nano.sync.OwnDataState
import ee.nano.sync.OwnDataState.FAILED
import ee.nano.sync.OwnDataState.LOADING
import ee.nano.sync.OwnDataState.READY
import ee.nano.ui.common.TextInputKind
import ee.nano.ui.common.rememberDoneClearsFocus
import ee.nano.ui.settings.SetupDialog.DELETE_ACCOUNT
import ee.nano.ui.settings.SetupDialog.REQUEST_DELETION
import ee.nano.ui.settings.SetupDialog.ROLE_CHANGE
import ee.nano.ui.theme.AppIcons
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import ee.nano.ui.common.PlatformBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.Spacing
import ee.nano.ui.common.outlinedFilterChipBorder

@Composable
fun SetupScreen(
    modifier: Modifier = Modifier,
    existingProfile: UserProfile? = null,
    onCancel: (() -> Unit)? = null,
    roleChangePending: Boolean = false,
    onRequestRoleChange: (() -> Unit)? = null,
    onDeleteAccount: (() -> Unit)? = null,
    onRequestAccountDeletion: (() -> Unit)? = null,
    hasLinkedParents: Boolean = false,
    linkedParentsLoaded: Boolean = true,
    hasOwnRemoteData: Boolean = false,
    ownDataState: OwnDataState = READY,
    onReloadOwnData: () -> Unit = {},
    accountDeletionInProgress: Boolean = false,
    onComplete: (UserProfile) -> Unit
) {
    val isEditMode = existingProfile != null
    val hasTopBar = onCancel != null
    val title = AppStrings.get(if (isEditMode) "setup.edit_profile" else "setup.welcome", LocalAppLanguage.current)

    var nickname by rememberSaveable(isEditMode) { mutableStateOf(existingProfile?.nickname ?: "") }
    var avatar by rememberSaveable(isEditMode) { mutableStateOf(existingProfile?.avatar ?: AVATAR_OPTIONS.first()) }
    var role by rememberSaveable(isEditMode) { mutableStateOf(existingProfile?.role ?: CHILD) }
    var openDialog by rememberSaveable(isEditMode) { mutableStateOf<SetupDialog?>(null) }

    val shownDialog = openDialog.takeIf {
        if (it == ROLE_CHANGE) !accountDeletionInProgress else ownDataState == READY
    }
    SetupDialogs(shownDialog, { openDialog = null }, existingProfile, onRequestRoleChange, onRequestAccountDeletion, onDeleteAccount)

    PlatformBackHandler(enabled = onCancel != null) { onCancel?.invoke() }

    Surface(
        modifier = modifier.fillMaxSize().semantics { paneTitle = title },
        color    = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            onCancel?.let { SetupTopBar(onBack = it, title = title.takeIf { isEditMode }) }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                SetupHeader(isEditMode = isEditMode, hasTopBar = hasTopBar, title = title)
                NicknameField(nickname = nickname, onChange = { nickname = Nickname.limit(it) })
                AvatarPicker(selected = avatar, onSelect = { avatar = it })
                if (!isEditMode) RoleChooser(selected = role, onSelect = { role = it })

                Spacer(Modifier.height(Spacing.sm))

                if (existingProfile != null && existingProfile.isChild) {
                    RoleChangeSection(roleChangePending, hasLinkedParents, linkedParentsLoaded, accountDeletionInProgress) {
                        openDialog = ROLE_CHANGE
                    }
                }

                if (existingProfile != null) {
                    AccountDeletionSection(
                        existingProfile, hasLinkedParents, hasOwnRemoteData, ownDataState, onReloadOwnData, accountDeletionInProgress,
                        onRequestDeletion = { openDialog = REQUEST_DELETION },
                        onDelete = { openDialog = DELETE_ACCOUNT }
                    )
                }

                SetupActions(
                    isEditMode = isEditMode,
                    saveEnabled = nickname.isNotBlank() && !accountDeletionInProgress,
                    onSave = {
                        val base = existingProfile ?: UserProfile()
                        onComplete(base.copy(nickname = nickname.trim(), avatar = avatar, role = if (isEditMode) base.role else role))
                    },
                    onCancel = onCancel
                )

                Spacer(Modifier.height(Spacing.lg))
            }
        }
    }
}

@Composable
private fun SetupTopBar(onBack: () -> Unit, title: String?) {
    val lang = LocalAppLanguage.current
    Row(
        modifier          = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector        = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = AppStrings.get("setup.back", lang)
            )
        }
        if (title != null) {
            Text(
                text       = title,
                modifier   = Modifier.semantics { heading() },
                style      = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun SetupHeader(isEditMode: Boolean, hasTopBar: Boolean, title: String) {
    val lang = LocalAppLanguage.current
    if (!hasTopBar) Spacer(Modifier.height(Spacing.xxl))
    if (!isEditMode) Text("🌸", fontSize = EmojiSize.Splash)
    if (!(isEditMode && hasTopBar)) {
        Text(
            text       = title,
            modifier   = Modifier.semantics { heading() },
            style      = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign  = TextAlign.Center
        )
    }
    Text(
        text      = AppStrings.get(if (isEditMode) "setup.edit_subtitle" else "setup.subtitle", lang),
        style     = MaterialTheme.typography.bodyLarge,
        color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(Spacing.sm))
}

@Composable
private fun NicknameField(nickname: String, onChange: (String) -> Unit) {
    val lang = LocalAppLanguage.current
    OutlinedTextField(
        value         = nickname,
        onValueChange = onChange,
        keyboardOptions = TextInputKind.PERSON_NAME.keyboardOptions,
        keyboardActions = rememberDoneClearsFocus(),
        label         = { Text(AppStrings.get("setup.your_name", lang)) },
        placeholder   = { Text(AppStrings.get("setup.name_placeholder", lang)) },
        singleLine    = true,
        modifier      = Modifier.fillMaxWidth()
    )
}

@Composable
private fun AvatarPicker(selected: String, onSelect: (String) -> Unit) {
    val lang = LocalAppLanguage.current
    Text(
        text       = AppStrings.get("setup.choose_avatar", lang),
        style      = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
        modifier   = Modifier.fillMaxWidth()
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier              = Modifier.fillMaxWidth().selectableGroup()
    ) {
        AVATAR_OPTIONS.forEach { emoji ->
            AvatarOption(emoji = emoji, selected = emoji == selected, onClick = { onSelect(emoji) })
        }
    }
}

@Composable
private fun RoleChooser(selected: UserRole, onSelect: (UserRole) -> Unit) {
    val lang = LocalAppLanguage.current
    Text(
        text       = AppStrings.get("setup.role_question", lang),
        style      = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
        modifier   = Modifier.fillMaxWidth()
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier              = Modifier.fillMaxWidth()
    ) {
        listOf(
            CHILD  to AppStrings.get("setup.role.child", lang),
            PARENT to AppStrings.get("setup.role.parent", lang)
        ).forEach { (r, label) ->
            FilterChip(
                selected = selected == r,
                border = outlinedFilterChipBorder(selected = selected == r),
                onClick  = { onSelect(r) },
                label    = { Text(label) },
                colors   = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}

@Composable
private fun RoleChangeSection(
    roleChangePending: Boolean,
    hasLinkedParents: Boolean,
    linkedParentsLoaded: Boolean,
    accountDeletionInProgress: Boolean,
    onClick: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Button(
        onClick = onClick,
        enabled = !roleChangePending && hasLinkedParents && !accountDeletionInProgress,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
        shape = MaterialTheme.shapes.small
    ) {
        if (roleChangePending) {
            Icon(AppIcons.Pending, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Spacing.sm))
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

@Composable
private fun AccountDeletionSection(
    profile: UserProfile,
    hasLinkedParents: Boolean,
    hasOwnRemoteData: Boolean,
    ownDataState: OwnDataState,
    onReloadOwnData: () -> Unit,
    accountDeletionInProgress: Boolean,
    onRequestDeletion: () -> Unit,
    onDelete: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val isChildWithParents = profile.isChild && hasLinkedParents
    val mustAsk = isChildWithParents && !profile.isInactive && hasOwnRemoteData
    val waitingForApproval = mustAsk && profile.pendingDeletion
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        val hint = when {
            ownDataState == LOADING -> "settings.account.delete_loading"
            ownDataState == FAILED -> "settings.account.delete_load_failed"
            waitingForApproval -> "settings.account.delete_pending_approval"
            else -> null
        }
        AccountDeletionStatus(accountDeletionInProgress, lang, color = MaterialTheme.colorScheme.secondary)
        if (!accountDeletionInProgress && hint != null) {
            Text(
                text = AppStrings.get(hint, lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = Spacing.sm)
            )
        }
        if (ownDataState == FAILED) {
            TextButton(onClick = onReloadOwnData, enabled = !accountDeletionInProgress, shape = MaterialTheme.shapes.small) {
                Text(AppStrings.get("error.retry", lang))
            }
        }
        OutlinedButton(
            onClick = { if (mustAsk) onRequestDeletion() else onDelete() },
            enabled = ownDataState == READY && !accountDeletionInProgress && !waitingForApproval,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small
        ) {
            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Spacing.sm))
            Text(
                AppStrings.get(
                    if (profile.isInactive || (isChildWithParents && !hasOwnRemoteData)) "settings.account.delete_confirm"
                    else "settings.account.delete_btn",
                    lang
                )
            )
        }
    }
}

@Composable
private fun SetupActions(isEditMode: Boolean, saveEnabled: Boolean, onSave: () -> Unit, onCancel: (() -> Unit)?) {
    val lang = LocalAppLanguage.current
    Button(
        onClick  = onSave,
        enabled  = saveEnabled,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text  = AppStrings.get(if (isEditMode) "setup.save_btn" else "setup.start_btn", lang),
            style = MaterialTheme.typography.titleMedium
        )
    }
    if (onCancel != null) {
        TextButton(
            onClick  = onCancel,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small
        ) {
            Text(
                text  = AppStrings.get("setup.cancel_btn", lang),
                style = MaterialTheme.typography.titleMedium
            )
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
        Text(emoji, fontSize = EmojiSize.AvatarPicker)
    }
}
