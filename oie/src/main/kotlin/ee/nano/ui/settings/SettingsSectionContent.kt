package ee.nano.ui.settings

import ee.nano.domain.model.AVATAR_OPTIONS
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.AdaptiveTopBar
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSectionContent(
    syncViewModel:       SyncViewModel,
    onEditProfile:       () -> Unit,
    onLanguageChanged:   ((AppLanguage) -> Unit)? = null,
    onDefaultTabChanged: ((String) -> Unit)? = null
) {
    val profileStore   = koinInject<IUserProfileRepository>()
    val lang           = LocalAppLanguage.current
    val uriHandler     = LocalUriHandler.current
    val profile        by syncViewModel.profile.collectAsState()
    val isFirebase     by syncViewModel.isFirebaseAvailable.collectAsState()
    val lastError      by syncViewModel.lastError.collectAsState()

    val isLandscape    = rememberIsLandscape()
    val isActualTablet = rememberIsActualTablet()

    var currentDefaultTab by remember { mutableStateOf(profile.resolvedDefaultTab) }

    val dependentDialogs = rememberDependentDialogState()
    DependentDialogsOf(syncViewModel, dependentDialogs, lang)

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
            SettingsAccountSection(profile, isFirebase, lang, onEditProfile)

            DefaultViewPicker(currentDefaultTab, lang) { tabKey ->
                currentDefaultTab = tabKey
                profileStore.setDefaultTab(tabKey)
                onDefaultTabChanged?.invoke(tabKey)
            }

            LanguagePicker(lang, onLanguageChanged)

            if (profile.isParent) RelationRequestsOf(syncViewModel, lang)

            PairingSectionOf(syncViewModel, profile, isFirebase, lastError, lang)

            if (profile.isParent) DependentsSectionOf(syncViewModel, dependentDialogs, isFirebase, lang)

            SettingsErrorCard(lastError, lang, onDismiss = { syncViewModel.clearLastError() })

            SettingsSourcesSection(lang, onOpen = { uriHandler.openUri(it) })

            Spacer(Modifier.height(8.dp))
        }
        }
    }
}

@Composable
private fun RelationRequestsOf(syncViewModel: SyncViewModel, lang: AppLanguage) {
    val roleChangeRequests by syncViewModel.roleChangeRequests.collectAsState()
    val accountDeletionRequests by syncViewModel.accountDeletionRequests.collectAsState()
    SettingsRelationRequests(
        roleChangeRequests, accountDeletionRequests, lang,
        onApproveRoleChange = { syncViewModel.approveRoleChange(it) },
        onDenyRoleChange = { syncViewModel.denyRoleChange(it) },
        onApproveAccountDeletion = { syncViewModel.approveAccountDeletion(it) },
        onDenyAccountDeletion = { syncViewModel.denyAccountDeletion(it) }
    )
}

@Composable
private fun PairingSectionOf(syncViewModel: SyncViewModel, profile: UserProfile, isFirebase: Boolean, lastError: String?, lang: AppLanguage) {
    val context        = LocalContext.current
    val pairingCode    by syncViewModel.pairingCode.collectAsState()
    val pairingStatus by syncViewModel.pairingStatus.collectAsState()
    val linkedChildren    by syncViewModel.linkedChildren.collectAsState()
    val linkedParentsList by syncViewModel.linkedParentsList.collectAsState()
    SettingsPairingSection(
        profile, pairingCode, pairingStatus, linkedParentsList, linkedChildren, isFirebase, lastError, lang,
        onGenerateCode = { syncViewModel.generatePairingCode() },
        onCopyCode = { copyToClipboard(context, it) },
        previewChildLink = { syncViewModel.previewChildLinkByCode(it) },
        linkChildAndWait = { code, allowExistingUpdate -> syncViewModel.linkChildByCodeAndWait(code, allowExistingUpdate) },
        onClearError = { syncViewModel.clearLastError() },
        hasChildData = { syncViewModel.hasChildData(it) },
        onUnlinkChild = { syncViewModel.unlinkChild(it) }
    )
}

@Composable
private fun DependentDialogsOf(syncViewModel: SyncViewModel, state: DependentDialogState, lang: AppLanguage) {
    val dependents        by syncViewModel.dependents.collectAsState()
    val deletingDependentIds by syncViewModel.deletingDependentIds.collectAsState()
    SettingsDependentDialogs(
        state, dependents, deletingDependentIds, lang,
        onCreateDependent = { nickname, avatar -> syncViewModel.createDependent(nickname, avatar) },
        onUpdateDependent = { id, nickname, avatar -> syncViewModel.updateDependent(id, nickname, avatar) },
        onDeleteDependent = { syncViewModel.deleteDependent(it) }
    )
}

@Composable
private fun DependentsSectionOf(syncViewModel: SyncViewModel, state: DependentDialogState, isFirebase: Boolean, lang: AppLanguage) {
    val dependents        by syncViewModel.dependents.collectAsState()
    val deletingDependentIds by syncViewModel.deletingDependentIds.collectAsState()
    SettingsDependentsSection(state, dependents, deletingDependentIds, isFirebase, lang)
}

@Composable
private fun DefaultViewPicker(currentDefaultTab: String, lang: AppLanguage, onSelect: (String) -> Unit) {
    HorizontalDivider()
    SectionLabel(AppStrings.get("settings.default_view", lang))

    val tabOptions = listOf(
        UserProfile.DEFAULT_TAB_SYMPTOM to AppStrings.get("settings.default_symptom", lang),
        UserProfile.DEFAULT_TAB_ALLERGY to AppStrings.get("settings.default_allergy", lang),
        UserProfile.DEFAULT_TAB_OIE  to AppStrings.get("settings.default_oie", lang)
    )
    Column(
        modifier            = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabOptions.forEach { (tabKey, tabLabel) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = currentDefaultTab == tabKey,
                        role     = Role.RadioButton,
                        onClick  = { onSelect(tabKey) }
                    )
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

    HorizontalDivider()
}

@Composable
private fun LanguagePicker(lang: AppLanguage, onLanguageChanged: ((AppLanguage) -> Unit)?) {
    SectionLabel(AppStrings.get("settings.language", lang))

    val langOptions = listOf(
        Triple(AppLanguage.ET, AppStrings.get("settings.lang.et", lang), AppStrings.get("settings.lang.et_name", lang)),
        Triple(AppLanguage.EN, AppStrings.get("settings.lang.en", lang), AppStrings.get("settings.lang.en_name", lang))
    )
    Column(
        modifier            = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        langOptions.forEach { (langKey, langLabel, langName) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = lang == langKey,
                        role     = Role.RadioButton,
                        onClick  = { onLanguageChanged?.invoke(langKey) }
                    )
                    .semantics { contentDescription = langName }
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

    HorizontalDivider()
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Pairing code", text))
}

internal fun avatarOptionBorderColor(selected: Boolean, scheme: ColorScheme): Color =
    if (selected) scheme.primary else scheme.outline

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DependentAvatarPicker(selected: String, onSelect: (String) -> Unit) {
    FlowRow(modifier = Modifier.fillMaxWidth().selectableGroup()) {
        AVATAR_OPTIONS.forEach { emoji ->
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .testTag("avatar-option-$emoji")
                    .clip(CircleShape)
                    .background(
                        if (emoji == selected)
                            MaterialTheme.colorScheme.primaryContainer
                        else
                            MaterialTheme.colorScheme.surfaceVariant
                    )
                    .border(2.dp, avatarOptionBorderColor(emoji == selected, MaterialTheme.colorScheme), CircleShape)
                    .selectable(
                        selected = emoji == selected,
                        role     = Role.RadioButton,
                        onClick  = { onSelect(emoji) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(emoji, fontSize = 20.sp)
            }
        }
    }
}
