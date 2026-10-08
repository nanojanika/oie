package ee.nano.ui.analysis

import ee.nano.domain.enum.AnalysisViewMode
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.SharedSelectionActions
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.common.setStateSaver
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun AnalysisRoute(
    dataViewModel: AnalysisDataViewModel,
    correlationViewModel: CorrelationViewModel,
    timelineViewModel: EffectivenessTimelineViewModel,
    selection: SharedSelectionActions,
    onLanguageChanged: (AppLanguage) -> Unit,
    onOpenDiary: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var exportSheetOpen by rememberSaveable { mutableStateOf(false) }
    var exportPersonKeys by rememberSaveable(saver = setStateSaver<String>()) { mutableStateOf(emptySet<String>()) }

    val uiState by remember(dataViewModel) { dataViewModel.refreshUiState() }.collectAsStateWithLifecycle()
    val correlation by remember(correlationViewModel) { correlationViewModel.refreshFeed(); correlationViewModel.uiState }
        .collectAsStateWithLifecycle()
    val timeline by remember(timelineViewModel) { timelineViewModel.refreshUiState() }.collectAsStateWithLifecycle()
    LifecycleStartEffect(dataViewModel, correlationViewModel, timelineViewModel) {
        dataViewModel.refreshUiState()
        correlationViewModel.refreshFeed()
        timelineViewModel.refreshUiState()
        onStopOrDispose { }
    }

    val lang = LocalAppLanguage.current
    val state = uiState.copy(correlation = correlation, timeline = timeline, selectedTab = selectedTab)
    AnalysisScreen(state = state) { event ->
        when (event) {
            is AnalysisEvent.TabSelected -> selectedTab = event.index
            AnalysisEvent.ExportRequested -> {
                exportPersonKeys = setOf(activeExportKey(state, lang))
                exportSheetOpen = true
            }
            AnalysisEvent.OpenDiary -> onOpenDiary()
            is AnalysisEvent.LanguageChanged -> onLanguageChanged(event.language)
            else -> sendToViewModels(event, dataViewModel, correlationViewModel, timelineViewModel, selection)
        }
    }

    AnalysisExportHost(
        viewModel = dataViewModel,
        state = state,
        sheetOpen = exportSheetOpen,
        selectedKeys = exportPersonKeys,
        onSelectedKeysChange = { exportPersonKeys = it },
        onCloseSheet = { exportSheetOpen = false }
    )
}

private fun sendToViewModels(
    event: AnalysisEvent,
    data: AnalysisDataViewModel,
    correlation: CorrelationViewModel,
    timeline: EffectivenessTimelineViewModel,
    selection: SharedSelectionActions
) {
    when (event) {
        is AnalysisEvent.HeaderExpanded -> data.setHeaderExpanded(event.expanded)
        is AnalysisEvent.PersonSelected -> selection.selectPerson(event.uid)
        is AnalysisEvent.PresetSelected -> selection.selectPreset(event.preset)
        is AnalysisEvent.SharedRangeChanged -> selection.setRange(event.start, event.end, event.useCustom)
        is AnalysisEvent.StationSelected -> selection.selectStation(event.station)
        is AnalysisEvent.ViewModeSelected -> data.setViewMode(event.mode)
        AnalysisEvent.ShowSymptomsToggled -> data.toggleShowSymptoms()
        is AnalysisEvent.MonitoredSymptomToggled -> selection.toggleMonitoredSymptom(event.symptomId)
        AnalysisEvent.MonitoredSymptomsCleared -> selection.clearMonitoredSymptoms()
        AnalysisEvent.ShowMedicationsToggled -> data.toggleShowMedications()
        is AnalysisEvent.IndicatorToggled -> data.toggleIndicator(event.id)
        AnalysisEvent.AllIndicatorsSelected -> data.selectAllIndicators()
        AnalysisEvent.AllIndicatorsDeselected -> data.deselectAllIndicators()
        AnalysisEvent.ShowSumToggled -> data.toggleShowSum()
        AnalysisEvent.ZoomIn -> data.zoomIn()
        AnalysisEvent.ZoomOut -> data.zoomOut()
        AnalysisEvent.ZoomReset -> data.resetZoom()
        is AnalysisEvent.ZoomChanged -> data.setZoom(event.zoom)
        is AnalysisEvent.WindowSized -> data.applyStartZoom(event.largeWindow)
        AnalysisEvent.RetryData -> data.fetchData()
        AnalysisEvent.RetryCorrelation -> correlation.loadCorrelation()
        AnalysisEvent.RetryTimeline -> timeline.retry()
        is AnalysisEvent.TimelineDaySelected -> timeline.selectDay(event.day)
        is AnalysisEvent.EvidenceSelected -> timeline.selectEvidence(event.indicator, event.cohort)
        AnalysisEvent.EvidenceCleared -> timeline.clearEvidenceSelection()
        else -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisScreen(
    state: AnalysisScreenState,
    modifier: Modifier = Modifier,
    onEvent: (AnalysisEvent) -> Unit
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Column(modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection)) {

        AnalysisTopBar(state, scrollBehavior, onEvent)

        AnimatedVisibility(
            visible = state.headerExpanded,
            enter   = expandVertically() + fadeIn(),
            exit    = shrinkVertically() + fadeOut()
        ) {
            SharedContextExpandedControls(
                selectedContext = state.selectedContext,
                profile = state.profile,
                linkedChildren = state.linkedChildren,
                dependents = state.dependents,
                onPersonTargetChanged = { onEvent(AnalysisEvent.PersonSelected(it)) },
                onDateRangePresetChanged = { onEvent(AnalysisEvent.PresetSelected(it)) },
                onSharedDateRangeChanged = { s, e, u -> onEvent(AnalysisEvent.SharedRangeChanged(s, e, u)) },
                onSelectedStationChanged = { onEvent(AnalysisEvent.StationSelected(it)) },
                showPlace = true
            )
        }

        AnalysisTabRow(state.selectedTab, onEvent)

        Box(modifier = Modifier.weight(1f)) {
            when (state.selectedTab) {
                0 -> CorrelationContent(correlation = state.correlation, timeline = state.timeline, onEvent = onEvent)
                1 -> {
                    AnalysisDataContent(state = state, forcedViewMode = AnalysisViewMode.TABLE, onEvent = onEvent)
                }
                2 -> {
                    AnalysisDataContent(state = state, forcedViewMode = AnalysisViewMode.GRAPH, onEvent = onEvent)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnalysisTopBar(
    state: AnalysisScreenState,
    scrollBehavior: TopAppBarScrollBehavior,
    onEvent: (AnalysisEvent) -> Unit
) {
    val lang = LocalAppLanguage.current
    val headerExpanded = state.headerExpanded
    AdaptiveTopBar(
        title = AppStrings.get("analysis.title", lang),
        compactHeight = rememberIsCompactHeight(),
        centerContent = {
            CompactSharedContextSummary(
                selectedContext = state.selectedContext,
                profile = state.profile,
                linkedChildren = state.linkedChildren,
                dependents = state.dependents,
                showPlace = true,
                onExpandControls = { onEvent(AnalysisEvent.HeaderExpanded(true)) }
            )
        },
        actions = {
            IconButton(onClick = { onEvent(AnalysisEvent.HeaderExpanded(!headerExpanded)) }) {
                Icon(
                    imageVector        = if (headerExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (headerExpanded) AppStrings.get("analysis.collapse_header", lang)
                                         else AppStrings.get("analysis.expand_header", lang)
                )
            }
        },
        scrollBehavior = scrollBehavior,
        onLanguageChanged = { onEvent(AnalysisEvent.LanguageChanged(it)) }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnalysisTabRow(selectedTabIndex: Int, onEvent: (AnalysisEvent) -> Unit) {
    val lang = LocalAppLanguage.current
    SecondaryTabRow(
        selectedTabIndex = selectedTabIndex,
        containerColor = MaterialTheme.colorScheme.surface,
        divider = {}
    ) {
        listOf("analysis.overlaps_tab", "analysis.table_tab", "analysis.trends_tab").forEachIndexed { index, key ->
            Tab(
                selected = selectedTabIndex == index,
                onClick = { onEvent(AnalysisEvent.TabSelected(index)) },
                text = { Text(AppStrings.get(key, lang)) }
            )
        }
    }
}
