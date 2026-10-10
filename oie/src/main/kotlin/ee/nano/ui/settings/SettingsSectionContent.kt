package ee.nano.ui.settings

import ee.nano.domain.model.AVATAR_OPTIONS
import ee.nano.domain.model.UserProfile
import ee.nano.domain.enum.ThemeMode
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.rememberIsCompactHeight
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.Spacing

@Composable
fun SettingsRoute(
    viewModel:           SettingsViewModel,
    themeMode:           ThemeMode,
    onThemeModeChanged:  (ThemeMode) -> Unit,
    onEditProfile:       () -> Unit,
    onDefaultTabChanged: (String) -> Unit,
    onLanguageChanged:   ((AppLanguage) -> Unit)? = null
) {
    val uiState by remember(viewModel) { viewModel.refreshUiState() }.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.refreshUiState()
        onStopOrDispose { }
    }

    SettingsScreen(
        state = uiState.copy(themeMode = themeMode),
        linkCalls = viewModel.childLinkCalls,
        hasLanguagePicker = onLanguageChanged != null
    ) { event ->
        when (event) {
            SettingsEvent.EditProfile -> onEditProfile()
            is SettingsEvent.DefaultTabChanged -> onDefaultTabChanged(event.tab)
            is SettingsEvent.ThemeModeChanged -> onThemeModeChanged(event.mode)
            is SettingsEvent.LanguageChanged -> onLanguageChanged?.invoke(event.language)
            else -> viewModel.onEvent(event)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state:             SettingsScreenState,
    linkCalls:         ChildLinkCalls,
    modifier:          Modifier = Modifier,
    hasLanguagePicker: Boolean = true,
    onEvent:           (SettingsEvent) -> Unit
) {
    val lang           = LocalAppLanguage.current
    val uriHandler     = LocalUriHandler.current
    val profile        = state.profile
    val isFirebase     = state.isFirebaseAvailable
    val compactHeight  = rememberIsCompactHeight()
    val onLanguageChanged: ((AppLanguage) -> Unit)? =
        if (hasLanguagePicker) { language -> onEvent(SettingsEvent.LanguageChanged(language)) } else null

    val dependentDialogs = rememberDependentDialogState()
    SettingsDependentDialogs(
        dependentDialogs, state.dependents, state.deletingDependentIds, lang,
        onCreateDependent = { nickname, avatar -> onEvent(SettingsEvent.CreateDependent(nickname, avatar)) },
        onUpdateDependent = { id, nickname, avatar -> onEvent(SettingsEvent.UpdateDependent(id, nickname, avatar)) },
        onDeleteDependent = { onEvent(SettingsEvent.DeleteDependent(it)) }
    )

    Column(modifier = modifier.fillMaxSize()) {

        AdaptiveTopBar(
            title = AppStrings.get("settings.title", lang),
            compactHeight = compactHeight,
            onLanguageChanged = onLanguageChanged
        )

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg)
        ) {
            SettingsAccountSection(profile, isFirebase, lang) { onEvent(SettingsEvent.EditProfile) }

            DefaultViewPicker(profile.resolvedDefaultTab, lang) { onEvent(SettingsEvent.DefaultTabChanged(it)) }

            ThemePicker(state.themeMode, lang) { onEvent(SettingsEvent.ThemeModeChanged(it)) }

            LanguagePicker(lang, onLanguageChanged)

            SettingsPeopleSections(state, linkCalls, dependentDialogs, lang, onEvent)

            SettingsErrorCard(state.lastError, lang, onDismiss = { onEvent(SettingsEvent.ClearLastError) })

            SettingsSourcesSection(lang, onOpen = { uriHandler.openUri(it) })

            Spacer(Modifier.height(Spacing.sm))
        }
        }
    }
}

@Composable
private fun SettingsPeopleSections(
    state: SettingsScreenState,
    linkCalls: ChildLinkCalls,
    dependentDialogs: DependentDialogState,
    lang: AppLanguage,
    onEvent: (SettingsEvent) -> Unit
) {
    val context = LocalContext.current
    val profile = state.profile
    val isFirebase = state.isFirebaseAvailable
    if (profile.isParent) {
        SettingsRelationRequests(
            state.roleChangeRequests, state.accountDeletionRequests, lang,
            onApproveRoleChange = { onEvent(SettingsEvent.ApproveRoleChange(it)) },
            onDenyRoleChange = { onEvent(SettingsEvent.DenyRoleChange(it)) },
            onApproveAccountDeletion = { onEvent(SettingsEvent.ApproveAccountDeletion(it)) },
            onDenyAccountDeletion = { onEvent(SettingsEvent.DenyAccountDeletion(it)) }
        )
    }

    SettingsPairingSection(
        profile, state.pairingCode, state.pairingStatus, state.linkedParents, state.linkedChildren,
        isFirebase, state.lastError, lang,
        onGenerateCode = { onEvent(SettingsEvent.GeneratePairingCode) },
        onCopyCode = { copyToClipboard(context, it) },
        previewChildLink = linkCalls.preview,
        linkChildAndWait = linkCalls.linkAndWait,
        onClearError = { onEvent(SettingsEvent.ClearLastError) },
        hasChildData = { it in state.childrenWithData },
        onUnlinkChild = { onEvent(SettingsEvent.UnlinkChild(it)) }
    )

    if (profile.isParent) {
        SettingsDependentsSection(dependentDialogs, state.dependents, state.deletingDependentIds, isFirebase, lang)
    }
}

@Composable
private fun DefaultViewPicker(currentDefaultTab: String, lang: AppLanguage, onSelect: (String) -> Unit) {
    HorizontalDivider()
    SectionLabel(AppStrings.get("settings.default_view", lang))
    RadioOptions(
        options = listOf(
            UserProfile.DEFAULT_TAB_SYMPTOM to AppStrings.get("settings.default_symptom", lang),
            UserProfile.DEFAULT_TAB_ALLERGY to AppStrings.get("settings.default_allergy", lang),
            UserProfile.DEFAULT_TAB_OIE  to AppStrings.get("settings.default_oie", lang)
        ),
        selected = currentDefaultTab,
        onSelect = onSelect
    )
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
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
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
                    .padding(vertical = Spacing.xs),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md)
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
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = EmojiSize.AvatarSmall,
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
internal fun DependentAvatarPicker(selected: String, modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    FlowRow(modifier = modifier.fillMaxWidth().selectableGroup()) {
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
                Text(emoji, fontSize = EmojiSize.Control)
            }
        }
    }
}
