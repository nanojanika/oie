package ee.nano.ui.analysis

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import ee.nano.domain.enum.AnalysisViewMode
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.UserProfile
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.sync.ExportSyncReadiness
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.DateInputDialog
import ee.nano.ui.common.MonitoredSymptomSelector
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.common.setStateSaver
import ee.nano.ui.diary.medicationCategoryColor
import ee.nano.ui.theme.MedicationBandAlpha
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.MedicationRowAlpha
import ee.nano.ui.theme.isDark
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

import android.content.Intent
import android.content.res.Configuration
import android.widget.Toast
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.InputChip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisDataContent(
    viewModel:    AnalysisDataViewModel,
    syncViewModel: SyncViewModel? = null,
    headerExpanded: Boolean = true,
    forcedViewMode: AnalysisViewMode? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val viewMode = forcedViewMode ?: uiState.viewMode
    val monitoredSymptomIds by syncViewModel?.monitoredSymptomIds?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptySet()) }
    val context = LocalContext.current
    val lang = LocalAppLanguage.current
    val isLandscape = rememberIsLandscape()
    val isTablet = rememberIsActualTablet()
    LaunchedEffect(isTablet) { viewModel.applyStartZoom(isTablet) }
    val allSymptoms by (syncViewModel?.allSymptoms?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyList()) })
    val selectedContext    by syncViewModel?.selectedContext?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(null) }
    val activeProfile      by syncViewModel?.profile?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<UserProfile?>(null) }
    val linkedChildren     by syncViewModel?.linkedChildren?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(emptyList<LinkedChild>()) }
    val dependents         by syncViewModel?.dependents?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(emptyList<DependentPerson>()) }
    val exportPeople = exportPersonOptions(
        activePerson = selectedContext?.activePerson ?: PersonTarget.Self,
        profile = activeProfile,
        linkedChildren = linkedChildren,
        dependents = dependents,
        lang = lang
    )
    val activeExportKey = exportPeople.firstOrNull { it.isActive }?.key ?: EXPORT_SELF_KEY
    var showExportSheet by rememberSaveable { mutableStateOf(false) }
    var selectedExportPersonKeys by rememberSaveable(saver = setStateSaver<String>()) {
        mutableStateOf(setOf(activeExportKey))
    }
    val saveDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val payload = viewModel.pendingSavePayload
        viewModel.pendingSavePayload = null
        if (uri == null) {
            Toast.makeText(context, AppStrings.get("analysis.export_save_cancelled", lang), Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        if (payload == null) {
            Toast.makeText(context, AppStrings.get("analysis.export_save_failed", lang), Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        try {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(payload.csv.toByteArray(Charsets.UTF_8))
            } ?: error("Document provider returned no output stream")
            Toast.makeText(context, AppStrings.get("analysis.export_save_success", lang), Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(context, AppStrings.get("analysis.export_save_failed", lang), Toast.LENGTH_LONG).show()
        }
    }
    val openExportSheet = {
        selectedExportPersonKeys = setOf(activeExportKey)
        showExportSheet = true
    }

    LaunchedEffect(Unit) {
        viewModel.csvExportEvent.collect { event ->
            when (event) {
                is CsvExportEvent.Save -> {
                    viewModel.pendingSavePayload = event.payload
                    saveDocumentLauncher.launch(event.payload.fileName)
                }
                is CsvExportEvent.Share -> try {
                    val payload = event.payload
                    val file = File(context.cacheDir, payload.fileName)
                    file.writeText(payload.csv)
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/csv"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, AppStrings.get("analysis.csv_subject", lang))
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, AppStrings.get("analysis.csv_chooser", lang)))
                    Toast.makeText(context, AppStrings.get("analysis.export_share_started", lang), Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(context, AppStrings.get("analysis.export_share_failed", lang), Toast.LENGTH_LONG).show()
                }
                CsvExportEvent.Failed ->
                    Toast.makeText(context, AppStrings.get("analysis.export_failed", lang), Toast.LENGTH_LONG).show()
            }
        }
    }

    LaunchedEffect(selectedContext?.station) {
        val station = selectedContext?.station
        if (station != null && station != uiState.selectedStation) {
            viewModel.setStation(station)
        }
    }

    LaunchedEffect(selectedContext?.dateRange) {
        val range = selectedContext?.dateRange
        if (range?.isComplete == true && (range.startIso != uiState.startDate || range.endIso != uiState.endDate)) {
            viewModel.setDateRange(range.startIso.orEmpty(), range.endIso.orEmpty())
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {

        AnimatedVisibility(
            visible = headerExpanded,
            enter   = expandVertically() + fadeIn(),
            exit    = shrinkVertically() + fadeOut()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (forcedViewMode == null) {
                        SingleChoiceSegmentedButtonRow {
                            SegmentedButton(
                                selected = uiState.viewMode == AnalysisViewMode.GRAPH,
                                onClick  = { viewModel.setViewMode(AnalysisViewMode.GRAPH) },
                                shape    = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                icon     = {}
                            ) { Icon(Icons.Filled.ShowChart, AppStrings.get("analysis.graph", lang), Modifier.size(16.dp)) }
                            SegmentedButton(
                                selected = uiState.viewMode == AnalysisViewMode.TABLE,
                                onClick  = { viewModel.setViewMode(AnalysisViewMode.TABLE) },
                                shape    = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                icon     = {}
                            ) { Icon(Icons.Filled.BarChart, AppStrings.get("analysis.table", lang), Modifier.size(16.dp)) }
                        }
                    }

                    FilterChip(
                        selected = uiState.showSymptoms,
                        onClick  = { viewModel.toggleShowSymptoms() },
                        label    = { Text(AppStrings.get("oie.symptoms", lang), style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )

                    if (uiState.showSymptoms) {
                        MonitoredSymptomSelector(
                            monitoredSymptomIds = monitoredSymptomIds,
                            allSymptoms = allSymptoms,
                            onToggleSymptom = { symptomId -> 
                                syncViewModel?.toggleMonitoredSymptom(symptomId)
                            },
                            onClearAll = { syncViewModel?.clearMonitoredSymptoms() }
                        )
                    }

                    FilterChip(
                        selected = uiState.showMedications,
                        onClick  = { viewModel.toggleShowMedications() },
                        label    = { Text("💊 ${AppStrings.get("med.title", lang)}", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MedicationBlue.copy(alpha = 0.18f),
                            selectedLabelColor     = MedicationBlue
                        )
                    )

                    IndicatorSelector(
                        selectedIds   = uiState.selectedIndicatorIds,
                        onToggle      = { viewModel.toggleIndicator(it) },
                        onSelectAll   = { viewModel.selectAllIndicators() },
                        onDeselectAll = { viewModel.deselectAllIndicators() },
                        showSum       = uiState.showSumSeries,
                        onToggleSum   = { viewModel.toggleShowSum() }
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(modifier = Modifier.fillMaxSize().widthIn(max = 1200.dp)) {
                DataContentArea(
                    uiState      = uiState,
                    viewMode     = viewMode,
                    monitoredSymptomIds = monitoredSymptomIds,
                    allSymptoms  = allSymptoms + uiState.syncedSymptomRecords,
                    onRetry      = { viewModel.fetchData() },
                    onZoomChange = { viewModel.setZoom(it) },
                    isTablet     = isTablet
                )
            }
        }

        ActionBar(
            onExport    = if (viewMode == AnalysisViewMode.TABLE) openExportSheet else null,
            modifier    = Modifier.padding(horizontal = 16.dp, vertical = if (isLandscape) 0.dp else 2.dp),
            zoomLevel   = uiState.zoomLevel,
            onZoomIn    = { viewModel.zoomIn() },
            onZoomOut   = { viewModel.zoomOut() },
            onZoomReset = { viewModel.resetZoom() },
            showZoomControls = viewMode == AnalysisViewMode.GRAPH,
            isLandscape = isLandscape
        )
    }
    }

    if (showExportSheet) {
        val exportKeys = exportKeysToUse(selectedExportPersonKeys, exportPeople, activeExportKey)
        val exportSyncReadiness = rememberExportSyncReadiness(syncViewModel)
        val selectedNames = exportPeople
            .filter { it.key in selectedExportPersonKeys }
            .map { it.displayName }
            .ifEmpty { exportPeople.firstOrNull { it.key == activeExportKey }?.let { listOf(it.displayName) } ?: emptyList() }
        ExportSetupSheet(
            uiState = uiState,
            people = exportPeople,
            selectedKeys = selectedExportPersonKeys,
            selectedNames = selectedNames,
            exportReady = exportSyncReadiness.allSynced(exportKeys),
            onTogglePerson = { key ->
                selectedExportPersonKeys = if (key in selectedExportPersonKeys) {
                    (selectedExportPersonKeys - key).ifEmpty { setOf(activeExportKey) }
                } else {
                    selectedExportPersonKeys + key
                }
            },
            onDismiss = { showExportSheet = false },
            onSave = {
                showExportSheet = false
                viewModel.exportCsv(CsvExportAction.SAVE, lang, exportKeys)
            },
            onShare = {
                showExportSheet = false
                viewModel.exportCsv(CsvExportAction.SHARE, lang, exportKeys)
            }
        )
    }
}

@Composable
private fun rememberExportSyncReadiness(syncViewModel: SyncViewModel?): ExportSyncReadiness {
    if (syncViewModel == null) return ExportSyncReadiness()
    val uid by syncViewModel.currentUid.collectAsStateWithLifecycle()
    val parentsSettled by syncViewModel.linkedParentsSettled.collectAsStateWithLifecycle()
    val hasParents by syncViewModel.hasLinkedParents.collectAsStateWithLifecycle()
    val childrenLoaded by syncViewModel.linkedChildrenLoaded.collectAsStateWithLifecycle()
    val dependentsSettled by syncViewModel.dependentsSettled.collectAsStateWithLifecycle()
    val settled by syncViewModel.settledListenerKeys.collectAsStateWithLifecycle()
    return ExportSyncReadiness(
        signedIn = uid != null,
        linkedParentsSettled = parentsSettled,
        hasLinkedParents = hasParents,
        linkedChildrenLoaded = childrenLoaded,
        dependentsSettled = dependentsSettled,
        settledListenerKeys = settled
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IndicatorSelector(
    selectedIds:   Set<Int>,
    onToggle:      (Int) -> Unit,
    onSelectAll:   () -> Unit   = {},
    onDeselectAll: () -> Unit   = {},
    showSum:       Boolean      = true,
    onToggleSum:   () -> Unit   = {}
) {
    val lang = LocalAppLanguage.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val allIndicators = OieIndicator.entries
    val selCount = allIndicators.count { it.id in selectedIds }
    val label    = if (selCount == allIndicators.size) AppStrings.get("analysis.all_indicators", lang)
                   else AppStrings.get("analysis.indicators_selected_count", lang)
                       .replace("{selected}", selCount.toString())
                       .replace("{total}", allIndicators.size.toString())

    Box(modifier = Modifier.wrapContentSize(Alignment.TopStart)) {
        FilterChip(
            selected     = selCount > 0,
            onClick      = { expanded = true },
            label        = { Text(label, style = MaterialTheme.typography.labelSmall) },
            modifier     = Modifier.height(40.dp),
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
                        val isSelected = ind.id in selectedIds
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment     = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked         = isSelected,
                                        onCheckedChange = null,
                                        modifier        = Modifier.size(18.dp)
                                    )
                                    Text(
                                        "${ind.icon} ${ind.displayName(lang)}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            },
                            onClick        = { onToggle(ind.id) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }

                    HorizontalDivider()
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment     = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked         = showSum,
                                    onCheckedChange = null,
                                    modifier        = Modifier.size(18.dp)
                                )
                                Text(AppStrings.get("analysis.sum_total", lang), style = MaterialTheme.typography.labelSmall)
                            }
                        },
                        onClick        = { onToggleSum() },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    )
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
    allSymptoms:  List<ee.nano.domain.model.SymptomRecord>,
    onRetry:      () -> Unit,
    onZoomChange: (Float) -> Unit = {},
    isTablet:     Boolean         = false
) {
    val lang = LocalAppLanguage.current
    val isLandscapeLocal = rememberIsLandscape()
    val chartHeight = when {
        isTablet && isLandscapeLocal -> 400.dp
        isTablet                     -> 320.dp
        isLandscapeLocal             -> 260.dp
        else                         -> 220.dp
    }
    Card(
        modifier  = Modifier
            .widthIn(max = 1200.dp)
            .fillMaxSize(),
        shape     = MaterialTheme.shapes.medium,
        colors    = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize().padding(12.dp)) {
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

                uiState.loadFailed -> Box(
                    modifier         = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text  = AppStrings.get("error.title", lang),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        TextButton(onClick = onRetry) { Text(AppStrings.get("error.retry", lang)) }
                    }
                }

                uiState.measurements.isEmpty() -> Box(
                    modifier         = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("📊", fontSize = 36.sp)
                        Text(
                            text  = AppStrings.get("analysis.no_data_period", lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                viewMode == AnalysisViewMode.GRAPH -> {
                    val sumColor = if (MaterialTheme.colorScheme.isDark) SumSeriesColorDark else SumSeriesColor
                    val series = buildChartSeries(uiState, lang, sumColor)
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
                    isTablet = isTablet
                )
            }
        }
    }
}

private val SumSeriesColor     = Color(0xFF424242)
private val SumSeriesColorDark = Color(0xFFBDBDBD)

private fun buildChartSeries(
    uiState: AnalysisDataUiState,
    lang: ee.nano.util.AppLanguage = ee.nano.util.AppLanguage.ET,
    sumColor: Color = SumSeriesColor
): List<ChartSeries> {
    val selectedIndicators = OieIndicator.entries
        .filter { it.id in uiState.selectedIndicatorIds }
        .sortedBy { it.id }

    val indicatorSeries = selectedIndicators.mapIndexed { idx, indicator ->
        val relevantMeasurements = uiState.measurements.filter { it.indicator == indicator.id }
        val points = relevantMeasurements
            .groupBy { it.measured.take(10) }
            .mapValues { (_, ms) -> ms.mapNotNull { it.value.toFloatOrNull() }.maxOrNull() ?: 0f }
            .toList()
            .sortedBy { it.first }

        val forecastDates = relevantMeasurements
            .filter { it.isForecast }
            .map { it.measured.take(10) }
            .toSet()

        ChartSeries(
            indicator = indicator,
            label     = "${indicator.icon} ${indicator.displayName(lang)}",
            points    = points,
            color     = IndicatorSeriesColors[idx % IndicatorSeriesColors.size],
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
        .map { it.measured.take(10) }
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
