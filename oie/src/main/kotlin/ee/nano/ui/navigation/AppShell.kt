package ee.nano.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.NavSection
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.sync.SyncViewModel
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.analysis.CorrelationViewModel
import ee.nano.ui.analysis.CorrelationSectionContent
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.UndoBar
import ee.nano.ui.common.rememberAppUndoController
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.diary.CalendarSectionContent
import ee.nano.ui.diary.CalendarViewModel
import ee.nano.ui.forecast.OieForecastSectionContent
import ee.nano.ui.forecast.OieForecastViewModel
import ee.nano.ui.oie.OieSectionContent
import ee.nano.ui.oie.OieUiState
import ee.nano.ui.oie.OieViewModel
import ee.nano.ui.settings.SettingsSectionContent
import ee.nano.ui.settings.SetupScreen
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppShell(
    forceOieTab: Boolean = false,
    gotoDiaryMed: Boolean = false,
    initialTargetUid: String? = null,
    reminderEntryId: Long = -1L
) {
    val oieVm:       OieViewModel         = koinViewModel()
    val forecastVm:     OieForecastViewModel = koinViewModel()
    val calendarVm:     CalendarViewModel       = koinViewModel()
    val analysisDataVm: AnalysisDataViewModel   = koinViewModel()
    val correlationVm:  CorrelationViewModel    = koinViewModel()
    val syncVm:         SyncViewModel           = koinViewModel()

    val selectedContext by syncVm.selectedContext.collectAsStateWithLifecycle()

    LaunchedEffect(selectedContext.station) {
        oieVm.setStation(selectedContext.station)
    }

    LaunchedEffect(Unit) {
        syncVm.monitoredSymptomIds.collect { ids ->
            oieVm.setMonitoredSymptomIds(ids)
            analysisDataVm.updateMonitoredSymptomIds(ids)
        }
    }

    LaunchedEffect(Unit) {
        oieVm.uiState.collect { state ->
            if (state is OieUiState.Success) {
                val lastDate = state.lastMeasuredDate
                syncVm.setLastMeasuredDate(lastDate, state.station)
                forecastVm.setLastMeasuredDate(lastDate, state.station)
            }
        }
    }

    val context      = LocalContext.current
    val profileStore = koinInject<IUserProfileRepository>()
    val profile      by syncVm.profile.collectAsStateWithLifecycle()

    var currentLanguage by remember { mutableStateOf(profileStore.getLanguage()) }

    val (initialSectionName, initialSubTabName) = remember {
        if (forceOieTab) {
            NavSection.OIE.name to DiarySubTab.SYMPTOM.name
        } else {
            when (profile.resolvedDefaultTab) {
                UserProfile.DEFAULT_TAB_ALLERGY -> NavSection.DIARY.name  to DiarySubTab.ALLERGY.name
                UserProfile.DEFAULT_TAB_OIE  -> NavSection.OIE.name to DiarySubTab.SYMPTOM.name
                else                            -> NavSection.DIARY.name  to DiarySubTab.SYMPTOM.name
            }
        }
    }

    var activeSectionName by rememberSaveable { mutableStateOf(initialSectionName) }
    var diarySubTabName   by rememberSaveable { mutableStateOf(initialSubTabName) }
    var showEditProfile   by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(gotoDiaryMed, initialTargetUid, reminderEntryId) {
        if (gotoDiaryMed) {
            activeSectionName = NavSection.DIARY.name
            diarySubTabName = DiarySubTab.MEDICATION.name
            syncVm.selectExclusivePerson(initialTargetUid)
        }
    }

    val activeSection = NavSection.valueOf(activeSectionName)
    val diarySubTab   = DiarySubTab.valueOf(diarySubTabName)
    val isLandscape      = rememberIsLandscape()
    val isActualTablet   = rememberIsActualTablet()
    val isTabletLandscape = isLandscape && isActualTablet

    val undoController = rememberAppUndoController()
    val shellScope = rememberCoroutineScope()

    CompositionLocalProvider(
        LocalAppLanguage provides currentLanguage,
        LocalUndoController provides undoController
    ) {
        val lang = LocalAppLanguage.current

        val systemMessages by syncVm.systemMessages.collectAsStateWithLifecycle()
        systemMessages.firstOrNull { it.type in ee.nano.sync.DIALOG_MESSAGE_TYPES }?.let { sysMsg ->
            val (titleKey, bodyKey) = when (sysMsg.type) {
                "removal" -> "settings.account.parent_removed_title" to "settings.account.parent_removed_body"
                "delete_approved" -> "settings.account.delete_approved_title" to "settings.account.delete_approved_body"
                else -> "settings.role.denied_title" to "settings.role.denied_body"
            }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { syncVm.deleteMessage(sysMsg.id) },
                title = { Text(ee.nano.util.AppStrings.get(titleKey, lang)) },
                text = { Text(ee.nano.util.AppStrings.get(bodyKey, lang)) },
                confirmButton = {
                    androidx.compose.material3.Button(onClick = { syncVm.deleteMessage(sysMsg.id) }) {
                        Text(ee.nano.util.AppStrings.get("action.ok", lang))
                    }
                }
            )
        }

        if (showEditProfile) {
            BackHandler { showEditProfile = false }
            val currentProfile = profileStore.get()
            val setupComplete  = currentProfile.nickname.isNotBlank()
            val roleChangePending by syncVm.roleChangePending.collectAsStateWithLifecycle()
            val hasLinkedParents by syncVm.hasLinkedParents.collectAsStateWithLifecycle()
            val linkedParentsLoaded by syncVm.linkedParentsLoaded.collectAsStateWithLifecycle()
            val hasOwnRemoteData by syncVm.hasOwnRemoteData.collectAsStateWithLifecycle()
            val accountDeletionInProgress by syncVm.accountDeletionInProgress.collectAsStateWithLifecycle()

            SetupScreen(
                existingProfile = if (setupComplete) currentProfile else null,
                onCancel        = if (setupComplete) { { showEditProfile = false } } else null,
                roleChangePending = roleChangePending,
                onRequestRoleChange = { syncVm.requestRoleChange() },
                onDeleteAccount = {
                    shellScope.launch {
                        if (syncVm.deleteAccount()) showEditProfile = false
                    }
                },
                accountDeletionInProgress = accountDeletionInProgress,
                onRequestAccountDeletion = { syncVm.requestAccountDeletion() },
                hasLinkedParents = hasLinkedParents,
                linkedParentsLoaded = linkedParentsLoaded,
                hasOwnRemoteData = hasOwnRemoteData
            ) { updated ->
                syncVm.saveProfile(updated)
                showEditProfile = false
            }
        } else {
            Scaffold(
            contentWindowInsets = shellContentInsets(),
            bottomBar = {
                if (!isTabletLandscape) {
                    AppBottomBar(
                        activeSection = activeSection,
                        isLandscape   = isLandscape,
                        onSelect      = { activeSectionName = it.name }
                    )
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().shellContentPadding(innerPadding)) {
            Row(
                modifier = Modifier.fillMaxSize()
            ) {
                if (isTabletLandscape) {
                    AppNavigationRail(
                        activeSection = activeSection,
                        onSelect      = { activeSectionName = it.name }
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    SectionContent(
                        activeSection       = activeSection,
                        diarySubTab         = diarySubTab,
                        oieVm            = oieVm,
                        forecastVm          = forecastVm,
                        calendarVm          = calendarVm,
                        analysisDataVm      = analysisDataVm,
                        correlationVm       = correlationVm,
                        syncVm              = syncVm,
                        onEditProfile       = { showEditProfile = true },
                        currentLanguage     = currentLanguage,
                        onLanguageChanged   = { newLang ->
                            currentLanguage = newLang
                            profileStore.setLanguage(newLang)
                            ee.nano.notification.NotificationChannels.refresh(context, newLang)
                        },
                        onDefaultTabChanged = { newTab ->
                            val (_, subTab) = when (newTab) {
                                UserProfile.DEFAULT_TAB_ALLERGY -> NavSection.DIARY  to DiarySubTab.ALLERGY
                                UserProfile.DEFAULT_TAB_OIE  -> NavSection.OIE to DiarySubTab.SYMPTOM
                                else                            -> NavSection.DIARY  to DiarySubTab.SYMPTOM
                            }
                            diarySubTabName = subTab.name
                        },
                        onOpenDiary = { activeSectionName = NavSection.DIARY.name }
                    )
                }
            }
            UndoBar()
            }
        }
    }
}
}

@Composable
internal fun shellContentInsets(): WindowInsets =
    WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)

internal fun Modifier.shellContentPadding(innerPadding: PaddingValues): Modifier =
    padding(innerPadding).consumeWindowInsets(innerPadding)

@Composable
private fun SectionContent(
    activeSection:       NavSection,
    diarySubTab:         DiarySubTab,
    oieVm:            OieViewModel,
    forecastVm:          OieForecastViewModel,
    calendarVm:          CalendarViewModel,
    analysisDataVm:      AnalysisDataViewModel,
    correlationVm:       CorrelationViewModel,
    syncVm:              SyncViewModel,
    onEditProfile:       () -> Unit,
    currentLanguage:     AppLanguage,
    onLanguageChanged:   (AppLanguage) -> Unit,
    onDefaultTabChanged: (String) -> Unit,
    onOpenDiary:         () -> Unit
) {
    when (activeSection) {
        NavSection.OIE          -> OieSectionContent(oieVm, syncVm, onLanguageChanged)
        NavSection.OIE_FORECAST -> OieForecastSectionContent(
            viewModel = forecastVm,
            syncViewModel = syncVm,
            onLanguageChanged = onLanguageChanged
        )
        NavSection.DIARY           -> CalendarSectionContent(
            viewModel     = calendarVm,
            syncViewModel = syncVm,
            initialSubTab = diarySubTab,
            onLanguageChanged = onLanguageChanged
        )
        NavSection.ANALYSIS        -> CorrelationSectionContent(syncVm, analysisDataVm, correlationVm, onLanguageChanged, onOpenDiary)
        NavSection.SETTINGS        -> {
            SettingsSectionContent(
                syncViewModel       = syncVm,
                onEditProfile       = onEditProfile,
                onLanguageChanged   = onLanguageChanged,
                onDefaultTabChanged = onDefaultTabChanged
            )
        }
    }
}
