package ee.nano.ui.navigation

import ee.nano.ui.common.PlatformBackHandler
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
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlin.random.Random
import dev.zacsweers.metrox.viewmodel.metroViewModel
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.NavSection
import ee.nano.domain.enum.NavSection.ANALYSIS
import ee.nano.domain.enum.NavSection.DIARY
import ee.nano.domain.enum.NavSection.POLLEN
import ee.nano.domain.enum.NavSection.POLLEN_FORECAST
import ee.nano.domain.enum.NavSection.SETTINGS
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.StudyVariant
import ee.nano.domain.enum.ThemeMode
import ee.nano.sync.SyncViewModel
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.analysis.CorrelationViewModel
import ee.nano.ui.analysis.AnalysisRoute
import ee.nano.ui.analysis.EffectivenessTimelineViewModel
import ee.nano.ui.common.LocalAppClock
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.SharedSelectionActions
import ee.nano.ui.common.UndoBar
import ee.nano.ui.common.rememberAppUndoController
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.common.rememberWindowSizeClass
import ee.nano.ui.common.monotonicNowMillis
import ee.nano.ui.common.NotificationCategoriesLanguageEffect
import ee.nano.ui.diary.COURSE_FOCUS_WAIT_MS
import ee.nano.ui.diary.CalendarRoute
import ee.nano.ui.diary.CourseFocus
import ee.nano.ui.diary.CalendarViewModel
import ee.nano.ui.forecast.ForecastRoute
import ee.nano.ui.forecast.PollenForecastViewModel
import ee.nano.ui.pollen.PollenRoute
import ee.nano.ui.pollen.PollenViewModel
import ee.nano.ui.settings.SettingsRoute
import ee.nano.ui.settings.SettingsViewModel
import ee.nano.ui.settings.ProfileEditorRoute
import ee.nano.ui.settings.ProfileEditorViewModel
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage

@Composable
fun AppShell(
    forcePollenTab: Boolean = false,
    launchNavigation: LaunchNavigation? = null,
    onLaunchNavigationHandled: (LaunchNavigation) -> Unit = {}
) {
    val syncVm:         SyncViewModel           = metroViewModel()
    val appViewModel:   AppViewModel            = metroViewModel()

    val profile         by appViewModel.profile.collectAsStateWithLifecycle()
    val currentLanguage by appViewModel.language.collectAsStateWithLifecycle()
    val themeMode       by appViewModel.themeMode.collectAsStateWithLifecycle()
    val accountDeletionRunning by appViewModel.accountDeletionRunning.collectAsStateWithLifecycle()
    val studyVariant by appViewModel.studyVariant.collectAsStateWithLifecycle()

    NotificationCategoriesLanguageEffect(currentLanguage)

    val (initialSectionName, initialSubTabName) = remember {
        startSection(forcePollenTab, profile.resolvedStartView).name to profile.diaryTab.name
    }
    val homeSection = startSection(setupPending = !profile.isSetUp, startView = profile.resolvedStartView)

    var activeSectionName by rememberSaveable { mutableStateOf(initialSectionName) }
    var diarySubTabName   by rememberSaveable { mutableStateOf(initialSubTabName) }
    var showEditProfile   by rememberSaveable { mutableStateOf(false) }
    var courseFocus by rememberSaveable(stateSaver = CourseFocus.Saver) { mutableStateOf<CourseFocus?>(null) }
    LaunchedEffect(courseFocus?.token) {
        val focus = courseFocus ?: return@LaunchedEffect
        delay((focus.deadlineMillis - monotonicNowMillis()).coerceAtLeast(0L))
        if (courseFocus?.token == focus.token) courseFocus = null
    }

    val sectionStates = rememberSaveableStateHolder()
    var sectionGenerations by rememberSaveable { mutableStateOf(IntArray(NavSection.entries.size)) }

    SectionRestartOnDeletionEffect(running = accountDeletionRunning) {
        sectionGenerations = sectionStates.restartSections(NavSection.entries, sectionGenerations)
    }

    LaunchNavigationEffect(launchNavigation.takeUnless { showEditProfile }, onLaunchNavigationHandled) { request ->
        val target = request.target()
        sectionGenerations = sectionStates.restartSections(setOf(NavSection.valueOf(activeSectionName), target.section), sectionGenerations)
        activeSectionName = target.section.name
        target.diarySubTab?.let { diarySubTabName = it.name }
        if (target.selectsPerson) syncVm.selectExclusivePerson(target.personUid)
        courseFocus = (request as? LaunchNavigation.DiaryMedication)?.let { courseFocusOf(it, syncVm.currentUid.value) }
    }

    val selection = remember(syncVm) {
        object : SharedSelectionActions {
            override fun selectPerson(uid: String?) = syncVm.selectExclusivePerson(uid)
            override fun selectPreset(preset: DateRangePreset) = syncVm.setDateRangePreset(preset)
            override fun setRange(start: String, end: String, useCustom: Boolean) = syncVm.setSharedDateRange(start, end, useCustom)
            override fun selectStation(station: PollenStation) = syncVm.setSelectedStation(station)
            override fun toggleShowSymptoms() = syncVm.toggleShowSymptoms()
            override fun toggleMonitoredSymptom(symptomId: Long) = syncVm.toggleMonitoredSymptom(symptomId)
            override fun clearMonitoredSymptoms() = syncVm.clearMonitoredSymptoms()
            override fun toggleMedicationCourse(courseId: Long) = syncVm.toggleMedicationCourse(courseId)
            override fun showEveryMedicationCourse() = syncVm.showEveryMedicationCourse()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(syncVm, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { syncVm.followToday() }
    }

    val activeSection = NavSection.valueOf(activeSectionName)
    val diarySubTab   = DiarySubTab.valueOf(diarySubTabName)

    val undoController = rememberAppUndoController()

    ProvideAppWindow {
    CompositionLocalProvider(
        LocalAppLanguage provides currentLanguage,
        LocalUndoController provides undoController,
        LocalAppClock provides appViewModel.clock
    ) {
        val navigation = shellNavigation(rememberWindowSizeClass())

        val systemMessages by appViewModel.systemMessages.collectAsStateWithLifecycle()
        val dismissedMessageIds by appViewModel.dismissedMessageIds.collectAsStateWithLifecycle()
        dialogSystemMessage(systemMessages, dismissedMessageIds)?.let { SystemMessageDialog(it, onDismiss = appViewModel::dismissSystemMessage) }

        if (showEditProfile) {
            PlatformBackHandler { showEditProfile = false }
            ProfileEditorRoute(viewModel = metroViewModel<ProfileEditorViewModel>(), onClose = { showEditProfile = false })
        } else AccountDeletionGate(running = accountDeletionRunning) {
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
                    selection           = selection,
                    onEditProfile       = { showEditProfile = true },
                    onLanguageChanged   = appViewModel::setLanguage,
                    themeMode           = themeMode,
                    onThemeModeChanged  = appViewModel::setThemeMode,
                    onStartViewChanged  = appViewModel::setStartView,
                    onDiaryTabChanged   = { newTab ->
                        appViewModel.setDiaryTab(newTab)
                        diarySubTabName = newTab.name
                    },
                    onOpenDiary = { activeSectionName = DIARY.name },
                    courseFocus = courseFocus?.takeIf { it.isLive() },
                    onCourseFocused = { courseFocus = null },
                    studyVariant = studyVariant
                )
            }
        }
    }
}
}

internal fun courseFocusOf(
    request: LaunchNavigation.DiaryMedication,
    currentUid: String?,
    nowMillis: Long = monotonicNowMillis()
): CourseFocus? = request.courseId()?.let { id ->
    CourseFocus(
        targetUid = request.targetUid.takeUnless { it.isNullOrBlank() || it == currentUid },
        entryId = id,
        byRemoteId = request.entryIdIsRemote,
        token = Random.nextLong(),
        deadlineMillis = nowMillis + COURSE_FOCUS_WAIT_MS
    )
}

internal fun startSection(setupPending: Boolean, startView: StartView): NavSection =
    if (setupPending) POLLEN else startView.section

internal fun sectionStateKey(section: NavSection, generations: IntArray): String =
    "${section.name}#${generations[section.ordinal]}"

internal fun SaveableStateHolder.restartSections(sections: Collection<NavSection>, generations: IntArray): IntArray {
    sections.forEach { removeState(sectionStateKey(it, generations)) }
    return generations.copyOf().also { next -> sections.forEach { next[it.ordinal]++ } }
}

@Composable
internal fun ShellScaffold(
    navigation:    ShellNavigation,
    activeSection: NavSection,
    startSection:  NavSection,
    onSelect:      (NavSection) -> Unit,
    modifier:      Modifier = Modifier,
    sectionKey:    String = activeSection.name,
    sectionStates: SaveableStateHolder = rememberSaveableStateHolder(),
    section:       @Composable () -> Unit
) {
    PlatformBackHandler(enabled = activeSection != startSection) { onSelect(startSection) }
    Scaffold(
        modifier = modifier,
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
    selection:           SharedSelectionActions,
    onEditProfile:       () -> Unit,
    onLanguageChanged:   (AppLanguage) -> Unit,
    themeMode:           ThemeMode,
    onThemeModeChanged:  (ThemeMode) -> Unit,
    onStartViewChanged:  (StartView) -> Unit,
    onDiaryTabChanged:   (DiarySubTab) -> Unit,
    onOpenDiary:         () -> Unit,
    courseFocus:         CourseFocus?,
    onCourseFocused:     () -> Unit,
    studyVariant:        StudyVariant
) {
    when (activeSection) {
        POLLEN          -> PollenRoute(
            viewModel = metroViewModel<PollenViewModel>(),
            selection = selection,
            onLanguageChanged = onLanguageChanged
        )
        POLLEN_FORECAST -> ForecastRoute(
            viewModel = metroViewModel<PollenForecastViewModel>(),
            selection = selection,
            onLanguageChanged = onLanguageChanged
        )
        DIARY           -> CalendarRoute(
            viewModel     = metroViewModel<CalendarViewModel>(),
            selection     = selection,
            activeSubTab  = diarySubTab,
            onSubTabChanged = onDiarySubTabChanged,
            onLanguageChanged = onLanguageChanged,
            courseFocus   = courseFocus,
            onCourseFocused = onCourseFocused,
            studyVariant  = studyVariant
        )
        ANALYSIS        -> AnalysisRoute(
            dataViewModel = metroViewModel<AnalysisDataViewModel>(),
            correlationViewModel = metroViewModel<CorrelationViewModel>(),
            timelineViewModel = metroViewModel<EffectivenessTimelineViewModel>(),
            selection = selection,
            onLanguageChanged = onLanguageChanged,
            onOpenDiary = onOpenDiary
        )
        SETTINGS        -> SettingsRoute(
            viewModel           = metroViewModel<SettingsViewModel>(),
            themeMode           = themeMode,
            onThemeModeChanged  = onThemeModeChanged,
            onEditProfile       = onEditProfile,
            onLanguageChanged   = onLanguageChanged,
            onStartViewChanged  = onStartViewChanged,
            onDiaryTabChanged   = onDiaryTabChanged
        )
    }
}
