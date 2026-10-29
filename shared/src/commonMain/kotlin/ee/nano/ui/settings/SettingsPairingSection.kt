package ee.nano.ui.settings

import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.UserProfile
import ee.nano.sync.PairingStatus
import ee.nano.sync.shareTapMakesCode
import ee.nano.ui.diary.SectionLabel
import ee.nano.ui.theme.AppIcons
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.NicknameKind
import ee.nano.util.displayNickname
import ee.nano.util.fallbackOnError
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.Spacing

@Stable
internal class ChildLinkDialogState {
    var showLinkDialog by mutableStateOf(false)
    var linkCodeInput by mutableStateOf("")
    var linkingInProgress by mutableStateOf(false)
    var pendingExistingChildLink by mutableStateOf<ChildLinkPreview?>(null)
    var childToUnlinkUid by mutableStateOf<String?>(null)
    var linkFailed by mutableStateOf(false)

    suspend fun submitLinkCode(
        previewChildLink: suspend (String) -> ChildLinkPreview?,
        linkChildAndWait: suspend (String, Boolean) -> LinkedChild?
    ) {
        linkingInProgress = true
        linkFailed = false
        val requestedCode = linkCodeInput
        try {
            val preview = fallbackOnError(null, "Pairing code preview") { previewChildLink(requestedCode) }
            if (preview == null) { linkFailed = true; return }
            if (preview.isAlreadyLinked) {
                pendingExistingChildLink = preview
                showLinkDialog = false
            } else {
                if (fallbackOnError(null, "Linking the child") { linkChildAndWait(requestedCode, true) } == null) { linkFailed = true; return }
                showLinkDialog = false
                linkCodeInput = ""
            }
        } finally {
            linkingInProgress = false
        }
    }

    suspend fun confirmExistingLink(
        pendingLink: ChildLinkPreview,
        linkChildAndWait: suspend (String, Boolean) -> LinkedChild?
    ) {
        linkingInProgress = true
        linkFailed = false
        try {
            if (fallbackOnError(null, "Linking the child after the confirmation") { linkChildAndWait(pendingLink.code, true) } == null) { linkFailed = true; return }
            pendingExistingChildLink = null
            linkCodeInput = ""
        } finally {
            linkingInProgress = false
        }
    }

    fun closeLinkDialog() {
        showLinkDialog = false
        linkFailed = false
    }

    fun closeUpdateDialog() {
        pendingExistingChildLink = null
        linkFailed = false
    }

    fun linkError(lastError: String?): String? = lastError ?: if (linkFailed) LINK_FAILED_ERROR else null

    companion object {
        private const val LINK_FAILED_ERROR = "sync.error.link_failed"

        val StateSaver: Saver<ChildLinkDialogState, Any> = listSaver(
            save = { state ->
                val pending = state.pendingExistingChildLink
                listOf(
                    state.showLinkDialog, state.linkCodeInput, state.linkFailed, state.childToUnlinkUid,
                    pending?.code, pending?.childUid, pending?.nickname, pending?.avatar, pending?.isAlreadyLinked
                )
            },
            restore = { saved ->
                ChildLinkDialogState().apply {
                    showLinkDialog = saved[0] as Boolean
                    linkCodeInput = saved[1] as String
                    linkFailed = saved[2] as Boolean
                    childToUnlinkUid = saved[3] as String?
                    pendingExistingChildLink = (saved[4] as String?)?.let { code ->
                        ChildLinkPreview(
                            code = code,
                            childUid = saved[5] as String,
                            nickname = saved[6] as String,
                            avatar = saved[7] as String,
                            isAlreadyLinked = saved[8] as Boolean
                        )
                    }
                }
            }
        )
    }
}

@Composable
internal fun SettingsPairingSection(
    profile: UserProfile,
    pairingCode: String?,
    pairingStatus: PairingStatus,
    linkedParents: List<LinkedParent>,
    linkedChildren: List<LinkedChild>,
    isFirebase: Boolean,
    lastError: String?,
    lang: AppLanguage,
    onGenerateCode: () -> Unit,
    onCopyCode: (String) -> Unit,
    previewChildLink: suspend (String) -> ChildLinkPreview?,
    linkChildAndWait: suspend (String, Boolean) -> LinkedChild?,
    onClearError: () -> Unit,
    hasChildData: (String) -> Boolean,
    enabled: Boolean = true,
    onUnlinkChild: (String) -> Unit
) {
    val state = rememberSaveable(saver = ChildLinkDialogState.StateSaver) { ChildLinkDialogState() }
    val coroutineScope = rememberCoroutineScope()

    if (state.showLinkDialog) LinkChildDialog(state, lastError, lang, coroutineScope, previewChildLink, linkChildAndWait, onClearError, enabled)
    state.pendingExistingChildLink?.let { pendingLink ->
        UpdateChildLinkDialog(state, pendingLink, lastError, lang, coroutineScope, linkChildAndWait, onClearError, enabled)
    }
    val childToUnlink = state.childToUnlinkUid?.let { uid -> linkedChildren.find { it.uid == uid } }
    childToUnlink?.let { child -> UnlinkChildDialog(state, child, hasChildData(child.uid), lang, enabled, onUnlinkChild) }

    if (profile.isChild) {
        SectionLabel(AppStrings.get("settings.share_with_parent", lang))
        if (profile.nickname.isBlank()) {
            AnonymousShareInfo(lang)
        } else {
            ShareCode(pairingCode, pairingStatus, isFirebase, enabled, lang, onGenerateCode, onCopyCode)
        }
    }

    if (profile.isChild) {
        LinkedParentsList(linkedParents, lang)
    }

    if (profile.isParent) {
        LinkedChildrenList(
            linkedChildren, isFirebase, enabled, lang,
            onAddChild = { state.linkFailed = false; state.showLinkDialog = true }, onUnlink = { state.childToUnlinkUid = it.uid }
        )
    }
}

@Composable
private fun LinkChildDialog(
    state: ChildLinkDialogState,
    lastError: String?,
    lang: AppLanguage,
    coroutineScope: CoroutineScope,
    previewChildLink: suspend (String) -> ChildLinkPreview?,
    linkChildAndWait: suspend (String, Boolean) -> LinkedChild?,
    onClearError: () -> Unit,
    enabled: Boolean
) {
    AlertDialog(
        onDismissRequest = { state.closeLinkDialog(); onClearError() },
        title  = { Text(AppStrings.get("settings.link_child_title", lang)) },
        text   = { LinkCodeField(state, lastError, lang) },
        confirmButton = {
            Button(
                onClick = {
                    state.linkingInProgress = true
                    onClearError()
                    coroutineScope.launch { state.submitLinkCode(previewChildLink, linkChildAndWait) }
                },
                enabled = state.linkCodeInput.length == 8 && !state.linkingInProgress && enabled
            ) {
                if (state.linkingInProgress) CircularProgressIndicator(modifier = Modifier.size(18.dp))
                else Text(AppStrings.get("settings.link_btn", lang))
            }
        },
        dismissButton = {
            TextButton(onClick = { state.closeLinkDialog(); onClearError() }) {
                Text(AppStrings.get("action.cancel", lang))
            }
        }
    )
}

@Composable
private fun LinkCodeField(state: ChildLinkDialogState, lastError: String?, lang: AppLanguage) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(
            AppStrings.get("settings.link_child_prompt", lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
        )
        OutlinedTextField(
            value         = state.linkCodeInput,
            onValueChange = { state.linkCodeInput = it.uppercase().take(8) },
            placeholder   = { Text("XXXXXXXX") },
            singleLine    = true,
            modifier      = Modifier.fillMaxWidth()
        )
        state.linkError(lastError)?.let { LinkErrorText(it, lang) }
    }
}

@Composable
private fun LinkErrorText(error: String, lang: AppLanguage) {
    Text(
        AppStrings.get(error, lang),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error
    )
}

@Composable
private fun UpdateChildLinkDialog(
    state: ChildLinkDialogState,
    pendingLink: ChildLinkPreview,
    lastError: String?,
    lang: AppLanguage,
    coroutineScope: CoroutineScope,
    linkChildAndWait: suspend (String, Boolean) -> LinkedChild?,
    onClearError: () -> Unit,
    enabled: Boolean
) {
    AlertDialog(
        onDismissRequest = { state.closeUpdateDialog(); onClearError() },
        title = { Text(AppStrings.get("settings.update_child_link_title", lang)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    AppStrings.get("settings.update_child_link_body", lang)
                        .replace("{child}", "${pendingLink.avatar} ${displayNickname(pendingLink.nickname, NicknameKind.CHILD, lang)}")
                )
                if (state.linkFailed) state.linkError(lastError)?.let { LinkErrorText(it, lang) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    state.linkingInProgress = true
                    onClearError()
                    coroutineScope.launch { state.confirmExistingLink(pendingLink, linkChildAndWait) }
                },
                enabled = !state.linkingInProgress && enabled
            ) {
                Text(AppStrings.get("settings.update_child_link_confirm", lang))
            }
        },
        dismissButton = {
            TextButton(onClick = { state.closeUpdateDialog(); onClearError() }) {
                Text(AppStrings.get("action.cancel", lang))
            }
        }
    )
}

@Composable
private fun UnlinkChildDialog(
    state: ChildLinkDialogState,
    child: LinkedChild,
    hasData: Boolean,
    lang: AppLanguage,
    enabled: Boolean,
    onUnlinkChild: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = { state.childToUnlinkUid = null },
        title = { Text(AppStrings.get("settings.unlink_child_title", lang)) },
        text = {
            Text(
                AppStrings.get(if (hasData) "settings.unlink_child_body" else "settings.unlink_child_no_data_body", lang)
                    .replace("{name}", "${child.avatar} ${displayNickname(child.nickname, NicknameKind.CHILD, lang)}")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onUnlinkChild(child.uid)
                    state.childToUnlinkUid = null
                },
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text(AppStrings.get("settings.unlink_child_confirm", lang))
            }
        },
        dismissButton = {
            TextButton(onClick = { state.childToUnlinkUid = null }) {
                Text(AppStrings.get("action.cancel", lang))
            }
        }
    )
}

@Composable
private fun AnonymousShareInfo(lang: AppLanguage) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.large,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier              = Modifier.padding(Spacing.lg),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text("🤝", fontSize = EmojiSize.AvatarSmall, modifier = Modifier.alpha(0.5f))
            Spacer(Modifier.width(Spacing.md))
            Text(
                text       = AppStrings.get("settings.anon.share_info", lang),
                style      = MaterialTheme.typography.bodySmall,
                color      = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ShareCode(
    pairingCode: String?,
    pairingStatus: PairingStatus,
    isFirebase: Boolean,
    enabled: Boolean,
    lang: AppLanguage,
    onGenerateCode: () -> Unit,
    onCopyCode: (String) -> Unit
) {
    var showCode by rememberSaveable { mutableStateOf(false) }

    if (showCode) {
        val existingCode = pairingCode
        if (existingCode != null) {
            PairingCodeCard(
                code      = existingCode,
                status    = pairingStatus,
                onCopy    = { onCopyCode(existingCode) },
                enabled   = enabled,
                onRefresh = onGenerateCode
            )
        } else {
            OutlinedButton(
                onClick  = onGenerateCode,
                modifier = Modifier.fillMaxWidth(),
                enabled  = isFirebase && enabled
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(AppStrings.get("settings.generate_code", lang))
            }
        }
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape    = MaterialTheme.shapes.large,
            colors   = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Row(
                modifier              = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = isFirebase && enabled) {
                        if (shareTapMakesCode(pairingCode, pairingStatus)) {
                            onGenerateCode()
                        }
                        showCode = true
                    }
                    .padding(Spacing.lg),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text("🤝", fontSize = EmojiSize.AvatarSmall)
                Spacer(Modifier.width(Spacing.md))
                Text(
                    text       = AppStrings.get("settings.share_code_btn", lang),
                    style      = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color      = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun LinkedParentsList(linkedParents: List<LinkedParent>, lang: AppLanguage) {
    HorizontalDivider()
    SectionLabel(AppStrings.get("settings.linked_parents", lang))

    if (linkedParents.isEmpty()) {
        Text(
            text     = AppStrings.get("settings.no_linked_parents", lang),
            style    = MaterialTheme.typography.bodySmall,
            color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f),
            modifier = Modifier.padding(vertical = Spacing.xs)
        )
    } else {
        linkedParents.forEach { parent ->
            LinkedParentRow(
                parent = parent
            )
        }
    }

    Spacer(Modifier.height(Spacing.sm))
}

@Composable
private fun LinkedChildrenList(
    linkedChildren: List<LinkedChild>,
    isFirebase: Boolean,
    enabled: Boolean,
    lang: AppLanguage,
    onAddChild: () -> Unit,
    onUnlink: (LinkedChild) -> Unit
) {
    SectionLabel(AppStrings.get("settings.my_children", lang))

    OutlinedButton(
        onClick  = onAddChild,
        modifier = Modifier.fillMaxWidth(),
        enabled  = isFirebase && enabled
    ) {
        Icon(AppIcons.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(AppStrings.get("settings.add_child", lang))
    }

    if (linkedChildren.isEmpty()) {
        Text(
            text  = AppStrings.get("settings.no_children", lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f),
            modifier = Modifier.padding(vertical = Spacing.xs)
        )
    } else {
        linkedChildren.forEach { child ->
            LinkedChildRow(
                child         = child,
                unlinkEnabled = enabled,
                onUnlink      = { onUnlink(child) }
            )
        }
    }
}
