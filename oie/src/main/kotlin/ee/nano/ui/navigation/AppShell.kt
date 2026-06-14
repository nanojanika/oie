package ee.nano.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.data.local.*
import ee.nano.sync.*
import ee.nano.ui.analysis.*
import ee.nano.ui.auth.*
import ee.nano.ui.common.*
import ee.nano.ui.diary.*
import ee.nano.ui.oie.*
import ee.nano.ui.settings.*
import ee.nano.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppShell(forceOieTab: Boolean = false) {
    val oieVm:      OieViewModel         = viewModel()
    val calendarVm:    CalendarViewModel       = viewModel()
    val analysisDataVm: AnalysisDataViewModel  = viewModel()
    val syncVm:        SyncViewModel           = viewModel()
    val authVm:        AuthViewModel           = viewModel()

    val authState      by authVm.authState.collectAsState()
    val isGuestSession by syncVm.isGuestSession.collectAsState()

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
            profileStore.save(updated)
            showEditProfile = false
        }
        return
    }

    CompositionLocalProvider(LocalAppLanguage provides currentLanguage) {
        val lang = LocalAppLanguage.current
        if (isTabletLandscape) {
            Scaffold { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavigationRail {
                        Spacer(Modifier.weight(1f))
                        NavSection.values().forEach { section ->
                            val selected = section == activeSection
                            NavigationRailItem(
                                selected = selected,
                                onClick  = { activeSectionName = section.name },
                                icon     = {
                                    Icon(
                                        imageVector        = if (selected) section.filledIcon else section.outlinedIcon,
                                        contentDescription = section.label(lang)
                                    )
                                },
                                label = { Text(section.label(lang), style = androidx.compose.material3.MaterialTheme.typography.labelSmall) }
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        SectionContent(
                            activeSection       = activeSection,
                            diarySubTab         = diarySubTab,
                            oieVm            = oieVm,
                            calendarVm          = calendarVm,
                            analysisDataVm      = analysisDataVm,
                            syncVm              = syncVm,
                            authVm              = authVm,
                            onEditProfile       = { showEditProfile = true },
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
        } else {
            Scaffold(
                bottomBar = {
                    NavigationBar(modifier = if (isLandscape) Modifier.height(40.dp) else Modifier) {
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
                                label = if (!isLandscape) { { Text(section.label(lang), style = androidx.compose.material3.MaterialTheme.typography.labelSmall) } } else null
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)) {
                    SectionContent(
                        activeSection       = activeSection,
                        diarySubTab         = diarySubTab,
                        oieVm            = oieVm,
                        calendarVm          = calendarVm,
                        analysisDataVm      = analysisDataVm,
                        syncVm              = syncVm,
                        authVm              = authVm,
                        onEditProfile       = { showEditProfile = true },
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
    calendarVm:          CalendarViewModel,
    analysisDataVm:      AnalysisDataViewModel,
    syncVm:              SyncViewModel,
    authVm:              AuthViewModel,
    onEditProfile:       () -> Unit,
    currentLanguage:     AppLanguage,
    onLanguageChanged:   (AppLanguage) -> Unit,
    onDefaultTabChanged: (String) -> Unit
) {
    when (activeSection) {
        NavSection.OIE   -> OieSectionContent(oieVm, syncVm)
        NavSection.DIARY    -> CalendarSectionContent(
            viewModel     = calendarVm,
            syncViewModel = syncVm,
            initialSubTab = diarySubTab
        )
        NavSection.ANALYSIS -> CorrelationSectionContent(syncVm, analysisDataVm)
        NavSection.SETTINGS -> SettingsSectionContent(
            syncViewModel       = syncVm,
            authViewModel       = authVm,
            onEditProfile       = onEditProfile,
            onLanguageChanged   = onLanguageChanged,
            onDefaultTabChanged = onDefaultTabChanged
        )
    }
}
