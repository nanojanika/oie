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
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.NavSection
import ee.nano.domain.model.UserProfile
import ee.nano.domain.enum.ThemeMode
import ee.nano.sync.SyncViewModel
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.analysis.CorrelationViewModel
import ee.nano.ui.analysis.CorrelationSectionContent
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.UndoBar
import ee.nano.ui.common.rememberAppUndoController
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.common.rememberWindowSizeClass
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
fun AppShell(
    forceOieTab: Boolean = false,
    launchNavigation: LaunchNavigation? = null,
    onLaunchNavigationHandled: (LaunchNavigation) -> Unit = {}
) {
    val oieVm:       OieViewModel         = koinViewModel()
    val forecastVm:     OieForecastViewModel = koinViewModel()
    val calendarVm:     CalendarViewModel       = koinViewModel()
    val analysisDataVm: AnalysisDataViewModel   = koinViewModel()
    val correlationVm:  CorrelationViewModel    = koinViewModel()
    val syncVm:         SyncViewModel           = koinViewModel()
    val appViewModel:   AppViewModel            = koinViewModel()

    val context         = LocalContext.current
    val profile         by appViewModel.profile.collectAsStateWithLifecycle()
    val currentLanguage by appViewModel.language.collectAsStateWithLifecycle()
    val themeMode       by appViewModel.themeMode.collectAsStateWithLifecycle()

    LaunchedEffect(currentLanguage) { ee.nano.notification.NotificationChannels.refresh(context, currentLanguage) }

    val (initialSectionName, initialSubTabName) = remember {
        startSection(forceOieTab, profile.resolvedDefaultTab).name to
            homeDiarySubTab(if (forceOieTab) "" else profile.resolvedDefaultTab).name
    }
    val homeSection = startSection(setupPending = !profile.isSetUp, resolvedDefaultTab = profile.resolvedDefaultTab)

    var activeSectionName by rememberSaveable { mutableStateOf(initialSectionName) }
    var diarySubTabName   by rememberSaveable { mutableStateOf(initialSubTabName) }
    var showEditProfile   by rememberSaveable { mutableStateOf(false) }

    val sectionStates = rememberSaveableStateHolder()
    var sectionGenerations by rememberSaveable { mutableStateOf(IntArray(NavSection.entries.size)) }

    LaunchNavigationEffect(launchNavigation.takeUnless { showEditProfile }, onLaunchNavigationHandled) { request ->
        val target = request.target()
        setOf(NavSection.valueOf(activeSectionName), target.section).forEach { section ->
            sectionStates.removeState(sectionStateKey(section, sectionGenerations))
            sectionGenerations = sectionGenerations.copyOf().also { it[section.ordinal]++ }
        }
        activeSectionName = target.section.name
        target.diarySubTab?.let { diarySubTabName = it.name }
        if (target.selectsPerson) syncVm.selectExclusivePerson(target.personUid)
    }

    val activeSection = NavSection.valueOf(activeSectionName)
    val diarySubTab   = DiarySubTab.valueOf(diarySubTabName)

    val undoController = rememberAppUndoController()
    val shellScope = rememberCoroutineScope()

    ProvideAppWindow {
    CompositionLocalProvider(
        LocalAppLanguage provides currentLanguage,
        LocalUndoController provides undoController
    ) {
        val lang = LocalAppLanguage.current
        val navigation = shellNavigation(rememberWindowSizeClass())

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
            val setupComplete  = profile.isSetUp
            val roleChangePending by syncVm.roleChangePending.collectAsStateWithLifecycle()
            val hasLinkedParents by syncVm.hasLinkedParents.collectAsStateWithLifecycle()
            val linkedParentsLoaded by syncVm.linkedParentsLoaded.collectAsStateWithLifecycle()
            val hasOwnRemoteData by syncVm.hasOwnRemoteData.collectAsStateWithLifecycle()
            val accountDeletionInProgress by syncVm.accountDeletionInProgress.collectAsStateWithLifecycle()
            val ownDataState by syncVm.ownDataState.collectAsStateWithLifecycle()

            SetupScreen(
                existingProfile = if (setupComplete) profile else null,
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
                hasOwnRemoteData = hasOwnRemoteData,
                ownDataState = ownDataState,
                onReloadOwnData = { syncVm.reloadOwnData() }
            ) { updated ->
                syncVm.saveProfile(updated)
                showEditProfile = false
            }
        } else {
            ShellScaffold(
                navigation    = navigation,
                activeSection = activeSection,
                startSection  = homeSection,
                onSelect      = { activeSectionName = it.name },
                sectionKey    = sectionStateKey(activeSection, sectionGenerations),
                sectionStates = sectionStates
            ) {
                SectionContent(
                    activeSection       = activeSection,
                    diarySubTab         = diarySubTab,
                    onDiarySubTabChanged = { diarySubTabName = it.name },
                    oieVm            = oieVm,
                    forecastVm          = forecastVm,
                    calendarVm          = calendarVm,
                    analysisDataVm      = analysisDataVm,
                    correlationVm       = correlationVm,
                    syncVm              = syncVm,
                    onEditProfile       = { showEditProfile = true },
                    onLanguageChanged   = appViewModel::setLanguage,
                    themeMode           = themeMode,
                    onThemeModeChanged  = appViewModel::setThemeMode,
                    onDefaultTabChanged = { newTab ->
                        appViewModel.setDefaultTab(newTab)
                        diarySubTabName = homeDiarySubTab(newTab).name
                    },
                    onOpenDiary = { activeSectionName = NavSection.DIARY.name }
                )
            }
        }
    }
}
}

internal fun startSection(setupPending: Boolean, resolvedDefaultTab: String): NavSection =
    if (setupPending || resolvedDefaultTab == UserProfile.DEFAULT_TAB_OIE) NavSection.OIE else NavSection.DIARY

internal fun sectionStateKey(section: NavSection, generations: IntArray): String =
    "${section.name}#${generations[section.ordinal]}"

internal fun homeDiarySubTab(resolvedDefaultTab: String): DiarySubTab =
    if (resolvedDefaultTab == UserProfile.DEFAULT_TAB_ALLERGY) DiarySubTab.ALLERGY else DiarySubTab.SYMPTOM

@Composable
internal fun ShellScaffold(
    navigation:    ShellNavigation,
    activeSection: NavSection,
    startSection:  NavSection,
    onSelect:      (NavSection) -> Unit,
    sectionKey:    String = activeSection.name,
    sectionStates: SaveableStateHolder = rememberSaveableStateHolder(),
    section:       @Composable () -> Unit
) {
    BackHandler(enabled = activeSection != startSection) { onSelect(startSection) }
    Scaffold(
        contentWindowInsets = shellContentInsets(),
        bottomBar = {
            if (!navigation.rail) {
                AppBottomBar(activeSection = activeSection, iconOnly = navigation.iconOnly, onSelect = onSelect)
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().shellContentPadding(innerPadding)) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (navigation.rail) {
                    AppNavigationRail(activeSection = activeSection, iconOnly = navigation.iconOnly, onSelect = onSelect)
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    sectionStates.SaveableStateProvider(sectionKey) { section() }
                }
            }
            UndoBar()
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
    onDiarySubTabChanged: (DiarySubTab) -> Unit,
    oieVm:            OieViewModel,
    forecastVm:          OieForecastViewModel,
    calendarVm:          CalendarViewModel,
    analysisDataVm:      AnalysisDataViewModel,
    correlationVm:       CorrelationViewModel,
    syncVm:              SyncViewModel,
    onEditProfile:       () -> Unit,
    onLanguageChanged:   (AppLanguage) -> Unit,
    themeMode:           ThemeMode,
    onThemeModeChanged:  (ThemeMode) -> Unit,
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
            activeSubTab  = diarySubTab,
            onSubTabChanged = onDiarySubTabChanged,
            onLanguageChanged = onLanguageChanged
        )
        NavSection.ANALYSIS        -> CorrelationSectionContent(syncVm, analysisDataVm, correlationVm, onLanguageChanged, onOpenDiary)
        NavSection.SETTINGS        -> {
            SettingsSectionContent(
                syncViewModel       = syncVm,
                themeMode           = themeMode,
                onThemeModeChanged  = onThemeModeChanged,
                onEditProfile       = onEditProfile,
                onLanguageChanged   = onLanguageChanged,
                onDefaultTabChanged = onDefaultTabChanged
            )
        }
    }
}
