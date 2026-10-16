package ee.nano.ui.oie

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieTrend
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.ErrorState
import ee.nano.ui.common.LoadingState
import ee.nano.ui.common.MonitoredSymptomSelector
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.common.SharedSelectionActions
import ee.nano.ui.theme.AppIcons
import ee.nano.ui.theme.MedicationBlue
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.Spacing
import ee.nano.ui.common.outlinedFilterChipBorder

@Composable
fun OieRoute(
    viewModel: OieViewModel,
    selection: SharedSelectionActions,
    onLanguageChanged: (AppLanguage) -> Unit
) {
    val uiState by remember(viewModel) { viewModel.refreshUiState() }.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.refreshUiState()
        onStopOrDispose { }
    }

    OieScreen(state = uiState) { event ->
        when (event) {
            OieEvent.Refresh -> viewModel.fetchOieData()
            is OieEvent.HeaderExpanded -> viewModel.setHeaderExpanded(event.expanded)
            is OieEvent.TabSelected -> viewModel.setTab(event.tab)
            OieEvent.ShowSymptomsToggled -> viewModel.toggleShowSymptoms()
            OieEvent.ShowMedicationsToggled -> viewModel.toggleShowMedications()
            is OieEvent.PersonSelected -> selection.selectPerson(event.uid)
            is OieEvent.PresetSelected -> selection.selectPreset(event.preset)
            is OieEvent.SharedRangeChanged -> selection.setRange(event.start, event.end, event.useCustom)
            is OieEvent.StationSelected -> selection.selectStation(event.station)
            is OieEvent.MonitoredSymptomToggled -> selection.toggleMonitoredSymptom(event.symptomId)
            OieEvent.MonitoredSymptomsCleared -> selection.clearMonitoredSymptoms()
            is OieEvent.LanguageChanged -> onLanguageChanged(event.language)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OieScreen(
    state: OieScreenState,
    modifier: Modifier = Modifier,
    onEvent: (OieEvent) -> Unit
) {
    val compactHeight = rememberIsCompactHeight()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Column(modifier = modifier
        .fillMaxSize()
        .nestedScroll(scrollBehavior.nestedScrollConnection)) {

        OieTopBar(state, compactHeight, scrollBehavior, onEvent)

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                AnimatedVisibility(
                    visible = state.headerExpanded,
                    enter   = expandVertically() + fadeIn(),
                    exit    = shrinkVertically() + fadeOut()
                ) {
                    OieHeaderControls(state, onEvent)
                }

                OieTabRow(state.activeTab, compactHeight, onEvent)

                Box(modifier = Modifier.weight(1f)) {
                    OieContent(state, onEvent)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OieTopBar(
    state: OieScreenState,
    compactHeight: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
    onEvent: (OieEvent) -> Unit
) {
    val lang = LocalAppLanguage.current
    val headerExpanded = state.headerExpanded
    AdaptiveTopBar(
        title       = AppStrings.get("oie.title", lang),
        compactHeight = compactHeight,
        centerContent = {
            CompactSharedContextSummary(
                selectedContext = state.selectedContext,
                profile = state.profile,
                linkedChildren = state.linkedChildren,
                dependents = state.dependents,
                showPlace = true,
                shownPeriod = state.shownPeriod,
                onExpandControls = { onEvent(OieEvent.HeaderExpanded(true)) }
            )
        },
        actions     = {
            IconButton(onClick = { onEvent(OieEvent.Refresh) }) {
                Icon(Icons.Default.Refresh, contentDescription = AppStrings.get("oie.refresh", lang))
            }
            IconButton(onClick = { onEvent(OieEvent.HeaderExpanded(!headerExpanded)) }) {
                Icon(
                    imageVector        = if (headerExpanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = if (headerExpanded) AppStrings.get("oie.collapse_header", lang)
                                         else AppStrings.get("oie.expand_header", lang)
                )
            }
        },
        scrollBehavior = scrollBehavior,
        onLanguageChanged = { onEvent(OieEvent.LanguageChanged(it)) }
    )
}

@Composable
private fun OieHeaderControls(state: OieScreenState, onEvent: (OieEvent) -> Unit) {
    val lang = LocalAppLanguage.current
    Column {
        SharedContextExpandedControls(
            selectedContext = state.selectedContext,
            profile = state.profile,
            linkedChildren = state.linkedChildren,
            dependents = state.dependents,
            onPersonTargetChanged = { onEvent(OieEvent.PersonSelected(it)) },
            onDateRangePresetChanged = { onEvent(OieEvent.PresetSelected(it)) },
            onSharedDateRangeChanged = { s, e, u -> onEvent(OieEvent.SharedRangeChanged(s, e, u)) },
            onSelectedStationChanged = { onEvent(OieEvent.StationSelected(it)) },
            showPlace = true,
            shownPeriod = state.shownPeriod
        )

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
                onClick  = { onEvent(OieEvent.ShowSymptomsToggled) },
                label    = { Text(AppStrings.get("oie.symptoms", lang), style = MaterialTheme.typography.labelMedium) },
                colors   = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor     = MaterialTheme.colorScheme.onSecondaryContainer
                )
            )

            if (state.showSymptoms) {
                MonitoredSymptomSelector(
                    monitoredSymptomIds = state.monitoredSymptomIds,
                    allSymptoms = state.allSymptoms,
                    onToggleSymptom = { symptomId -> onEvent(OieEvent.MonitoredSymptomToggled(symptomId)) },
                    onClearAll = { onEvent(OieEvent.MonitoredSymptomsCleared) }
                )
            }

            FilterChip(
                selected = state.showMedications,
                border = outlinedFilterChipBorder(selected = state.showMedications),
                onClick  = { onEvent(OieEvent.ShowMedicationsToggled) },
                label    = { Text(AppStrings.get("oie.medications", lang), style = MaterialTheme.typography.labelMedium) },
                colors   = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MedicationBlue.copy(alpha = 0.18f),
                    selectedLabelColor     = MedicationBlue
                )
            )
        }
    }
}

@Composable
private fun OieTabRow(activeTab: ActiveTab, compactHeight: Boolean, onEvent: (OieEvent) -> Unit) {
    val lang = LocalAppLanguage.current
    val tabs = ActiveTab.values()
    SecondaryTabRow(
        selectedTabIndex = tabs.indexOf(activeTab),
        containerColor   = MaterialTheme.colorScheme.surface,
        contentColor     = TabRowDefaults.primaryContentColor
    ) {
        tabs.forEach { tab ->
            Tab(
                selected = tab == activeTab,
                onClick  = { onEvent(OieEvent.TabSelected(tab)) },
                modifier = if (compactHeight) Modifier.height(32.dp) else Modifier,
                text     = { Text(tab.label(lang), style = MaterialTheme.typography.labelLarge) }
            )
        }
    }
}

@Composable
private fun OieContent(state: OieScreenState, onEvent: (OieEvent) -> Unit) {
    val markedDates = if (state.showSymptoms) state.symptomMarkedDates else emptySet()
    val symptomsByDate = if (state.showSymptoms) state.symptomsByDate else emptyMap()
    val medicationPeriods = if (state.showMedications) state.medicationPeriods else emptyList()
    when (val oie = state.oie) {
        is OieUiState.Loading -> LoadingState()
        is OieUiState.Error   -> ErrorState(oie.kind) { onEvent(OieEvent.Refresh) }
        is OieUiState.Success -> when (state.activeTab) {
            ActiveTab.CURRENT -> CurrentTab(
                state             = oie,
                selectedPreset    = state.selectedPreset,
                markedDates       = markedDates,
                medicationPeriods = medicationPeriods,
                monitoredSymptomIds = state.monitoredSymptomIds,
                allSymptoms       = state.allSymptoms,
                symptomsByDate    = symptomsByDate,
                station           = state.selectedStation,
                useCustomRange    = state.useCustomRange,
                customStart       = state.shownPeriod?.range?.startIso ?: state.customStartDate,
                customEnd         = state.shownPeriod?.range?.endIso ?: state.customEndDate,
                lastMeasuredDate  = state.selectedContext.lastMeasuredDate,
                dateRange         = state.shownPeriod?.range ?: state.selectedContext.dateRange
            )
            ActiveTab.HISTORY -> OieHistoryView(
                measurements      = oie.measurements,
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
fun CurrentTab(
    state:             OieUiState.Success,
    selectedPreset:    DateRangePreset,
    modifier:          Modifier      = Modifier,
    markedDates:       Set<String>   = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    monitoredSymptomIds: Set<Long> = emptySet(),
    allSymptoms:       List<ee.nano.domain.model.SymptomRecord> = emptyList(),
    symptomsByDate:    Map<String, List<String>> = emptyMap(),
    station:           OieStation = OieStation.DEFAULT,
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
                showForecastLegend = state.measurements.any { it.isForecast },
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
                OieCard(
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
