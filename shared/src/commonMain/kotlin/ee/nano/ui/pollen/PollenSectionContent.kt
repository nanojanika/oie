package ee.nano.ui.pollen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.ErrorMessage
import ee.nano.ui.common.sourceAwareErrorMessageKey
import ee.nano.ui.common.LoadingState
import ee.nano.ui.common.MedicationSelector
import ee.nano.ui.common.MonitoredSymptomSelector
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.common.SharedSelectionActions
import ee.nano.ui.theme.MedicationBlue
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.Spacing
import ee.nano.ui.common.outlinedFilterChipBorder

@Composable
fun PollenRoute(
    viewModel: PollenViewModel,
    selection: SharedSelectionActions,
    onLanguageChanged: (AppLanguage) -> Unit
) {
    val uiState by remember(viewModel) { viewModel.refreshUiState() }.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.refreshUiState()
        onStopOrDispose { }
    }

    PollenScreen(state = uiState) { event ->
        when (event) {
            PollenEvent.Refresh -> viewModel.fetchPollenData()
            is PollenEvent.HeaderExpanded -> viewModel.setHeaderExpanded(event.expanded)
            is PollenEvent.TabSelected -> viewModel.setTab(event.tab)
            PollenEvent.ShowSymptomsToggled -> viewModel.toggleShowSymptoms()
            PollenEvent.ShowMedicationsToggled -> viewModel.toggleShowMedications()
            is PollenEvent.PersonSelected -> selection.selectPerson(event.uid)
            is PollenEvent.PresetSelected -> selection.selectPreset(event.preset)
            is PollenEvent.SharedRangeChanged -> selection.setRange(event.start, event.end, event.useCustom)
            is PollenEvent.StationSelected -> selection.selectStation(event.station)
            is PollenEvent.MonitoredSymptomToggled -> selection.toggleMonitoredSymptom(event.symptomId)
            PollenEvent.MonitoredSymptomsCleared -> selection.clearMonitoredSymptoms()
            is PollenEvent.CourseChoice -> selection.chooseCourses(event)
            is PollenEvent.LanguageChanged -> onLanguageChanged(event.language)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PollenScreen(
    state: PollenScreenState,
    modifier: Modifier = Modifier,
    onEvent: (PollenEvent) -> Unit
) {
    val compactHeight = rememberIsCompactHeight()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Column(modifier = modifier
        .fillMaxSize()
        .nestedScroll(scrollBehavior.nestedScrollConnection)) {

        PollenTopBar(state, compactHeight, scrollBehavior, onEvent)

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                AnimatedVisibility(
                    visible = state.headerExpanded,
                    enter   = expandVertically() + fadeIn(),
                    exit    = shrinkVertically() + fadeOut()
                ) {
                    PollenHeaderControls(state, onEvent)
                }

                PollenTabRow(state.activeTab, onEvent)

                Box(modifier = Modifier.weight(1f)) {
                    PollenContent(state, onEvent)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PollenTopBar(
    state: PollenScreenState,
    compactHeight: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
    onEvent: (PollenEvent) -> Unit
) {
    val lang = LocalAppLanguage.current
    val headerExpanded = state.headerExpanded
    AdaptiveTopBar(
        title       = AppStrings.get("pollen.title", lang),
        compactHeight = compactHeight,
        centerContent = {
            CompactSharedContextSummary(
                selectedContext = state.selectedContext,
                profile = state.profile,
                linkedChildren = state.linkedChildren,
                dependents = state.dependents,
                showPlace = true,
                shownPeriod = state.shownPeriod,
                expanded = headerExpanded,
                onToggleExpanded = { onEvent(PollenEvent.HeaderExpanded(!headerExpanded)) }
            )
        },
        actions     = {
            IconButton(onClick = { onEvent(PollenEvent.Refresh) }) {
                Icon(Icons.Default.Refresh, contentDescription = AppStrings.get("pollen.refresh", lang))
            }
        },
        scrollBehavior = scrollBehavior,
        onLanguageChanged = { onEvent(PollenEvent.LanguageChanged(it)) }
    )
}

@Composable
private fun PollenHeaderControls(state: PollenScreenState, onEvent: (PollenEvent) -> Unit) {
    Column {
        SharedContextExpandedControls(
            selectedContext = state.selectedContext,
            profile = state.profile,
            linkedChildren = state.linkedChildren,
            dependents = state.dependents,
            onPersonTargetChanged = { onEvent(PollenEvent.PersonSelected(it)) },
            onDateRangePresetChanged = { onEvent(PollenEvent.PresetSelected(it)) },
            onSharedDateRangeChanged = { s, e, u -> onEvent(PollenEvent.SharedRangeChanged(s, e, u)) },
            onSelectedStationChanged = { onEvent(PollenEvent.StationSelected(it)) },
            showPlace = true,
            shownPeriod = state.shownPeriod
        )

        PollenMarkControls(state, onEvent)
    }
}

@Composable
private fun PollenMarkControls(state: PollenScreenState, onEvent: (PollenEvent) -> Unit) {
    val lang = LocalAppLanguage.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment     = Alignment.CenterVertically
    ) {
        FilterChip(
            selected = state.showSymptoms,
            border = outlinedFilterChipBorder(selected = state.showSymptoms),
            onClick  = { onEvent(PollenEvent.ShowSymptomsToggled) },
            label    = { Text(AppStrings.get("pollen.symptoms", lang), style = MaterialTheme.typography.labelMedium) },
            colors   = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                selectedLabelColor     = MaterialTheme.colorScheme.onSecondaryContainer
            )
        )

        if (state.showSymptoms) {
            MonitoredSymptomSelector(
                monitoredSymptomIds = state.monitoredSymptomIds,
                allSymptoms = state.allSymptoms,
                onToggleSymptom = { symptomId -> onEvent(PollenEvent.MonitoredSymptomToggled(symptomId)) },
                onClearAll = { onEvent(PollenEvent.MonitoredSymptomsCleared) }
            )
        }

        FilterChip(
            selected = state.showMedications,
            border = outlinedFilterChipBorder(selected = state.showMedications),
            onClick  = { onEvent(PollenEvent.ShowMedicationsToggled) },
            label    = { Text(AppStrings.get("pollen.medications", lang), style = MaterialTheme.typography.labelMedium) },
            colors   = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MedicationBlue.copy(alpha = 0.18f),
                selectedLabelColor     = MedicationBlue
            )
        )

        if (state.showMedications) {
            MedicationSelector(
                choice = state.medicationChoice,
                onToggleCourse = { onEvent(PollenEvent.MedicationCourseToggled(it)) },
                onShowEvery = { onEvent(PollenEvent.EveryMedicationCourseShown) }
            )
        }
    }
}

@Composable
internal fun PollenTabRow(activeTab: ActiveTab, onEvent: (PollenEvent) -> Unit, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    val tabs = ActiveTab.values()
    SecondaryTabRow(
        selectedTabIndex = tabs.indexOf(activeTab),
        modifier         = modifier,
        containerColor   = MaterialTheme.colorScheme.surface,
        contentColor     = TabRowDefaults.primaryContentColor
    ) {
        tabs.forEach { tab ->
            Tab(
                selected = tab == activeTab,
                onClick  = { onEvent(PollenEvent.TabSelected(tab)) },
                text     = { Text(tab.label(lang), style = MaterialTheme.typography.labelLarge) }
            )
        }
    }
}

@Composable
private fun PollenContent(state: PollenScreenState, onEvent: (PollenEvent) -> Unit) {
    val markedDates = if (state.showSymptoms) state.symptomMarkedDates else emptySet()
    val symptomsByDate = if (state.showSymptoms) state.symptomsByDate else emptyMap()
    val medicationPeriods = if (state.showMedications) state.medicationPeriods else emptyList()
    when (val pollen = state.pollen) {
        is PollenUiState.Loading -> LoadingState()
        is PollenUiState.Error   -> PollenErrorContent(
            error            = pollen,
            station          = state.selectedStation,
            lastMeasuredDate = state.selectedContext.lastMeasuredDate,
            dateRange        = state.shownPeriod?.range ?: state.selectedContext.dateRange,
            onRetry          = { onEvent(PollenEvent.Refresh) }
        )
        is PollenUiState.Success -> when (state.activeTab) {
            ActiveTab.CURRENT -> CurrentTab(
                state             = pollen,
                selectedPreset    = state.selectedPreset,
                markedDates       = markedDates,
                medicationPeriods = medicationPeriods,
                symptomsByDate    = symptomsByDate,
                station           = state.selectedStation,
                useCustomRange    = state.useCustomRange,
                customStart       = state.shownPeriod?.range?.startIso ?: state.customStartDate,
                customEnd         = state.shownPeriod?.range?.endIso ?: state.customEndDate,
                lastMeasuredDate  = state.selectedContext.lastMeasuredDate,
                dateRange         = state.shownPeriod?.range ?: state.selectedContext.dateRange
            )
            ActiveTab.HISTORY -> PollenHistoryView(
                measurements      = pollen.measurements,
                markedDates       = markedDates,
                medicationPeriods = medicationPeriods,
                symptomsByDate    = symptomsByDate,
                lastMeasuredDate  = state.selectedContext.lastMeasuredDate,
                dateRange         = state.shownPeriod?.range ?: state.selectedContext.dateRange,
                station           = state.selectedStation
            )
        }
    }
}

@Composable
internal fun PollenErrorContent(
    error:            PollenUiState.Error,
    onRetry:          () -> Unit,
    modifier:         Modifier = Modifier,
    station:          PollenStation = PollenStation.DEFAULT,
    lastMeasuredDate: String? = null,
    dateRange:        DateRange? = null
) {
    val lang = LocalAppLanguage.current
    LazyColumn(
        modifier            = modifier.fillMaxSize(),
        contentPadding      = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        item {
            SeasonBanner(
                station          = station,
                lastMeasuredDate = lastMeasuredDate,
                dateRange        = dateRange
            )
        }
        item {
            ErrorMessage(
                message  = AppStrings.get(pollenErrorMessageKey(error), lang),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md),
                onRetry  = onRetry
            )
        }
    }
}

internal fun pollenErrorMessageKey(error: PollenUiState.Error): String =
    sourceAwareErrorMessageKey(error.kind, error.sourceServerFailure)

@Composable
fun CurrentTab(
    state:             PollenUiState.Success,
    selectedPreset:    DateRangePreset,
    modifier:          Modifier      = Modifier,
    markedDates:       Set<String>   = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptomsByDate:    Map<String, List<String>> = emptyMap(),
    station:           PollenStation = PollenStation.DEFAULT,
    useCustomRange:    Boolean = false,
    customStart:       String? = null,
    customEnd:         String? = null,
    lastMeasuredDate:  String? = null,
    dateRange:         DateRange? = null
) {
    LazyColumn(
        modifier            = modifier.fillMaxSize(),
        contentPadding      = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        item {
            SeasonBanner(
                station = station,
                lastMeasuredDate = lastMeasuredDate,
                dateRange = dateRange,
                measurements = state.measurements
            )
        }
        item {
            PeriodStatsCard(
                stats = state.stats,
                preset = selectedPreset,
                useCustomRange = useCustomRange,
                customStart = customStart,
                customEnd = customEnd
            )
        }

        items(state.sortedIndicatorIds, key = { it }) { indicatorId ->
            val latest = state.measurements
                .filter { it.indicator == indicatorId }
                .maxByOrNull { it.measured }
            val latestMeasured = state.measurements
                .filter { it.indicator == indicatorId && !it.isForecast }
                .maxByOrNull { it.measured }
            val displayMeasurement = latestMeasured ?: latest
            if (displayMeasurement != null) {
                PollenCard(
                    measurement       = displayMeasurement,
                    stats             = state.stats[indicatorId],
                    markedDates       = markedDates,
                    medicationPeriods = medicationPeriods,
                    symptomsByDate    = symptomsByDate
                )
            }
        }

        item { Spacer(Modifier.height(Spacing.sm)) }
    }
}
