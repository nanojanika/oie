package ee.nano.ui.analysis

import ee.nano.domain.enum.AnalysisViewMode
import ee.nano.domain.enum.AnalysisViewMode.GRAPH
import ee.nano.domain.enum.AnalysisViewMode.TABLE
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.analysis.CsvExportAction.SAVE
import ee.nano.ui.analysis.CsvExportAction.SHARE
import ee.nano.ui.analysis.SaveOutcome.CANCELLED
import ee.nano.ui.analysis.SaveOutcome.FAILED
import ee.nano.ui.analysis.SaveOutcome.SAVED
import ee.nano.ui.common.CheckboxMenuItem
import ee.nano.ui.common.MedicationSelector
import ee.nano.ui.common.MonitoredSymptomSelector
import ee.nano.ui.common.StandardCard
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.common.rememberIsLargeWindow
import ee.nano.ui.common.rememberIsWiderThanTall
import ee.nano.ui.common.rememberWindowHeight
import ee.nano.ui.theme.MedicationBlue
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.platform.testTag
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.indicatorSeriesColor
import ee.nano.ui.theme.sumSeriesColor
import ee.nano.ui.theme.Spacing
import ee.nano.ui.common.outlinedFilterChipBorder

@Composable
fun AnalysisDataContent(
    state: AnalysisScreenState,
    onEvent: (AnalysisEvent) -> Unit,
    viewMode: AnalysisViewMode,
    modifier: Modifier = Modifier
) {
    val uiState = state.data
    val compactHeight = rememberIsCompactHeight()
    val largeWindow = rememberIsLargeWindow()
    LaunchedEffect(largeWindow) { onEvent(AnalysisEvent.WindowSized(largeWindow)) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {

        AnimatedVisibility(
            visible = state.headerExpanded,
            enter   = expandVertically() + fadeIn(),
            exit    = shrinkVertically() + fadeOut()
        ) {
            AnalysisDataControls(state, onEvent)
        }

        AnalysisDataSourceNote(
            uiState  = uiState,
            viewMode = viewMode,
            onRetry  = { onEvent(AnalysisEvent.RetryData) },
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs)
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg),
            contentAlignment = Alignment.Center
        ) {
            Box(modifier = Modifier.fillMaxSize().widthIn(max = 1200.dp)) {
                DataContentArea(
                    uiState      = uiState,
                    viewMode     = viewMode,
                    monitoredSymptomIds = state.monitoredSymptomIds,
                    allSymptoms  = state.allSymptoms + uiState.syncedSymptomRecords,
                    onRetry      = { onEvent(AnalysisEvent.RetryData) },
                    onZoomChange = { onEvent(AnalysisEvent.ZoomChanged(it)) },
                    largeWindow  = largeWindow
                )
            }
        }

        ActionBar(
            onExport    = if (viewMode == TABLE) ({ onEvent(AnalysisEvent.ExportRequested) }) else null,
            modifier    = Modifier.padding(horizontal = 16.dp, vertical = if (compactHeight) 0.dp else 2.dp),
            zoomLevel   = uiState.zoomLevel,
            onZoomIn    = { onEvent(AnalysisEvent.ZoomIn) },
            onZoomOut   = { onEvent(AnalysisEvent.ZoomOut) },
            onZoomReset = { onEvent(AnalysisEvent.ZoomReset) },
            showZoomControls = viewMode == GRAPH,
            compactHeight = compactHeight
        )
    }
    }
}

@Composable
private fun AnalysisDataControls(
    state: AnalysisScreenState,
    onEvent: (AnalysisEvent) -> Unit
) {
    val uiState = state.data
    val lang = LocalAppLanguage.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        FilterChip(
            selected = uiState.showSymptoms,
            border = outlinedFilterChipBorder(selected = uiState.showSymptoms),
            onClick  = { onEvent(AnalysisEvent.ShowSymptomsToggled) },
            label    = { Text(AppStrings.get("pollen.symptoms", lang), style = MaterialTheme.typography.labelSmall) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
            )
        )

        if (uiState.showSymptoms) {
            MonitoredSymptomSelector(
                monitoredSymptomIds = state.monitoredSymptomIds,
                allSymptoms = state.allSymptoms,
                onToggleSymptom = { symptomId -> onEvent(AnalysisEvent.MonitoredSymptomToggled(symptomId)) },
                onClearAll = { onEvent(AnalysisEvent.MonitoredSymptomsCleared) }
            )
        }

        FilterChip(
            selected = uiState.showMedications,
            border = outlinedFilterChipBorder(selected = uiState.showMedications),
            onClick  = { onEvent(AnalysisEvent.ShowMedicationsToggled) },
            label    = { Text("💊 ${AppStrings.get("med.title", lang)}", style = MaterialTheme.typography.labelSmall) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MedicationBlue.copy(alpha = 0.18f),
                selectedLabelColor     = MedicationBlue
            )
        )

        if (uiState.showMedications) {
            MedicationSelector(
                choice = state.medicationChoice,
                onToggleCourse = { onEvent(AnalysisEvent.MedicationCourseToggled(it)) },
                onShowEvery = { onEvent(AnalysisEvent.EveryMedicationCourseShown) }
            )
        }

        IndicatorSelector(
            selectedIds   = uiState.selectedIndicatorIds,
            onToggle      = { onEvent(AnalysisEvent.IndicatorToggled(it)) },
            onSelectAll   = { onEvent(AnalysisEvent.AllIndicatorsSelected) },
            onDeselectAll = { onEvent(AnalysisEvent.AllIndicatorsDeselected) },
            showSum       = uiState.showSumSeries,
            onToggleSum   = { onEvent(AnalysisEvent.ShowSumToggled) }
        )
    }
}

internal fun activeExportKey(state: AnalysisScreenState, lang: AppLanguage): String =
    exportPeople(state, lang).firstOrNull { it.isActive }?.key ?: EXPORT_SELF_KEY

private fun exportPeople(state: AnalysisScreenState, lang: AppLanguage): List<ExportPersonOption> = exportPersonOptions(
    activePerson = state.selectedContext.activePerson,
    profile = state.profile,
    linkedChildren = state.linkedChildren,
    dependents = state.dependents,
    lang = lang
)

@Composable
internal fun AnalysisExportHost(
    viewModel: AnalysisDataViewModel,
    state: AnalysisScreenState,
    sheetOpen: Boolean,
    selectedKeys: Set<String>,
    onSelectedKeysChange: (Set<String>) -> Unit,
    onCloseSheet: () -> Unit
) {
    CsvExportEffects(viewModel)
    if (!sheetOpen) return

    val uiState = state.data
    val lang = LocalAppLanguage.current
    val exportPeople = exportPeople(state, lang)
    val activeExportKey = exportPeople.firstOrNull { it.isActive }?.key ?: EXPORT_SELF_KEY
    val selectedKeys = selectedKeys.ifEmpty { setOf(activeExportKey) }
    val exportKeys = exportKeysToUse(selectedKeys, exportPeople, activeExportKey)
    val selectedNames = exportPeople
        .filter { it.key in selectedKeys }
        .map { it.displayName }
        .ifEmpty { exportPeople.firstOrNull { it.key == activeExportKey }?.let { listOf(it.displayName) } ?: emptyList() }
    val offeredKeys = exportPeople.map { it.key }
    LaunchedEffect(viewModel, uiState.startDate, uiState.endDate, offeredKeys) {
        viewModel.trackExportAllergens(uiState.startDate, uiState.endDate, offeredKeys)
    }
    ExportSetupSheet(
        uiState = uiState,
        people = exportPeople.map { it.copy(hasAllergens = it.key in state.exportAllergenKeys) },
        selectedKeys = selectedKeys,
        selectedNames = selectedNames,
        fileName = remember(uiState.startDate, uiState.endDate, exportKeys, lang, state.profile, state.linkedChildren, state.dependents) {
            viewModel.exportFileName(uiState.startDate, uiState.endDate, exportKeys, lang)
        },
        exportReady = state.exportReadiness.allSynced(exportKeys),
        onTogglePerson = { key ->
            onSelectedKeysChange(
                if (key in selectedKeys) (selectedKeys - key).ifEmpty { setOf(activeExportKey) } else selectedKeys + key
            )
        },
        onDismiss = onCloseSheet,
        onSave = {
            onCloseSheet()
            viewModel.exportCsv(SAVE, lang, exportKeys)
        },
        onShare = {
            onCloseSheet()
            viewModel.exportCsv(SHARE, lang, exportKeys)
        }
    )
}

@Composable
private fun CsvExportEffects(viewModel: AnalysisDataViewModel) {
    val lang = LocalAppLanguage.current
    lateinit var platform: CsvExportPlatform
    fun tell(outcome: SaveOutcome) {
        val (key, long) = saveOutcomeMessageKey(outcome)
        platform.showMessage(AppStrings.get(key, lang), long = long)
    }
    platform = rememberCsvExportPlatform { destination ->
        if (destination == null) {
            viewModel.discardPendingSave()
            tell(CANCELLED)
        } else {
            viewModel.savePendingTo(destination) { saved ->
                if (!saved) {
                    tell(FAILED)
                } else {
                    platform.confirmSaved(destination) { outcome ->
                        viewModel.settleSave(destination, outcome)
                        tell(outcome)
                    }
                }
            }
        }
    }

    LaunchedEffect(viewModel, platform, lang) {
        viewModel.csvExportEvent.collect { event ->
            when (event) {
                is CsvExportEvent.Save -> platform.launchSave(event.payload.fileName)
                is CsvExportEvent.Share -> {
                    val shared = platform.share(
                        contentUri = event.contentUri,
                        subject = AppStrings.get("analysis.csv_subject", lang),
                        chooserTitle = AppStrings.get("analysis.csv_chooser", lang)
                    )
                    val key = if (shared) "analysis.export_share_started" else "analysis.export_share_failed"
                    platform.showMessage(AppStrings.get(key, lang), long = !shared)
                }
                CsvExportEvent.ShareFailed ->
                    platform.showMessage(AppStrings.get("analysis.export_share_failed", lang), long = true)
                CsvExportEvent.Failed ->
                    platform.showMessage(AppStrings.get("analysis.export_failed", lang), long = true)
            }
        }
    }
}

internal fun saveOutcomeMessageKey(outcome: SaveOutcome): Pair<String, Boolean> = when (outcome) {
    SAVED -> "analysis.export_save_success" to false
    CANCELLED -> "analysis.export_save_cancelled" to false
    FAILED -> "analysis.export_save_failed" to true
}

@Composable
internal fun IndicatorSelector(
    selectedIds:   Set<Int>,
    onToggle:      (Int) -> Unit,
    modifier:      Modifier     = Modifier,
    onSelectAll:   () -> Unit   = {},
    onDeselectAll: () -> Unit   = {},
    showSum:       Boolean      = true,
    onToggleSum:   (() -> Unit)? = {}
) {
    val lang = LocalAppLanguage.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val allIndicators = PollenIndicator.entries
    val selCount = allIndicators.count { it.id in selectedIds }
    val label    = if (selCount == allIndicators.size) AppStrings.get("analysis.all_indicators", lang)
                   else AppStrings.getPlural("analysis.indicators_selected_count", allIndicators.size, lang)
                       .replace("{selected}", selCount.toString())
                       .replace("{total}", allIndicators.size.toString())

    Box(modifier = modifier.wrapContentSize(Alignment.TopStart)) {
        FilterChip(
            selected     = selCount > 0,
            border       = outlinedFilterChipBorder(selected = selCount > 0),
            onClick      = { expanded = true },
            label        = { Text(label, style = MaterialTheme.typography.labelSmall) },
            modifier     = Modifier.heightIn(min = 40.dp).testTag(INDICATOR_SELECTOR_TAG),
            trailingIcon = {
                Text(
                    "▼",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        )

        if (expanded) {
            DropdownMenu(
                expanded         = true,
                onDismissRequest = { expanded = false }
            ) {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    DropdownMenuItem(
                        text           = { Text(AppStrings.get("analysis.select_all", lang), style = MaterialTheme.typography.labelSmall) },
                        onClick        = { onSelectAll(); expanded = false },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    )
                    DropdownMenuItem(
                        text           = { Text(AppStrings.get("analysis.deselect_all", lang), style = MaterialTheme.typography.labelSmall) },
                        onClick        = { onDeselectAll(); expanded = false },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    )
                    HorizontalDivider()

                    allIndicators.forEach { ind ->
                        CheckboxMenuItem("${ind.icon} ${ind.displayName(lang)}", ind.id in selectedIds) { onToggle(ind.id) }
                    }

                    if (onToggleSum != null) {
                        HorizontalDivider()
                        CheckboxMenuItem(AppStrings.get("analysis.sum_total", lang), showSum, onClick = onToggleSum)
                    }
                }
            }
        }
    }
}

@Composable
private fun DataContentArea(
    uiState:      AnalysisDataUiState,
    viewMode:     AnalysisViewMode,
    monitoredSymptomIds: Set<Long>,
    allSymptoms:  List<SymptomRecord>,
    onRetry:      () -> Unit,
    onZoomChange: (Float) -> Unit = {},
    largeWindow:  Boolean         = false
) {
    val lang = LocalAppLanguage.current
    val wide          = rememberIsWiderThanTall()
    val compactHeight = rememberIsCompactHeight()
    val windowHeight  = rememberWindowHeight()
    val chartHeight = when {
        largeWindow && wide -> minOf(400.dp, windowHeight / 2)
        largeWindow         -> 320.dp
        compactHeight       -> 260.dp
        else                -> 220.dp
    }
    StandardCard(
        modifier = Modifier
            .widthIn(max = 1200.dp)
            .fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize().padding(Spacing.md)) {
            when {
                uiState.isLoading -> Box(
                    modifier         = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(36.dp),
                        color    = MaterialTheme.colorScheme.primary
                    )
                }

                uiState.loadFailed || (uiState.measuredPollenFailure != null && uiState.measurements.isEmpty()) ->
                    NoChartWithLegend(uiState.selectedIndicatorIds) {
                        Box(
                            modifier         = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 200.dp)
                                .padding(Spacing.lg),
                            contentAlignment = Alignment.Center
                        ) {
                            AnalysisLoadError(
                                titleKey  = "error.title",
                                retryKey  = "error.retry",
                                detailKey = uiState.measuredPollenFailure?.takeUnless { uiState.loadFailed }?.let(::measuredFailureKey),
                                onRetry   = onRetry
                            )
                        }
                    }

                uiState.measurements.isEmpty() -> NoChartWithLegend(uiState.selectedIndicatorIds) {
                    Box(
                        modifier         = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                        ) {
                            Text("📊", fontSize = EmojiSize.EmptyState)
                            Text(
                                text  = AppStrings.get("analysis.no_data_period", lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                viewMode == GRAPH -> {
                    val colorScheme = MaterialTheme.colorScheme
                    val series = buildChartSeries(
                        uiState, lang,
                        seriesColor = colorScheme::indicatorSeriesColor,
                        sumColor    = colorScheme.sumSeriesColor
                    )
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        AnalysisLineChart(
                            series                = series,
                            startDate             = uiState.startDate,
                            endDate               = uiState.endDate,
                            markedDates           = if (uiState.showSymptoms) uiState.healthEventsByDate.keys else emptySet(),
                            symptomSeverityByDate = if (uiState.showSymptoms) uiState.symptomSeverityByDate else emptyMap(),
                            healthEventsByDate    = if (uiState.showSymptoms) uiState.healthEventsByDate else emptyMap(),
                            zoomLevel             = uiState.zoomLevel,
                            showSymptoms          = uiState.showSymptoms,
                            medicationPeriods     = if (uiState.showMedications) uiState.medicationPeriods else emptyList(),
                            monitoredSymptomIds   = monitoredSymptomIds,
                            allSymptoms           = allSymptoms,
                            chartHeight           = chartHeight,
                            onZoomChange          = onZoomChange
                        )
                    }
                }

                else -> AnalysisDataTable(
                    uiState = uiState,
                    monitoredSymptomIds = monitoredSymptomIds,
                    allSymptoms = allSymptoms,
                    largeWindow = largeWindow
                )
            }
        }
    }
}

internal fun buildChartSeries(
    uiState: AnalysisDataUiState,
    lang: AppLanguage,
    seriesColor: (PollenIndicator) -> Color,
    sumColor: Color
): List<ChartSeries> {
    val selectedIndicators = PollenIndicator.entries
        .filter { it.id in uiState.selectedIndicatorIds }
        .sortedBy { it.id }

    val indicatorSeries = selectedIndicators.map { indicator ->
        val relevantMeasurements = uiState.measurements.filter { it.indicator == indicator.id }
        val points = relevantMeasurements
            .groupBy { it.date }
            .mapValues { (_, ms) -> ms.mapNotNull { it.concentration }.maxOrNull() ?: 0f }
            .toList()
            .sortedBy { it.first }

        val forecastDates = relevantMeasurements
            .filter { it.isForecast }
            .map { it.date }
            .toSet()

        ChartSeries(
            indicator = indicator,
            label     = "${indicator.icon} ${indicator.displayName(lang)}",
            points    = points,
            color     = seriesColor(indicator),
            forecastDates = forecastDates
        )
    }

    if (indicatorSeries.size < 2 || !uiState.showSumSeries) return indicatorSeries

    val allDates = indicatorSeries
        .flatMap { s -> s.points.map { it.first } }
        .distinct()
        .sorted()

    val sumPoints = allDates.mapNotNull { date ->
        val total = indicatorSeries.sumOf { s ->
            s.points.toMap()[date]?.toDouble() ?: 0.0
        }.toFloat()
        if (total > 0f) Pair(date, total) else null
    }

    val forecastDatesAll = uiState.measurements
        .filter { it.isForecast }
        .map { it.date }
        .toSet()

    return if (sumPoints.size >= 2) {
        indicatorSeries + ChartSeries(
            indicator = null,
            label     = AppStrings.get("analysis.sum_total", lang),
            points    = sumPoints,
            color     = sumColor,
            forecastDates = forecastDatesAll
        )
    } else {
        indicatorSeries
    }
}

internal const val INDICATOR_SELECTOR_TAG = "indicator-selector"
