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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Calendar
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieTrend
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.DateInputDialog
import ee.nano.ui.common.ErrorState
import ee.nano.ui.common.LoadingState
import ee.nano.ui.common.MonitoredSymptomSelector
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.common.SymptomMarkX
import ee.nano.ui.theme.MedicationBlue
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OieSectionContent(
    viewModel: OieViewModel,
    syncViewModel: SyncViewModel,
    onLanguageChanged: (AppLanguage) -> Unit
) {

    val lang = LocalAppLanguage.current

    val uiState              by viewModel.uiState.collectAsState()
    val selectedPreset       by viewModel.selectedPreset.collectAsState()
    val activeTab            by viewModel.activeTab.collectAsState()
    val showSymptoms         by viewModel.showSymptoms.collectAsState()
    val symptomMarked        by viewModel.symptomMarkedDates.collectAsState()
    val showMedications      by viewModel.showMedications.collectAsState()
    val medicationPeriods    by viewModel.medicationPeriods.collectAsState()
    val selectedStation      by viewModel.selectedStation.collectAsState()
    val useCustomRange       by viewModel.useCustomRange.collectAsState()
    val customStartDate      by viewModel.customStartDate.collectAsState()
    val customEndDate        by viewModel.customEndDate.collectAsState()
    val selectedChildUids    by syncViewModel.selectedChildUids.collectAsState()
    val childrenSymptomMarks by syncViewModel.childrenSymptomMarks.collectAsState()
    val linkedChildren       by syncViewModel.linkedChildren.collectAsState()
    val dependents           by syncViewModel.dependents.collectAsState()
    val selectedDependentIds by syncViewModel.selectedDependentIds.collectAsState()
    val dependentSymptomMarks by syncViewModel.dependentSymptomMarks.collectAsState()
    val dependentMedEntries  by syncViewModel.dependentMedicationEntries.collectAsState()
    val dependentMedRecords  by syncViewModel.dependentMedicationRecords.collectAsState()
    val showOwnData          by syncViewModel.showOwnData.collectAsState()
    val hasLinkedParents     by syncViewModel.hasLinkedParents.collectAsState()
    val remoteOwnSymptomMarks by syncViewModel.remoteOwnSymptomMarks.collectAsState()
    val remoteOwnMedEntries  by syncViewModel.remoteOwnMedicationEntries.collectAsState()
    val remoteOwnMedRecords  by syncViewModel.remoteOwnMedicationRecords.collectAsState()
    val allMedicationRecords by viewModel.allMedicationRecords.collectAsState()
    val childrenMedEntries   by syncViewModel.childrenMedicationEntries.collectAsState()
    val childrenMedRecords   by syncViewModel.childrenMedicationRecords.collectAsState()
    val ownProfile           by syncViewModel.activeProfile.collectAsState()
    val isGuestSession       by syncViewModel.isGuestSession.collectAsState()
    val selectedContext      by syncViewModel.selectedContext.collectAsState()

    val isLandscape      = rememberIsLandscape()
    val selectedChildUid = selectedChildUids.firstOrNull()
    val selectedDepId    = selectedDependentIds.firstOrNull()

    val remoteOwnDates: Set<String> = if ((hasLinkedParents || isGuestSession) && selectedChildUid == null && selectedDepId == null && showOwnData) {
        remoteOwnSymptomMarks.map { it.date }.toSet()
    } else emptySet()

    val effectiveMedicationPeriods: List<MedicationPeriodDisplay> = when {
        selectedChildUid != null -> {
            val childEntries = childrenMedEntries[selectedChildUid] ?: emptyList()
            val childRecords = (childrenMedRecords[selectedChildUid] ?: emptyList()).associateBy { it.id }
            val remotePeriods = childEntries.mapNotNull { entry ->
                val record = childRecords[entry.medicationId] ?: return@mapNotNull null
                MedicationPeriodDisplay(
                    medicationName = record.name,
                    category       = record.category,
                    startDate      = entry.startDate,
                    endDate        = entry.endDate,
                    status         = entry.status
                )
            }
            (medicationPeriods + remotePeriods).distinctBy { it.startDate to it.medicationName }
        }
        selectedDepId != null -> {
            val depEntries = dependentMedEntries[selectedDepId] ?: emptyList()
            val depRecords = (dependentMedRecords[selectedDepId] ?: emptyList()).associateBy { it.id }
            val remotePeriods = depEntries.mapNotNull { entry ->
                val record = depRecords[entry.medicationId] ?: return@mapNotNull null
                MedicationPeriodDisplay(
                    medicationName = record.name,
                    category       = record.category,
                    startDate      = entry.startDate,
                    endDate        = entry.endDate,
                    status         = entry.status
                )
            }
            (medicationPeriods + remotePeriods).distinctBy { it.startDate to it.medicationName }
        }
        !showOwnData -> emptyList()
        hasLinkedParents || isGuestSession -> {
            val recordsById = (allMedicationRecords + remoteOwnMedRecords).associateBy { it.id }
            val extraPeriods = remoteOwnMedEntries.mapNotNull { entry ->
                val record = recordsById[entry.medicationId] ?: return@mapNotNull null
                MedicationPeriodDisplay(
                    medicationName = record.name,
                    category       = record.category,
                    startDate      = entry.startDate,
                    endDate        = entry.endDate,
                    status         = entry.status
                )
            }
            (medicationPeriods + extraPeriods).distinctBy { it.startDate to it.medicationName }
        }
        else -> medicationPeriods
    }

    val effectiveMarkedDates: Set<String> = when {
        !showSymptoms            -> emptySet()
        selectedChildUid != null -> {
            val remote = childrenSymptomMarks[selectedChildUid]?.map { it.date }?.toSet() ?: emptySet()
            symptomMarked + remote
        }
        selectedDepId    != null -> {
            val remote = dependentSymptomMarks[selectedDepId]?.map { it.date }?.toSet() ?: emptySet()
            symptomMarked + remote
        }
        !showOwnData             -> emptySet()
        else                     -> symptomMarked + remoteOwnDates
    }

    val headerExpanded by syncViewModel.oieHeaderExpanded.collectAsState()

    LaunchedEffect(selectedContext.activePerson) {
        val uid = when (val target = selectedContext.activePerson) {
            is ee.nano.domain.model.PersonTarget.LinkedChild -> target.uid
            is ee.nano.domain.model.PersonTarget.ManagedDependent -> target.id
            ee.nano.domain.model.PersonTarget.Self -> null
        }
        viewModel.setActiveTargetUid(uid)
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
            scrollBehavior = scrollBehavior
        )

        AnimatedVisibility(
            visible = headerExpanded,
            enter   = expandVertically() + fadeIn(),
            exit    = shrinkVertically() + fadeOut()
        ) { Column {
            SharedContextExpandedControls(
                syncViewModel = syncViewModel,
                isLandscape = isLandscape,
                showPlace = true
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = if (isLandscape) 16.dp else 16.dp, vertical = 2.dp),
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
            
            if (showSymptoms) {
                val allSymptoms by syncViewModel.allSymptoms.collectAsState()
                val monitoredSymptomId by syncViewModel.monitoredSymptomId.collectAsState()
                MonitoredSymptomSelector(
                    monitoredSymptomId = monitoredSymptomId,
                    allSymptoms = allSymptoms,
                    onSymptomSelected = { symptomId -> syncViewModel.setMonitoredSymptom(symptomId) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

        } }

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
                is OieUiState.Error   -> ErrorState(state.message) { viewModel.fetchOieData() }
                is OieUiState.Success -> when (activeTab) {
                    ActiveTab.CURRENT -> {
                        val allSymptoms by syncViewModel.allSymptoms.collectAsState()
                        val monitoredSymptomId by syncViewModel.monitoredSymptomId.collectAsState()
                        val monitoredSymptom = allSymptoms.find { it.id == monitoredSymptomId }
                        CurrentTab(
                            state             = state,
                            selectedPreset    = selectedPreset,
                            markedDates       = effectiveMarkedDates,
                            medicationPeriods = if (showMedications) effectiveMedicationPeriods else emptyList(),
                            monitoredSymptom  = monitoredSymptom,
                            station           = selectedStation,
                            useCustomRange    = useCustomRange,
                            customStart       = customStartDate,
                            customEnd         = customEndDate
                        )
                    }
                    ActiveTab.HISTORY -> OieHistoryView(
                        measurements      = state.measurements,
                        markedDates       = effectiveMarkedDates,
                        medicationPeriods = if (showMedications) effectiveMedicationPeriods else emptyList()
                    )
                }
            }
        }
    }
}

@Composable
fun CurrentTab(
    state:             OieUiState.Success,
    selectedPreset:    DateRangePreset,
    markedDates:       Set<String>   = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    monitoredSymptom:  ee.nano.domain.model.SymptomRecord? = null,
    station:           OieStation = OieStation.DEFAULT,
    useCustomRange:    Boolean = false,
    customStart:       String? = null,
    customEnd:         String? = null
) {
    val hasTrendStats = state.sortedIndicatorIds.any { state.stats[it] != null }

    LazyColumn(
        modifier            = Modifier.fillMaxSize(),
        contentPadding      = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SeasonBanner(station = station) }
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
                    monitoredSymptom  = monitoredSymptom
                )
            }
        }

        if (hasTrendStats) {
            item { TrendArrowLegend() }
        }
        
        if (state.measurements.any { it.isForecast }) {
            item {
                ForecastLineLegend()
            }
        }

        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun TrendArrowLegend() {
    val lang = LocalAppLanguage.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = AppStrings.get("legend.trend.title", lang),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TrendLegendItem(OieTrend.UP, AppStrings.get("legend.trend.up", lang))
                TrendLegendItem(OieTrend.DOWN, AppStrings.get("legend.trend.down", lang))
                TrendLegendItem(OieTrend.STABLE, AppStrings.get("legend.trend.stable", lang))
            }
        }
    }
}

@Composable
private fun TrendLegendItem(trend: OieTrend, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TrendArrow(trend = trend)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ForecastLineLegend() {
    val lang = LocalAppLanguage.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Canvas(modifier = Modifier.size(width = 24.dp, height = 4.dp)) {
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                    drawLine(
                        color = Color.Gray.copy(alpha = 0.6f),
                        start = Offset(0f, size.height / 2f),
                        end = Offset(size.width, size.height / 2f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = dashEffect
                    )
                }
                Text(
                    text = AppStrings.get("forecast.label.forecasted", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
