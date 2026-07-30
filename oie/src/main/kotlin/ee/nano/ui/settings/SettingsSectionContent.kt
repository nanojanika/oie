package ee.nano.ui.settings

import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.AVATAR_OPTIONS
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent

import ee.nano.domain.model.UserProfile
import ee.nano.sync.ChildLinkPreview
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.SymptomMarkX
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.diary.SectionLabel
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Pending
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSectionContent(
    syncViewModel:       SyncViewModel,
    onEditProfile:       () -> Unit,
    onLanguageChanged:   ((AppLanguage) -> Unit)? = null,
    onDefaultTabChanged: ((String) -> Unit)? = null
) {
    val context        = LocalContext.current
    val profileStore   = remember { UserProfileStore(context) }
    val lang           = LocalAppLanguage.current
    val uriHandler     = LocalUriHandler.current
    val profile        by syncViewModel.activeProfile.collectAsState()
    val pairingCode    by syncViewModel.pairingCode.collectAsState()
    val pairingStatus by syncViewModel.pairingStatus.collectAsState()
    val linkedChildren    by syncViewModel.linkedChildren.collectAsState()
    val linkedParentsList by syncViewModel.linkedParentsList.collectAsState()
    val roleChangeRequests by syncViewModel.roleChangeRequests.collectAsState()
    val accountDeletionRequests by syncViewModel.accountDeletionRequests.collectAsState()
    val roleChangePending  by syncViewModel.roleChangePending.collectAsState()
    val dependents        by syncViewModel.dependents.collectAsState()
    val isFirebase     by syncViewModel.isFirebaseAvailable.collectAsState()
    val lastError      by syncViewModel.lastError.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    val isLandscape    = rememberIsLandscape()
    val isActualTablet = rememberIsActualTablet()

    var currentDefaultTab by remember { mutableStateOf(profile.resolvedDefaultTab) }


    var showLinkDialog    by remember { mutableStateOf(false) }
    var linkCodeInput     by remember { mutableStateOf("") }
    var linkingInProgress by remember { mutableStateOf(false) }
    var pendingExistingChildLink by remember { mutableStateOf<ChildLinkPreview?>(null) }
    
    var childToUnlink by remember { mutableStateOf<LinkedChild?>(null) }
    var parentToUnlink by remember { mutableStateOf<LinkedParent?>(null) }

    var showAddDependentDialog by remember { mutableStateOf(false) }
    var depNicknameInput       by remember { mutableStateOf("") }
    var depAvatarInput         by remember { mutableStateOf(AVATAR_OPTIONS.first()) }
    var editingDependent       by remember { mutableStateOf<DependentPerson?>(null) }

    if (showLinkDialog) {
        AlertDialog(
            onDismissRequest = { showLinkDialog = false },
            title  = { Text(AppStrings.get("settings.link_child_title", lang)) },
            text   = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        AppStrings.get("settings.link_child_prompt", lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                    OutlinedTextField(
                        value         = linkCodeInput,
                        onValueChange = { linkCodeInput = it.uppercase().take(8) },
                        placeholder   = { Text("XXXXXXXX") },
                        singleLine    = true,
                        modifier      = Modifier.fillMaxWidth()
                    )
                    if (lastError != null) {
                        Text(
                            lastError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        linkingInProgress = true
                        val requestedCode = linkCodeInput
                        coroutineScope.launch {
                            val preview = syncViewModel.previewChildLinkByCode(requestedCode)
                            if (preview != null) {
                                if (preview.isAlreadyLinked) {
                                    pendingExistingChildLink = preview
                                    showLinkDialog = false
                                } else {
                                    syncViewModel.linkChildByCodeAndWait(
                                        requestedCode,
                                        allowExistingUpdate = true
                                    )
                                    showLinkDialog = false
                                    linkCodeInput = ""
                                }
                            }
                            linkingInProgress = false
                        }
                    },
                    enabled = linkCodeInput.length == 8 && !linkingInProgress
                ) {
                    if (linkingInProgress) CircularProgressIndicator(modifier = Modifier.size(18.dp))
                    else Text(AppStrings.get("settings.link_btn", lang))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLinkDialog = false; syncViewModel.clearLastError() }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    pendingExistingChildLink?.let { pendingLink ->
        AlertDialog(
            onDismissRequest = { pendingExistingChildLink = null },
            title = { Text(AppStrings.get("settings.update_child_link_title", lang)) },
            text = {
                Text(
                    AppStrings.get("settings.update_child_link_body", lang)
                        .replace("{child}", "${pendingLink.avatar} ${pendingLink.nickname}")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        linkingInProgress = true
                        coroutineScope.launch {
                            syncViewModel.linkChildByCodeAndWait(
                                pendingLink.code,
                                allowExistingUpdate = true
                            )
                            pendingExistingChildLink = null
                            linkCodeInput = ""
                            linkingInProgress = false
                        }
                    },
                    enabled = !linkingInProgress
                ) {
                    Text(AppStrings.get("settings.update_child_link_confirm", lang))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingExistingChildLink = null }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    childToUnlink?.let { child ->
        val hasData = syncViewModel.hasChildData(child.uid)
        AlertDialog(
            onDismissRequest = { childToUnlink = null },
            title = {
                Text(
                    if (hasData) AppStrings.get("settings.unlink_child_title", lang)
                    else AppStrings.get("action.delete", lang) + " " + AppStrings.get("setup.role.child", lang).lowercase() + "?"
                )
            },
            text = {
                Text(
                    if (hasData) {
                        AppStrings.get("settings.unlink_child_body", lang)
                            .replace("{name}", "${child.avatar} ${child.nickname}")
                    } else {
                        if (lang == AppLanguage.ET) "Kas soovid kustutada lapse ${child.avatar} ${child.nickname}? Kuna tal andmeid pole, eemaldatakse ta nimekirjast kohe."
                        else "Do you want to delete child ${child.avatar} ${child.nickname}? Since they have no data, they will be removed from the list immediately."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        syncViewModel.unlinkChild(child.uid)
                        childToUnlink = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(
                        if (hasData) AppStrings.get("settings.unlink_child_confirm", lang)
                        else AppStrings.get("action.delete", lang)
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { childToUnlink = null }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    parentToUnlink?.let { parent ->
        AlertDialog(
            onDismissRequest = { parentToUnlink = null },
            title = { Text(AppStrings.get("settings.unlink_parent_title", lang)) },
            text = {
                Text(
                    AppStrings.get("settings.unlink_parent_body", lang)
                        .replace("{name}", "${parent.avatar} ${parent.nickname}")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        syncViewModel.unlinkParent(parent.uid)
                        parentToUnlink = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(AppStrings.get("settings.unlink_child_confirm", lang))
                }
            },
            dismissButton = {
                TextButton(onClick = { parentToUnlink = null }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    if (showAddDependentDialog) {
        AlertDialog(
            onDismissRequest = {
                showAddDependentDialog = false
                depNicknameInput = ""
                depAvatarInput   = AVATAR_OPTIONS.first()
            },
            title = { Text(AppStrings.get("settings.add_managed_title", lang)) },
            text  = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value         = depNicknameInput,
                        onValueChange = { depNicknameInput = it.take(30) },
                        label         = { Text(AppStrings.get("settings.name_label", lang)) },
                        placeholder   = { Text(AppStrings.get("settings.name_placeholder", lang)) },
                        singleLine    = true,
                        modifier      = Modifier.fillMaxWidth()
                    )
                    Text(
                        text  = AppStrings.get("settings.choose_avatar", lang),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier              = Modifier.fillMaxWidth()
                    ) {
                        AVATAR_OPTIONS.forEach { emoji ->
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (emoji == depAvatarInput)
                                            MaterialTheme.colorScheme.primaryContainer
                                        else
                                            MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .border(
                                        2.dp,
                                        if (emoji == depAvatarInput)
                                            MaterialTheme.colorScheme.primary
                                        else
                                            MaterialTheme.colorScheme.outlineVariant,
                                        CircleShape
                                    )
                                    .clickable { depAvatarInput = emoji },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(emoji, fontSize = 20.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick  = {
                        syncViewModel.createDependent(depNicknameInput.trim(), depAvatarInput)
                        showAddDependentDialog = false
                        depNicknameInput = ""
                        depAvatarInput   = AVATAR_OPTIONS.first()
                    },
                    enabled  = depNicknameInput.isNotBlank()
                ) { Text(AppStrings.get("action.add", lang)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddDependentDialog = false
                    depNicknameInput = ""
                    depAvatarInput   = AVATAR_OPTIONS.first()
                }) { Text(AppStrings.get("action.cancel", lang)) }
            }
        )
    }

    editingDependent?.let { dependent ->
        var editNicknameInput by remember(dependent.id) { mutableStateOf(dependent.nickname) }
        var editAvatarInput   by remember(dependent.id) { mutableStateOf(dependent.avatar) }
        AlertDialog(
            onDismissRequest = { editingDependent = null },
            title = { Text(AppStrings.get("settings.edit_managed_title", lang)) },
            text  = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value         = editNicknameInput,
                        onValueChange = { editNicknameInput = it.take(30) },
                        label         = { Text(AppStrings.get("settings.name_label", lang)) },
                        placeholder   = { Text(AppStrings.get("settings.name_placeholder", lang)) },
                        singleLine    = true,
                        modifier      = Modifier.fillMaxWidth()
                    )
                    Text(
                        text  = AppStrings.get("settings.choose_avatar", lang),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier              = Modifier.fillMaxWidth()
                    ) {
                        AVATAR_OPTIONS.forEach { emoji ->
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (emoji == editAvatarInput)
                                            MaterialTheme.colorScheme.primaryContainer
                                        else
                                            MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .border(
                                        2.dp,
                                        if (emoji == editAvatarInput)
                                            MaterialTheme.colorScheme.primary
                                        else
                                            MaterialTheme.colorScheme.outlineVariant,
                                        CircleShape
                                    )
                                    .clickable { editAvatarInput = emoji },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(emoji, fontSize = 20.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        syncViewModel.updateDependent(
                            dependent.id,
                            editNicknameInput.trim(),
                            editAvatarInput
                        )
                        editingDependent = null
                    },
                    enabled = editNicknameInput.isNotBlank()
                ) { Text(AppStrings.get("action.save", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { editingDependent = null }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {

        AdaptiveTopBar(
            title = AppStrings.get("settings.title", lang),
            isLandscape = isLandscape && !isActualTablet,
            onLanguageChanged = onLanguageChanged
        )

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

            if (profile.nickname.isBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape    = MaterialTheme.shapes.large,
                    colors   = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(
                        modifier              = Modifier.padding(16.dp),
                        verticalArrangement   = Arrangement.spacedBy(8.dp)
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
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape    = MaterialTheme.shapes.large,
                    colors   = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Row(
                        modifier              = Modifier.padding(16.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(profile.avatar, fontSize = 48.sp)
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

            if (!isFirebase) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors   = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Text(
                        text    = AppStrings.get("settings.firebase_warning", lang),
                        style   = MaterialTheme.typography.bodySmall,
                        color   = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Divider()
            SectionLabel(AppStrings.get("settings.default_view", lang))

            val tabOptions = listOf(
                UserProfile.DEFAULT_TAB_SYMPTOM to AppStrings.get("settings.default_symptom", lang),
                UserProfile.DEFAULT_TAB_ALLERGY to AppStrings.get("settings.default_allergy", lang),
                UserProfile.DEFAULT_TAB_OIE  to AppStrings.get("settings.default_oie", lang)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                tabOptions.forEach { (tabKey, tabLabel) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                currentDefaultTab = tabKey
                                profileStore.setDefaultTab(tabKey)
                                onDefaultTabChanged?.invoke(tabKey)
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector        = if (currentDefaultTab == tabKey)
                                Icons.Default.RadioButtonChecked
                            else
                                Icons.Default.RadioButtonUnchecked,
                            contentDescription = null,
                            tint               = if (currentDefaultTab == tabKey)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                            modifier           = Modifier.size(20.dp)
                        )
                        Text(
                            text  = tabLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Divider()

            SectionLabel(AppStrings.get("settings.language", lang))

            val langOptions = listOf(
                AppLanguage.ET to AppStrings.get("settings.lang.et", lang),
                AppLanguage.EN to AppStrings.get("settings.lang.en", lang)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                langOptions.forEach { (langKey, langLabel) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onLanguageChanged?.invoke(langKey)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector        = if (lang == langKey)
                                Icons.Default.RadioButtonChecked
                            else
                                Icons.Default.RadioButtonUnchecked,
                            contentDescription = null,
                            tint               = if (lang == langKey)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                            modifier           = Modifier.size(20.dp)
                        )
                        Text(
                            text  = langLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 24.sp),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Divider()

            if (profile.isChild) {
                SectionLabel(AppStrings.get("settings.share_with_parent", lang))

                var showCode by remember { mutableStateOf(false) }

                if (showCode) {
                    val existingCode = pairingCode ?: profile.pairingCode
                    if (existingCode != null) {
                        PairingCodeCard(
                            code      = existingCode,
                            status    = pairingStatus,
                            onCopy    = { copyToClipboard(context, existingCode) },
                            onRefresh = { syncViewModel.generatePairingCode() }
                        )
                    } else {
                        OutlinedButton(
                            onClick  = { syncViewModel.generatePairingCode() },
                            modifier = Modifier.fillMaxWidth(),
                            enabled  = isFirebase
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
                                .clickable(enabled = isFirebase) {
                                    if ((pairingCode ?: profile.pairingCode) == null) {
                                        syncViewModel.generatePairingCode()
                                    }
                                    showCode = true
                                }
                                .padding(16.dp),
                            verticalAlignment     = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text("🤝", fontSize = 24.sp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text       = AppStrings.get("settings.share_code_btn", lang),
                                style      = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color      = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            if (profile.isChild) {
                Divider()
                SectionLabel(AppStrings.get("settings.linked_parents", lang))

                if (linkedParentsList.isEmpty()) {
                    Text(
                        text     = AppStrings.get("settings.no_linked_parents", lang),
                        style    = MaterialTheme.typography.bodySmall,
                        color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    linkedParentsList.forEach { parent ->
                        LinkedParentRow(
                            parent = parent,
                            onUnlink = { parentToUnlink = parent }
                        )
                    }
                }

Spacer(Modifier.height(8.dp))
}


if (profile.isParent) {
                if (roleChangeRequests.isNotEmpty() || accountDeletionRequests.isNotEmpty()) {
                    if (roleChangeRequests.isNotEmpty()) {
                        SectionLabel(AppStrings.get("settings.role.request_title", lang))
                        roleChangeRequests.forEach { req ->
                            RoleChangeRequestCard(
                                request = req,
                                onApprove = { syncViewModel.approveRoleChange(req.uid) },
                                onDeny = { syncViewModel.denyRoleChange(req.uid) }
                            )
                        }
                    }
                    if (accountDeletionRequests.isNotEmpty()) {
                        SectionLabel(AppStrings.get("settings.account.delete_title", lang))
                        accountDeletionRequests.forEach { req ->
                            AccountDeletionRequestCard(
                                request = req,
                                onApprove = { syncViewModel.approveAccountDeletion(req.uid) },
                                onDeny = { syncViewModel.denyAccountDeletion(req.uid) }
                            )
                        }
                    }
                    Divider(Modifier.padding(vertical = 8.dp))
                }

                SectionLabel(AppStrings.get("settings.my_children", lang))

                OutlinedButton(
                    onClick  = { showLinkDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled  = isFirebase
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(AppStrings.get("settings.add_child", lang))
                }

                if (linkedChildren.isEmpty()) {
                    Text(
                        text  = AppStrings.get("settings.no_children", lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    linkedChildren.forEach { child ->
                        LinkedChildRow(
                            child    = child,
                            onUnlink = { childToUnlink = child }
                        )
                    }
                }
            }

            if (profile.isParent) {
                Divider()
                SectionLabel(AppStrings.get("settings.managed_persons", lang))

                Text(
                    text  = AppStrings.get("settings.managed_persons_desc", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f),
                    modifier = Modifier.padding(bottom = 4.dp)
                )

                OutlinedButton(
                    onClick  = { showAddDependentDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled  = isFirebase
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(AppStrings.get("settings.add_person", lang))
                }

                if (dependents.isEmpty()) {
                    Text(
                        text  = AppStrings.get("settings.no_managed", lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    dependents.forEach { dep ->
                        DependentPersonRow(
                            dependent = dep,
                            onEdit    = { editingDependent = dep },
                            onDelete  = { syncViewModel.deleteDependent(dep.id) }
                        )
                    }
                }
            }

            lastError?.let { err ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors   = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Row(
                        modifier              = Modifier.padding(12.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text     = err,
                            style    = MaterialTheme.typography.bodySmall,
                            color    = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { syncViewModel.clearLastError() }) {
                            Text(AppStrings.get("action.ok", lang))
                        }
                    }
                }
            }

            Divider()
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { uriHandler.openUri("https://ohuseire.ee/oie") }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text  = AppStrings.get("settings.attribution", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(8.dp))
        }
        }
    }
}

@Composable
private fun RoleChangeRequestCard(
    request: ee.nano.sync.RoleChangeRequest,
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
                    text = AppStrings.get("settings.role.request_body", lang).replace("{name}", request.nickname),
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
private fun AccountDeletionRequestCard(
    request: ee.nano.sync.AccountDeletionRequest,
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
                    text = AppStrings.get("notif.delete_request_body", lang).replace("{name}", request.nickname),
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
private fun PairingCodeCard(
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

@Composable
private fun LinkedParentRow(
    parent: LinkedParent,
    onUnlink: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(parent.avatar, fontSize = 28.sp)
            Column {
                Text(
                    text  = parent.nickname,
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text  = AppStrings.get("settings.linked_parent_label", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f)
                )
            }
        }
        IconButton(onClick = onUnlink) {
            Icon(
                Icons.Default.Delete,
                contentDescription = AppStrings.get("settings.remove", lang),
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun LinkedChildRow(
    child:    LinkedChild,
    onUnlink: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment    = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(child.avatar, fontSize = 28.sp)
            Column {
                Text(
                    text  = child.nickname,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (child.isInactive) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface
                )
                if (child.isInactive) {
                    Text(
                        text = AppStrings.get("settings.account.inactive_status", lang),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
        IconButton(onClick = onUnlink) {
            Icon(
                Icons.Default.Delete,
                contentDescription = AppStrings.get("settings.remove", lang),
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun DependentPersonRow(
    dependent: DependentPerson,
    onEdit:     () -> Unit,
    onDelete:  () -> Unit
) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(dependent.avatar, fontSize = 28.sp)
            Column {
                Text(
                    text  = dependent.nickname,
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text  = AppStrings.get("settings.managed_person_label", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f)
                )
            }
        }
        Row {
            IconButton(onClick = onEdit) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = AppStrings.get("action.edit", lang),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = AppStrings.get("settings.remove", lang),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Pairing code", text))
}
