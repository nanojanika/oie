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
import ee.nano.sync.AuthViewModel
import ee.nano.sync.SyncViewModel
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.analysis.CorrelationSectionContent
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.diary.CalendarSectionContent
import ee.nano.ui.diary.CalendarViewModel
import ee.nano.ui.forecast.OieForecastSectionContent
import ee.nano.ui.forecast.OieForecastViewModel
import ee.nano.ui.oie.OieSectionContent
import ee.nano.ui.oie.OieViewModel
import ee.nano.ui.settings.SettingsSectionContent
import ee.nano.ui.settings.SetupScreen
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppShell(forceOieTab: Boolean = false) {
    val oieVm:       OieViewModel         = koinViewModel()
    val forecastVm:     OieForecastViewModel = koinViewModel()
    val calendarVm:     CalendarViewModel       = koinViewModel()
    val analysisDataVm: AnalysisDataViewModel   = koinViewModel()
    val syncVm:         SyncViewModel           = koinViewModel()
    val authVm:         AuthViewModel           = koinViewModel()

    val authState      by authVm.authState.collectAsState()
    val isGuestSession by authVm.isGuestSession.collectAsState()

    LaunchedEffect(authState) {
        when (val state = authState) {
            is AuthViewModel.AuthState.SignedIn -> {
                if (state.uid != "offline") {
                    if (isGuestSession) {
                        syncVm.onGuestSignInComplete(state.uid)
                    } else {
                        syncVm.onGoogleSignInComplete(state.uid)
                    }
                }
            }
            is AuthViewModel.AuthState.RestoringSession -> {
                syncVm.signOutAndRestoreSession()
                authVm.finalizeSignOut()
            }
            else -> {}
        }
    }

    LaunchedEffect(Unit) {
        syncVm.authSignOutRequest.collect {
            authVm.onSignOutCompleted()
        }
    }

    LaunchedEffect(isGuestSession) {
        oieVm.setGuestMode(isGuestSession)
        calendarVm.setGuestMode(isGuestSession)
        analysisDataVm.setGuestMode(isGuestSession)
    }

    LaunchedEffect(Unit) {
        syncVm.monitoredSymptomId.collect { id ->
            oieVm.setMonitoredSymptom(id)
            analysisDataVm.setMonitoredSymptom(id)
            calendarVm.setMonitoredSymptom(id)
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

    val activeSection = NavSection.valueOf(activeSectionName)
    val diarySubTab   = DiarySubTab.valueOf(diarySubTabName)
    val isLandscape      = rememberIsLandscape()
    val isActualTablet   = rememberIsActualTablet()
    val isTabletLandscape = isLandscape && isActualTablet

    if (showEditProfile) {
        BackHandler { showEditProfile = false }
        val currentProfile = profileStore.get()
        val setupComplete  = currentProfile.nickname.isNotBlank()
        SetupScreen(
            existingProfile = if (setupComplete) currentProfile else null,
            onCancel        = if (setupComplete) { { showEditProfile = false } } else null
        ) { updated ->
            syncVm.saveProfile(updated)
            showEditProfile = false
        }
        return
    }

    CompositionLocalProvider(LocalAppLanguage provides currentLanguage) {
        val lang = LocalAppLanguage.current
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
                                            maxLines = if (section == NavSection.OIE_FORECAST && lang == AppLanguage.ET) 2 else 1,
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
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isTabletLandscape) {
                    NavigationRail(modifier = Modifier.width(104.dp)) {
                        Spacer(Modifier.weight(1f))
                        NavSection.values().forEach { section ->
                            val selected = section == activeSection
                            NavigationRailItem(
                                modifier = Modifier.heightIn(min = if (section == NavSection.OIE_FORECAST) 72.dp else 64.dp),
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
                                        maxLines = if (section == NavSection.OIE_FORECAST) 2 else 1,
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
                        syncVm              = syncVm,
                        authVm              = authVm,
                        onEditProfile       = { showEditProfile = true },
                        onOpenOieSection = { activeSectionName = NavSection.OIE.name },
                        currentLanguage     = currentLanguage,
                        onLanguageChanged   = { newLang ->
                            currentLanguage = newLang
                            profileStore.setLanguage(newLang)
                        },
                        onDefaultTabChanged = { newTab ->
                            val (_, subTab) = when (newTab) {
                                UserProfile.DEFAULT_TAB_ALLERGY -> NavSection.DIARY  to DiarySubTab.ALLERGY
                                UserProfile.DEFAULT_TAB_OIE  -> NavSection.OIE to DiarySubTab.SYMPTOM
                                else                            -> NavSection.DIARY  to DiarySubTab.SYMPTOM
                            }
                            diarySubTabName = subTab.name
                        }
                    )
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
    syncVm:              SyncViewModel,
    authVm:              AuthViewModel,
    onEditProfile:       () -> Unit,
    onOpenOieSection: () -> Unit,
    currentLanguage:     AppLanguage,
    onLanguageChanged:   (AppLanguage) -> Unit,
    onDefaultTabChanged: (String) -> Unit
) {
    when (activeSection) {
        NavSection.OIE          -> OieSectionContent(oieVm, syncVm)
        NavSection.OIE_FORECAST -> OieForecastSectionContent(
            viewModel = forecastVm,
            onOpenMeasuredOie = onOpenOieSection
        )
        NavSection.DIARY           -> CalendarSectionContent(
            viewModel     = calendarVm,
            syncViewModel = syncVm,
            initialSubTab = diarySubTab
        )
        NavSection.ANALYSIS        -> CorrelationSectionContent(syncVm, analysisDataVm)
        NavSection.SETTINGS        -> {
            val allSymptoms by calendarVm.allSymptoms.collectAsState()
            SettingsSectionContent(
                syncViewModel       = syncVm,
                authViewModel       = authVm,
                onEditProfile       = onEditProfile,
                onLanguageChanged   = onLanguageChanged,
                onDefaultTabChanged = onDefaultTabChanged,
                allSymptoms         = allSymptoms
            )
        }
    }
}

private fun NavSection.bottomNavLabel(lang: AppLanguage): String =
    if (this == NavSection.OIE_FORECAST && lang == AppLanguage.ET) {
        label(lang).replace(" ", "\n")
    } else {
        label(lang)
    }
