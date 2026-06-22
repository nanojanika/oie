package ee.nano.ui.settings

import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.AVATAR_OPTIONS
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.UserProfile
import ee.nano.sync.AuthViewModel
import ee.nano.sync.ChildLinkPreview
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.SymptomMarkX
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

internal const val GOOGLE_WEB_CLIENT_ID =
    "000000000000-xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx.apps.googleusercontent.com"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSectionContent(
    syncViewModel:       SyncViewModel,
    authViewModel:       AuthViewModel? = null,
    onEditProfile:       () -> Unit,
    onLanguageChanged:   ((AppLanguage) -> Unit)? = null,
    onDefaultTabChanged: ((String) -> Unit)? = null,
    allSymptoms:         List<SymptomRecord> = emptyList()
) {
    val context        = LocalContext.current
    val profileStore   = remember { UserProfileStore(context) }
    val lang           = LocalAppLanguage.current
    val uriHandler     = LocalUriHandler.current
    val profile        by syncViewModel.activeProfile.collectAsState()
    val isGuestSession by syncViewModel.isGuestSession.collectAsState()
    val pairingCode    by syncViewModel.pairingCode.collectAsState()
    val linkedChildren    by syncViewModel.linkedChildren.collectAsState()
    val linkedParentsList by syncViewModel.linkedParentsList.collectAsState()
    val dependents        by syncViewModel.dependents.collectAsState()
    val isFirebase     by syncViewModel.isFirebaseAvailable.collectAsState()
    val lastError      by syncViewModel.lastError.collectAsState()
    val authState = authViewModel?.authState?.collectAsState()?.value
    val coroutineScope = rememberCoroutineScope()

    var currentDefaultTab by remember { mutableStateOf(profile.resolvedDefaultTab) }
    val monitoredSymptomId by syncViewModel.monitoredSymptomId.collectAsState()

    var showLinkDialog    by remember { mutableStateOf(false) }
    var linkCodeInput     by remember { mutableStateOf("") }
    var linkingInProgress by remember { mutableStateOf(false) }
    var pendingExistingChildLink by remember { mutableStateOf<ChildLinkPreview?>(null) }
    var showGuestSignOutDialog by remember { mutableStateOf(false) }

    var showAddDependentDialog by remember { mutableStateOf(false) }
    var depNicknameInput       by remember { mutableStateOf("") }
    var depAvatarInput         by remember { mutableStateOf(AVATAR_OPTIONS.first()) }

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

    if (showGuestSignOutDialog && authViewModel != null) {
        AlertDialog(
            onDismissRequest = { showGuestSignOutDialog = false },
            title = { Text(AppStrings.get("settings.guest_logout_title", lang)) },
            text  = { Text(AppStrings.get("settings.guest_logout_body", lang)) },
            confirmButton = {
                Button(
                    onClick = {
                        showGuestSignOutDialog = false
                        authViewModel.clearGoogleCredentials(context)
                        syncViewModel.signOut()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(AppStrings.get("settings.guest_logout_confirm", lang))
                }
            },
            dismissButton = {
                TextButton(onClick = { showGuestSignOutDialog = false }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {

        TopAppBar(
            title = {
                Text(
                    text       = AppStrings.get("settings.title", lang),
                    style      = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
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
                            if (isGuestSession) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text  = AppStrings.get("settings.guest_session", lang),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.60f)
                                )
                            }
                        }
                        if (!isGuestSession) {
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
            }

            if (isGuestSession) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape    = MaterialTheme.shapes.medium,
                    colors   = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(profile.avatar, fontSize = 28.sp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text       = profile.nickname.ifBlank { AppStrings.get("settings.google_account", lang) },
                                style      = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color      = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text  = AppStrings.get("settings.guest_active_desc", lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.75f)
                            )
                        }
                        OutlinedButton(
                            onClick = { showGuestSignOutDialog = true },
                            colors  = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text(AppStrings.get("settings.sign_out", lang))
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
            SectionLabel(AppStrings.get("settings.language", lang))
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(AppLanguage.ET, AppLanguage.EN).forEach { langOption ->
                    val label = AppStrings.get(
                        if (langOption == AppLanguage.ET) "settings.lang.et" else "settings.lang.en",
                        lang
                    )
                    androidx.compose.material3.FilterChip(
                        selected = lang == langOption,
                        onClick  = {
                            profileStore.setLanguage(langOption)
                            onLanguageChanged?.invoke(langOption)
                        },
                        label = { Text(label) },
                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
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
                            onUnlink = { syncViewModel.unlinkParent(parent.uid) }
                        )
                    }
                }
            }

            if (profile.isChild) {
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
                                    if (tabKey != UserProfile.DEFAULT_TAB_ALLERGY) {
                                        syncViewModel.setMonitoredSymptom(null)
                                    }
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

                    if (currentDefaultTab == UserProfile.DEFAULT_TAB_ALLERGY && allSymptoms.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text  = AppStrings.get("settings.allergy_symptom_prompt", lang),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f)
                        )
                        Spacer(Modifier.height(4.dp))
                        val isWellbeingSelected = monitoredSymptomId == null
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { syncViewModel.setMonitoredSymptom(null) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment     = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector        = if (isWellbeingSelected)
                                    Icons.Default.RadioButtonChecked
                                else
                                    Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                tint               = if (isWellbeingSelected)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.40f),
                                modifier           = Modifier.size(18.dp)
                            )
                            SymptomMarkX()
                            Text(
                                text  = AppStrings.get("oie.wellbeing_default", lang),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isWellbeingSelected)
                                    MaterialTheme.colorScheme.onSurface
                                else
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                            )
                        }
                        allSymptoms.forEach { symptom ->
                            val isSelected = symptom.id == monitoredSymptomId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { syncViewModel.setMonitoredSymptom(symptom.id) }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment     = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector        = if (isSelected)
                                        Icons.Default.RadioButtonChecked
                                    else
                                        Icons.Default.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint               = if (isSelected)
                                        MaterialTheme.colorScheme.primary
                                    else
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.40f),
                                    modifier           = Modifier.size(18.dp)
                                )
                                Text(
                                    text  = "${symptom.icon} ${AppStrings.translateSymptomName(symptom.nameEt, lang)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected)
                                        MaterialTheme.colorScheme.onSurface
                                    else
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                                )
                            }
                        }
                        if (monitoredSymptomId != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text     = AppStrings.get("settings.allergy_symptom_info", lang),
                                style    = MaterialTheme.typography.bodySmall,
                                color    = MaterialTheme.colorScheme.primary.copy(alpha = 0.80f),
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }

            if (profile.isParent) {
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
                            onUnlink = { syncViewModel.unlinkChild(child.uid) }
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
                            onDelete  = { syncViewModel.deleteDependent(dep.id) }
                        )
                    }
                }
            }

            if (authViewModel != null) {
                Divider()
                SectionLabel(AppStrings.get("settings.google_account", lang))

                when {
                    authState is AuthViewModel.AuthState.SignedIn &&
                    authState.uid != "offline" -> {
                        Row(
                            modifier              = Modifier.fillMaxWidth(),
                            verticalAlignment     = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text  = authState.displayName ?: AppStrings.get("settings.google_account", lang),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text  = AppStrings.get("settings.signed_in_google", lang),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                )
                            }
                            OutlinedButton(
                                onClick  = {
                                    if (isGuestSession) {
                                        showGuestSignOutDialog = true
                                    } else {
                                        authViewModel.clearGoogleCredentials(context)
                                        authViewModel.unlinkGoogleAccount()
                                    }
                                },
                                colors   = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                )
                            ) { Text(AppStrings.get("settings.sign_out", lang)) }
                        }
                    }
                    authState is AuthViewModel.AuthState.Loading -> {
                        Button(
                            onClick  = {},
                            enabled  = false,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CircularProgressIndicator(
                                modifier    = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color       = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(AppStrings.get("settings.signing_in", lang))
                        }
                    }
                    else -> {
                        if (authState is AuthViewModel.AuthState.Error) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors   = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer
                                )
                            ) {
                                Text(
                                    text     = (authState as AuthViewModel.AuthState.Error).message,
                                    style    = MaterialTheme.typography.bodySmall,
                                    color    = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        Text(
                            text  = AppStrings.get("settings.sign_in_google_desc", lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick  = { authViewModel.linkGoogleAccount(context, GOOGLE_WEB_CLIENT_ID) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled  = isFirebase && authState !is AuthViewModel.AuthState.Loading
                        ) {
                            Text(AppStrings.get("settings.sign_in_google", lang))
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text  = AppStrings.get("settings.sign_in_guest_desc", lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                        )
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(
                            onClick  = { authViewModel.signInWithGoogle(context, GOOGLE_WEB_CLIENT_ID) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled  = isFirebase && authState !is AuthViewModel.AuthState.Loading
                        ) {
                            Text(AppStrings.get("settings.sign_in_guest", lang))
                        }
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
private fun PairingCodeCard(
    code:      String,
    onCopy:    () -> Unit,
    onRefresh: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.medium,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(
            modifier              = Modifier.padding(16.dp),
            horizontalAlignment   = Alignment.CenterHorizontally,
            verticalArrangement   = Arrangement.spacedBy(8.dp)
        ) {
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
            Text(
                text  = child.nickname,
                style = MaterialTheme.typography.bodyLarge
            )
        }
        val lang = LocalAppLanguage.current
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
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Default.Delete,
                contentDescription = AppStrings.get("settings.remove", lang),
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Pairing code", text))
}
