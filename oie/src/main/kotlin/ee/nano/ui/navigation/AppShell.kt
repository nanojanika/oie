package ee.nano.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koin.androidx.compose.koinViewModel
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.NavSection
import ee.nano.domain.model.UserProfile
import ee.nano.data.local.UserProfileStore
import ee.nano.sync.SyncViewModel
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.analysis.CorrelationViewModel
import ee.nano.ui.analysis.CorrelationSectionContent
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.UndoBar
import ee.nano.ui.common.UndoController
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

    val selectedContext by syncVm.selectedContext.collectAsState()

    LaunchedEffect(selectedContext.station) {
        forecastVm.setLastMeasuredDate(null)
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
                val accepted = syncVm.setLastMeasuredDate(lastDate, state.station)
                if (accepted) {
                    forecastVm.setLastMeasuredDate(lastDate)
                }
            }
        }
    }

    val context      = LocalContext.current
    val profileStore = remember { UserProfileStore(context) }
    val profile      by syncVm.profile.collectAsState()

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

    val undoScope = rememberCoroutineScope()
    val undoController = remember { UndoController(undoScope) }

    CompositionLocalProvider(
        LocalAppLanguage provides currentLanguage,
        LocalUndoController provides undoController
    ) {
        val lang = LocalAppLanguage.current

        val systemMessages by syncVm.systemMessages.collectAsState()
        systemMessages.firstOrNull()?.let { sysMsg ->
            val msgTitle: String = when (sysMsg.type) {
                "removal" -> ee.nano.util.AppStrings.get("settings.account.parent_removed_title", lang)
                "delete_approved" -> ee.nano.util.AppStrings.get("settings.account.delete_approved_title", lang)
                else -> ""
            }
            val msgBody: String = when (sysMsg.type) {
                "removal" -> ee.nano.util.AppStrings.get("settings.account.parent_removed_body", lang)
                "delete_approved" -> ee.nano.util.AppStrings.get("settings.account.delete_approved_body", lang)
                else -> ""
            }

            if (msgTitle.isNotEmpty()) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { syncVm.deleteMessage(sysMsg.id) },
                    title = { Text(msgTitle) },
                    text = { Text(msgBody) },
                    confirmButton = {
                        androidx.compose.material3.Button(onClick = { syncVm.deleteMessage(sysMsg.id) }) {
                            Text(ee.nano.util.AppStrings.get("action.ok", lang))
                        }
                    }
                )
            } else {
                syncVm.deleteMessage(sysMsg.id)
            }
        }

        if (showEditProfile) {
            BackHandler { showEditProfile = false }
            val currentProfile = profileStore.get()
            val setupComplete  = currentProfile.nickname.isNotBlank()
            val roleChangePending by syncVm.roleChangePending.collectAsState()
            val hasLinkedParents by syncVm.hasLinkedParents.collectAsState()
            val hasOwnRemoteData by syncVm.hasOwnRemoteData.collectAsState()

            SetupScreen(
                existingProfile = if (setupComplete) currentProfile else null,
                onCancel        = if (setupComplete) { { showEditProfile = false } } else null,
                roleChangePending = roleChangePending,
                onRequestRoleChange = { syncVm.requestRoleChange() },
                onDeleteAccount = {
                    if (syncVm.deleteAccount()) {
                        showEditProfile = false
                    }
                },
                onRequestAccountDeletion = { syncVm.requestAccountDeletion() },
                hasLinkedParents = hasLinkedParents,
                hasOwnRemoteData = hasOwnRemoteData
            ) { updated ->
                syncVm.saveProfile(updated)
                showEditProfile = false
            }
        } else {
            Scaffold(
            bottomBar = {
                if (!isTabletLandscape) {
                    NavigationBar(modifier = if (isLandscape) Modifier.height(40.dp) else Modifier.height(104.dp)) {
                        NavSection.values().forEach { section ->
                            val selected = section == activeSection
                            NavigationBarItem(
                                selected = selected,
                                onClick  = { activeSectionName = section.name },
                                icon     = {
                                    Icon(
                                        imageVector        = if (selected) section.filledIcon else section.outlinedIcon,
                                        contentDescription = section.label(lang)
                                    )
                                },
                                label = if (!isLandscape) {
                                    {
                                        Text(
                                            text = section.bottomNavLabel(lang),
                                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                lineHeight = 13.sp
                                            ),
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Clip
                                        )
                                    }
                                } else null
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Row(
                modifier = Modifier.fillMaxSize()
            ) {
                if (isTabletLandscape) {
                    NavigationRail(modifier = Modifier.width(104.dp)) {
                        Spacer(Modifier.weight(1f))
                        NavSection.values().forEach { section ->
                            val selected = section == activeSection
                            NavigationRailItem(
                                modifier = Modifier.heightIn(min = 64.dp),
                                selected = selected,
                                onClick  = { activeSectionName = section.name },
                                icon     = {
                                    Icon(
                                        imageVector        = if (selected) section.filledIcon else section.outlinedIcon,
                                        contentDescription = section.label(lang)
                                    )
                                },
                                label = {
                                    Text(
                                        text = section.bottomNavLabel(lang),
                                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            lineHeight = 13.sp
                                        ),
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip
                                    )
                                }
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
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

private fun NavSection.bottomNavLabel(lang: AppLanguage): String =
    if (this == NavSection.OIE_FORECAST && lang == AppLanguage.ET) {
        "Prognoos"
    } else {
        label(lang)
    }
