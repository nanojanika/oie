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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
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
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieTrend
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.ErrorState
import ee.nano.ui.common.LoadingState
import ee.nano.ui.common.MonitoredSymptomSelector
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.common.targetUid
import ee.nano.ui.theme.MedicationBlue
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OieSectionContent(
    viewModel: OieViewModel,
    syncViewModel: SyncViewModel,
    onLanguageChanged: (AppLanguage) -> Unit
) {

    val lang = LocalAppLanguage.current

    val uiState              by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedPreset       by viewModel.selectedPreset.collectAsStateWithLifecycle()
    val activeTab            by viewModel.activeTab.collectAsStateWithLifecycle()
    val showSymptoms         by viewModel.showSymptoms.collectAsStateWithLifecycle()
    val symptomMarkedDates   by viewModel.symptomMarkedDates.collectAsStateWithLifecycle()
    val symptomsByDate       by viewModel.symptomsByDate.collectAsStateWithLifecycle()
    val showMedications      by viewModel.showMedications.collectAsStateWithLifecycle()
    val medicationPeriods    by viewModel.medicationPeriods.collectAsStateWithLifecycle()
    val selectedStation      by viewModel.selectedStation.collectAsStateWithLifecycle()
    val useCustomRange       by viewModel.useCustomRange.collectAsStateWithLifecycle()
    val customStartDate      by viewModel.customStartDate.collectAsStateWithLifecycle()
    val customEndDate        by viewModel.customEndDate.collectAsStateWithLifecycle()
    val selectedChildUids    by syncViewModel.selectedChildUids.collectAsStateWithLifecycle()
    val childrenSymptomMarks by syncViewModel.childrenSymptomMarks.collectAsStateWithLifecycle()
    val linkedChildren       by syncViewModel.linkedChildren.collectAsStateWithLifecycle()
    val dependents           by syncViewModel.dependents.collectAsStateWithLifecycle()
    val selectedDependentIds by syncViewModel.selectedDependentIds.collectAsStateWithLifecycle()
    val dependentSymptomMarks by syncViewModel.dependentSymptomMarks.collectAsStateWithLifecycle()
    val dependentMedEntries  by syncViewModel.dependentMedicationEntries.collectAsStateWithLifecycle()
    val dependentMedRecords  by syncViewModel.dependentMedicationRecords.collectAsStateWithLifecycle()
    val showOwnData          by syncViewModel.showOwnData.collectAsStateWithLifecycle()
    val hasLinkedParents     by syncViewModel.hasLinkedParents.collectAsStateWithLifecycle()
    val remoteOwnSymptomMarks by syncViewModel.remoteOwnSymptomMarks.collectAsStateWithLifecycle()
    val remoteOwnMedEntries  by syncViewModel.remoteOwnMedicationEntries.collectAsStateWithLifecycle()
    val remoteOwnMedRecords  by syncViewModel.remoteOwnMedicationRecords.collectAsStateWithLifecycle()
    val childrenMedEntries   by syncViewModel.childrenMedicationEntries.collectAsStateWithLifecycle()
    val childrenMedRecords   by syncViewModel.childrenMedicationRecords.collectAsStateWithLifecycle()
    val ownProfile           by syncViewModel.profile.collectAsStateWithLifecycle()
    val selectedContext      by syncViewModel.selectedContext.collectAsStateWithLifecycle()
    val allSymptoms          by syncViewModel.allSymptoms.collectAsStateWithLifecycle()
    val monitoredSymptomIds  by syncViewModel.monitoredSymptomIds.collectAsStateWithLifecycle()

    val isLandscape      = rememberIsLandscape()
    val selectedChildUid = selectedChildUids.firstOrNull()
    val selectedDepId    = selectedDependentIds.firstOrNull()

    LaunchedEffect(selectedChildUid, selectedDepId, childrenSymptomMarks, dependentSymptomMarks, remoteOwnSymptomMarks, showOwnData, hasLinkedParents) {
        viewModel.setExternalSymptomData(
            (childrenSymptomMarks[selectedChildUid] ?: emptyList()) +
            (dependentSymptomMarks[selectedDepId]    ?: emptyList()) +
            (if (hasLinkedParents && selectedChildUid == null && selectedDepId == null && showOwnData)
                remoteOwnSymptomMarks else emptyList())
        )
    }

    LaunchedEffect(selectedChildUid, selectedDepId, childrenMedEntries, childrenMedRecords, dependentMedEntries, dependentMedRecords, remoteOwnMedEntries, remoteOwnMedRecords, showOwnData, hasLinkedParents) {
        val extEntries = mutableListOf<MedicationEntry>()
        val extRecords = mutableListOf<MedicationRecord>()

        if (selectedChildUid != null) {
            extEntries.addAll(childrenMedEntries[selectedChildUid] ?: emptyList())
            extRecords.addAll(childrenMedRecords[selectedChildUid] ?: emptyList())
        } else if (selectedDepId != null) {
            extEntries.addAll(dependentMedEntries[selectedDepId] ?: emptyList())
            extRecords.addAll(dependentMedRecords[selectedDepId] ?: emptyList())
        } else if (showOwnData && hasLinkedParents) {
            extEntries.addAll(remoteOwnMedEntries)
            extRecords.addAll(remoteOwnMedRecords)
        }

        viewModel.setExternalMedicationData(extEntries, extRecords)
    }

    val headerExpanded by syncViewModel.oieHeaderExpanded.collectAsStateWithLifecycle()

    LaunchedEffect(selectedContext.activePerson) {
        val uid = selectedContext.activePerson.targetUid()
        viewModel.setActiveTargetUid(uid)
    }

    LaunchedEffect(selectedContext.monitoredSymptomIds) {
        viewModel.setMonitoredSymptomIds(selectedContext.monitoredSymptomIds)
    }

    LaunchedEffect(selectedContext.dateRange, selectedContext.useCustomRange, selectedContext.dateRangePreset) {
        val range = selectedContext.dateRange
        if (selectedContext.useCustomRange) {
            if (range.startIso != null && range.endIso != null) {
                viewModel.setCustomDateRange(range.startIso!!, range.endIso!!)
            }
        } else {
            viewModel.selectPreset(selectedContext.dateRangePreset)
        }
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Column(modifier = Modifier
        .fillMaxSize()
        .nestedScroll(scrollBehavior.nestedScrollConnection)) {

        AdaptiveTopBar(
            title       = AppStrings.get("oie.title", lang),
            isLandscape = isLandscape,
            centerContent = {
                CompactSharedContextSummary(
                    selectedContext = selectedContext,
                    profile = ownProfile,
                    linkedChildren = linkedChildren,
                    dependents = dependents,
                    showPlace = true,
                    onExpandControls = { syncViewModel.setOieHeaderExpanded(true) }
                )
            },
            actions     = {
                IconButton(onClick = { viewModel.fetchOieData() }) {
                    Icon(Icons.Default.Refresh, contentDescription = AppStrings.get("oie.refresh", lang))
                }
                IconButton(onClick = { syncViewModel.setOieHeaderExpanded(!headerExpanded) }) {
                    Icon(
                        imageVector        = if (headerExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (headerExpanded) AppStrings.get("oie.collapse_header", lang)
                                             else AppStrings.get("oie.expand_header", lang)
                    )
                }
            },
            scrollBehavior = scrollBehavior,
            onLanguageChanged = onLanguageChanged
        )

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
        AnimatedVisibility(
            visible = headerExpanded,
            enter   = expandVertically() + fadeIn(),
            exit    = shrinkVertically() + fadeOut()
        ) { Column {
            SharedContextExpandedControls(
                selectedContext = selectedContext,
                profile = ownProfile,
                linkedChildren = linkedChildren,
                dependents = dependents,
                onPersonTargetChanged = { syncViewModel.selectExclusivePerson(it) },
                onDateRangePresetChanged = { syncViewModel.setDateRangePreset(it) },
                onSharedDateRangeChanged = { s, e, u -> syncViewModel.setSharedDateRange(s, e, u) },
                onSelectedStationChanged = { syncViewModel.setSelectedStation(it) },
                isLandscape = isLandscape,
                showPlace = true
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment     = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = showSymptoms,
                    onClick  = { viewModel.toggleShowSymptoms() },
                    label    = { Text(AppStrings.get("oie.symptoms", lang), style = MaterialTheme.typography.labelMedium) },
                    colors   = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor     = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                )

                if (showSymptoms) {
                    MonitoredSymptomSelector(
                        monitoredSymptomIds = monitoredSymptomIds,
                        allSymptoms = allSymptoms,
                        onToggleSymptom = { symptomId -> syncViewModel.toggleMonitoredSymptom(symptomId) },
                        onClearAll = { syncViewModel.clearMonitoredSymptoms() }
                    )
                }

                FilterChip(
                    selected = showMedications,
                    onClick  = { viewModel.toggleShowMedications() },
                    label    = { Text(AppStrings.get("oie.medications", lang), style = MaterialTheme.typography.labelMedium) },
                    colors   = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MedicationBlue.copy(alpha = 0.18f),
                        selectedLabelColor     = MedicationBlue
                    )
                )
            }
        }
        }

        val tabs = ActiveTab.values()
        TabRow(
            selectedTabIndex = tabs.indexOf(activeTab),
            containerColor   = MaterialTheme.colorScheme.surface
        ) {
            tabs.forEach { tab ->
                Tab(
                    selected = tab == activeTab,
                    onClick  = { viewModel.setTab(tab) },
                    modifier = if (isLandscape) Modifier.height(32.dp) else Modifier,
                    text     = { Text(tab.label(lang), style = MaterialTheme.typography.labelLarge) }
                )
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            when (val state = uiState) {
                is OieUiState.Loading -> LoadingState()
                is OieUiState.Error   -> ErrorState { viewModel.fetchOieData() }
                is OieUiState.Success -> when (activeTab) {
                    ActiveTab.CURRENT -> {
                        CurrentTab(
                            state             = state,
                            selectedPreset    = selectedPreset,
                            markedDates       = if (showSymptoms) symptomMarkedDates else emptySet(),
                            medicationPeriods = if (showMedications) medicationPeriods else emptyList(),
                            monitoredSymptomIds = monitoredSymptomIds,
                            allSymptoms       = allSymptoms,
                            symptomsByDate    = if (showSymptoms) symptomsByDate else emptyMap(),
                            station           = selectedStation,
                            useCustomRange    = useCustomRange,
                            customStart       = customStartDate,
                            customEnd         = customEndDate,
                            lastMeasuredDate  = selectedContext.lastMeasuredDate,
                            dateRange         = selectedContext.dateRange
                        )
                    }
                    ActiveTab.HISTORY -> OieHistoryView(
                        measurements      = state.measurements,
                        markedDates       = if (showSymptoms) symptomMarkedDates else emptySet(),
                        medicationPeriods = if (showMedications) medicationPeriods else emptyList(),
                        symptomsByDate    = if (showSymptoms) symptomsByDate else emptyMap(),
                        lastMeasuredDate  = selectedContext.lastMeasuredDate,
                        dateRange         = selectedContext.dateRange,
                        station           = selectedStation
                    )
                }
            }
        }
        } }
    }
}

@Composable
fun CurrentTab(
    state:             OieUiState.Success,
    selectedPreset:    DateRangePreset,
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
        modifier            = Modifier.fillMaxSize(),
        contentPadding      = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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

        item { Spacer(Modifier.height(8.dp)) }
    }
}
