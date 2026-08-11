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
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.DateInputDialog
import ee.nano.ui.common.MonitoredSymptomSelector
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.SymptomMarkX
import ee.nano.ui.diary.medicationCategoryColor
import ee.nano.ui.theme.MedicationBandAlpha
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.MedicationRowAlpha
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

import ee.nano.domain.model.DailyEffectiveness
import ee.nano.ui.analysis.components.DailySummaryBottomSheet
import ee.nano.ui.analysis.components.EffectivenessTimeline
import ee.nano.ui.analysis.EffectivenessTimelineViewModel
import org.koin.androidx.compose.koinViewModel
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.dp

import android.content.Intent
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import java.util.Calendar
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisDataContent(
    viewModel:    AnalysisDataViewModel,
    syncViewModel: SyncViewModel? = null,
    headerExpanded: Boolean = true,
    forcedViewMode: AnalysisViewMode? = null
) {
    val uiState by viewModel.uiState.collectAsState()
    val viewMode = forcedViewMode ?: uiState.viewMode
    val monitoredSymptomIds by syncViewModel?.monitoredSymptomIds?.collectAsState() ?: remember { mutableStateOf(emptySet()) }
    val context = LocalContext.current
    val lang = LocalAppLanguage.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isTablet = rememberIsActualTablet()
    val selectedDay = remember { mutableStateOf<DailyEffectiveness?>(null) }
    val onDaySelected: (DailyEffectiveness) -> Unit = { selectedDay.value = it }
    val allSymptoms by (syncViewModel?.allSymptoms?.collectAsState() ?: remember { mutableStateOf(emptyList()) })
    val selectedContext    by syncViewModel?.selectedContext?.collectAsState()
        ?: remember { mutableStateOf(null) }
    val activeProfile      by syncViewModel?.activeProfile?.collectAsState()
        ?: remember { mutableStateOf<UserProfile?>(null) }
    val linkedChildren     by syncViewModel?.linkedChildren?.collectAsState()
        ?: remember { mutableStateOf(emptyList<LinkedChild>()) }
    val dependents         by syncViewModel?.dependents?.collectAsState()
        ?: remember { mutableStateOf(emptyList<DependentPerson>()) }
    val exportPeople = exportPersonOptions(
        activePerson = selectedContext?.activePerson ?: PersonTarget.Self,
        profile = activeProfile,
        linkedChildren = linkedChildren,
        dependents = dependents
    )
    val activeExportKey = exportPeople.firstOrNull { it.isActive }?.key ?: EXPORT_SELF_KEY
    var showExportSheet by remember { mutableStateOf(false) }
    var selectedExportPersonKeys by remember { mutableStateOf(setOf(activeExportKey)) }
    var pendingSavePayload by remember { mutableStateOf<CsvExportPayload?>(null) }
    val saveDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val payload = pendingSavePayload
        pendingSavePayload = null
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
            val payload = event.payload
            when (event) {
                is CsvExportEvent.Save -> {
                    pendingSavePayload = payload
                    saveDocumentLauncher.launch(payload.fileName)
                }
                is CsvExportEvent.Share -> try {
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

    Column(modifier = Modifier.fillMaxSize()) {

        val timelineViewModel: EffectivenessTimelineViewModel = koinViewModel()
        val timelineUiState by timelineViewModel.uiState.collectAsState()
        EffectivenessTimeline(
            uiState = timelineUiState,
            onRetry = { timelineViewModel.retry() },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .heightIn(min = 120.dp),
            onDayClick = onDaySelected
        )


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
                    allSymptoms  = allSymptoms,
                    onRetry      = { viewModel.fetchData() },
                    onDayClick   = onDaySelected,
                    onZoomChange = { viewModel.setZoom(it) },
                    isTablet     = isTablet
                )
            }
        }

        ActionBar(
            onExport    = openExportSheet,
            modifier    = Modifier.padding(horizontal = 16.dp, vertical = if (isLandscape) 0.dp else 2.dp),
            zoomLevel   = uiState.zoomLevel,
            onZoomIn    = { viewModel.zoomIn() },
            onZoomOut   = { viewModel.zoomOut() },
            onZoomReset = { viewModel.resetZoom() },
            showZoomControls = viewMode == AnalysisViewMode.GRAPH,
            isLandscape = isLandscape
        )
    }

    if (showExportSheet) {
        val selectedNames = exportPeople
            .filter { it.key in selectedExportPersonKeys }
            .map { it.displayName }
            .ifEmpty { exportPeople.firstOrNull { it.key == activeExportKey }?.let { listOf(it.displayName) } ?: emptyList() }
        ExportSetupSheet(
            uiState = uiState,
            people = exportPeople,
            selectedKeys = selectedExportPersonKeys,
            selectedNames = selectedNames,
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
                viewModel.exportCsv(CsvExportAction.SAVE, lang, selectedNames)
            },
            onShare = {
                showExportSheet = false
                viewModel.exportCsv(CsvExportAction.SHARE, lang, selectedNames)
            }
        )
    }

    if (selectedDay.value != null) {
        DailySummaryBottomSheet(
            dayData = selectedDay.value,
            onDismissRequest = { selectedDay.value = null }
        )
    }
}

private const val EXPORT_SELF_KEY = "self"

private data class ExportPersonOption(
    val key: String,
    val displayName: String,
    val isActive: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportSetupSheet(
    uiState: AnalysisDataUiState,
    people: List<ExportPersonOption>,
    selectedKeys: Set<String>,
    selectedNames: List<String>,
    onTogglePerson: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var showAdvanced by remember { mutableStateOf(false) }
    val fileName = ExportCsvUseCase.suggestFileName(
        DateRange.of(uiState.startDate, uiState.endDate),
        selectedNames
    )
    val period = "${DateUtils.isoToDisplay(uiState.startDate)} - ${DateUtils.isoToDisplay(uiState.endDate)}"
    val peopleLabel = selectedNames.joinToString(", ").ifBlank { AppStrings.get("child_filter.own", lang) }
    val groups = listOf(
        AppStrings.get("analysis.export_group_oie", lang),
        AppStrings.get("analysis.export_group_health", lang),
        AppStrings.get("analysis.export_group_med_periods", lang),
        AppStrings.get("analysis.export_group_med_taken", lang)
    ).joinToString(", ")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = AppStrings.get("analysis.export_setup_title", lang),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                )
            ) {
                Text(
                    text = AppStrings.get("analysis.export_privacy", lang),
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = AppStrings.get("analysis.export_preview_cd", lang)
                    },
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExportPreviewRow(AppStrings.get("context.person", lang), peopleLabel)
                ExportPreviewRow(AppStrings.get("context.period", lang), period)
                ExportPreviewRow(AppStrings.get("context.place", lang), uiState.selectedStation.name(lang))
                ExportPreviewRow(AppStrings.get("analysis.export_groups", lang), groups)
                ExportPreviewRow(AppStrings.get("analysis.export_filename", lang), fileName)
            }
            if (people.size > 1) {
                TextButton(onClick = { showAdvanced = !showAdvanced }) {
                    Text(
                        if (showAdvanced) {
                            AppStrings.get("analysis.export_hide_advanced", lang)
                        } else {
                            AppStrings.get("analysis.export_show_advanced", lang)
                        }
                    )
                }
                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        people.forEach { person ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = person.key in selectedKeys,
                                    onCheckedChange = { onTogglePerson(person.key) }
                                )
                                Text(
                                    text = if (person.isActive) {
                                        "${person.displayName} (${AppStrings.get("analysis.export_active_person", lang)})"
                                    } else {
                                        person.displayName
                                    },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }
            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ExportSaveButton(onSave, Modifier.weight(1f))
                    ExportShareButton(onShare, Modifier.weight(1f))
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ExportSaveButton(onSave, Modifier.fillMaxWidth())
                    ExportShareButton(onShare, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun ExportPreviewRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(112.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ExportSaveButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    Button(
        onClick = onClick,
        modifier = modifier.semantics {
            contentDescription = AppStrings.get("analysis.export_save_cd", lang)
        }
    ) {
        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(AppStrings.get("analysis.export_save", lang))
    }
}

@Composable
private fun ExportShareButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.semantics {
            contentDescription = AppStrings.get("analysis.export_share_cd", lang)
        }
    ) {
        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(AppStrings.get("analysis.export_share", lang))
    }
}

private fun exportPersonOptions(
    activePerson: PersonTarget,
    profile: UserProfile?,
    linkedChildren: List<LinkedChild>,
    dependents: List<DependentPerson>
): List<ExportPersonOption> {
    val selfName = listOfNotNull(profile?.avatar, profile?.nickname?.ifBlank { null })
        .joinToString(" ")
        .ifBlank { "Minu" }
    val options = mutableListOf(
        ExportPersonOption(EXPORT_SELF_KEY, selfName, activePerson == PersonTarget.Self)
    )
    linkedChildren.forEach { child ->
        val key = "child:${child.uid}"
        options += ExportPersonOption(
            key = key,
            displayName = "${child.avatar} ${child.nickname}",
            isActive = activePerson == PersonTarget.LinkedChild(child.uid)
        )
    }
    dependents.forEach { dependent ->
        val key = "dependent:${dependent.id}"
        options += ExportPersonOption(
            key = key,
            displayName = "${dependent.avatar} ${dependent.nickname}",
            isActive = activePerson == PersonTarget.ManagedDependent(dependent.id)
        )
    }
    return options.sortedByDescending { it.isActive }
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
    var expanded by remember { mutableStateOf(false) }
    val allIndicators = OieIndicator.entries
    val selCount = allIndicators.count { it.id in selectedIds }
    val label    = if (selCount == allIndicators.size) AppStrings.get("analysis.all_indicators", lang)
                   else "$selCount/${allIndicators.size} ${if (lang == ee.nano.util.AppLanguage.EN) "indicators" else "indikaatorit"}"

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
    onDayClick:   (ee.nano.domain.model.DailyEffectiveness) -> Unit = {},
    onZoomChange: (Float) -> Unit = {},
    isTablet:     Boolean         = false
) {
    val lang = LocalAppLanguage.current
    val isLandscapeLocal = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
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

                uiState.errorMessage != null -> Box(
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
                    val series = buildChartSeries(uiState, lang)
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
                    onDayClick = onDayClick,
                    isTablet = isTablet
                )
            }
        }
    }
}

private fun buildChartSeries(uiState: AnalysisDataUiState, lang: ee.nano.util.AppLanguage = ee.nano.util.AppLanguage.ET): List<ChartSeries> {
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

        val firstForecastDate = relevantMeasurements
            .filter { it.isForecast }
            .minOfOrNull { it.measured.take(10) }

        ChartSeries(
            indicator = indicator,
            label     = "${indicator.icon} ${indicator.displayName(lang)}",
            points    = points,
            color     = IndicatorSeriesColors[idx % IndicatorSeriesColors.size],
            forecastStartDate = firstForecastDate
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

    val firstForecastDateAll = uiState.measurements
        .filter { it.isForecast }
        .minOfOrNull { it.measured.take(10) }

    return if (sumPoints.size >= 2) {
        indicatorSeries + ChartSeries(
            indicator = null,
            label     = AppStrings.get("analysis.sum_total", lang),
            points    = sumPoints,
            color     = Color(0xFF424242),
            forecastStartDate = firstForecastDateAll
        )
    } else {
        indicatorSeries
    }
}

@Composable
private fun AnalysisDataTable(
    uiState: AnalysisDataUiState,
    monitoredSymptomIds: Set<Long>,
    allSymptoms: List<ee.nano.domain.model.SymptomRecord>,
    onDayClick: (DailyEffectiveness) -> Unit = {},
    isTablet: Boolean = false
) {
    val lang = LocalAppLanguage.current
    val selectedIndicators = OieIndicator.entries
        .filter { it.id in uiState.selectedIndicatorIds }
        .sortedBy { it.id }

    val monitoredSymptomIds = monitoredSymptomIds.toList().sorted()
    val symptomsById = allSymptoms.associateBy { it.id }

    val byDate = mutableMapOf<String, MutableMap<Int, Float>>()
    uiState.measurements.forEach { m ->
        val date = m.measured.take(10)
        byDate.getOrPut(date) { mutableMapOf() }[m.indicator] = m.value.toFloatOrNull() ?: 0f
    }
    val sortedDates = DateUtils.generateDateSequence(uiState.startDate, uiState.endDate).toList()

    val cellFontSize  = if (isTablet) 14.sp else 12.sp
    val cellPadding   = if (isTablet) 6.dp else 4.dp
    val dateColWidth  = if (isTablet) 96.dp  else 72.dp
    val dataCellWidth = if (isTablet) 100.dp else 80.dp
    val rowMinHeight  = if (isTablet) 48.dp  else 0.dp

    val sumByDate: Map<String, Float> = sortedDates.associateWith { date ->
        selectedIndicators.sumOf { ind ->
            byDate[date]?.get(ind.id)?.toDouble() ?: 0.0
        }.toFloat()
    }

    val hScrollState = rememberScrollState()

    val headerBg  = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f)
    val evenRowBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)

    Column(modifier = Modifier.fillMaxSize()) {

        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .background(headerBg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StickyCell(
                text     = AppStrings.get("csv.date_header", lang),
                width    = dateColWidth,
                isHeader = true,
                fontSize = cellFontSize,
                padding  = cellPadding
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(hScrollState)
            ) {
                selectedIndicators.forEach { ind ->
                    StickyCell(
                        text     = "${ind.icon} ${ind.displayName(lang)}",
                        width    = dataCellWidth,
                        isHeader = true,
                        fontSize = cellFontSize,
                        padding  = cellPadding
                    )
                }
                if (uiState.showSumSeries) {
                    StickyCell(
                        text     = AppStrings.get("analysis.sum_total", lang),
                        width    = dataCellWidth,
                        isHeader = true,
                        isBold   = true,
                        fontSize = cellFontSize,
                        padding  = cellPadding
                    )
                }
                if (uiState.showMedications) {
                    StickyCell(
                        text     = "💊 ${AppStrings.get("csv.medication_header", lang)}",
                        width    = dataCellWidth * 1.5f,
                        isHeader = true,
                        fontSize = cellFontSize,
                        padding  = cellPadding
                    )
                }
                if (uiState.showSymptoms) {
                    if (monitoredSymptomIds.isEmpty()) {
                        Row(
                            modifier          = Modifier
                                .padding(horizontal = cellPadding, vertical = cellPadding / 2)
                                .width(dataCellWidth),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            SymptomMarkX(fontSize = cellFontSize)
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text       = AppStrings.get("csv.enesetunne_header", lang),
                                style      = MaterialTheme.typography.bodySmall,
                                fontSize   = cellFontSize,
                                fontWeight = FontWeight.SemiBold,
                                color      = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines   = 2,
                                textAlign  = TextAlign.Center
                            )
                        }
                        StickyCell(
                            text     = AppStrings.get("csv.symptoms_detail_header", lang),
                            width    = dataCellWidth * 1.5f,
                            isHeader = true,
                            fontSize = cellFontSize,
                            padding  = cellPadding
                        )
                    } else {
                        monitoredSymptomIds.forEach { id ->
                            if (id == -1L) {
                                Row(
                                    modifier          = Modifier
                                        .padding(horizontal = cellPadding, vertical = cellPadding / 2)
                                        .width(dataCellWidth),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    SymptomMarkX(fontSize = cellFontSize)
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        text       = AppStrings.get("csv.enesetunne_header", lang),
                                        style      = MaterialTheme.typography.bodySmall,
                                        fontSize   = cellFontSize,
                                        fontWeight = FontWeight.SemiBold,
                                        color      = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines   = 2,
                                        textAlign  = TextAlign.Center
                                    )
                                }
                            } else {
                                val s = symptomsById[id]
                                StickyCell(
                                    text     = "${s?.icon ?: ""} ${AppStrings.translateSymptomName(s?.nameEt ?: "", lang)}",
                                    width    = dataCellWidth,
                                    isHeader = true,
                                    fontSize = cellFontSize,
                                    padding  = cellPadding
                                )
                            }
                        }
                    }
                }
                if (uiState.showSymptoms) {
                    StickyCell(
                        text     = AppStrings.get("analysis.allergies_header", lang),
                        width    = dataCellWidth * 1.5f,
                        isHeader = true,
                        fontSize = cellFontSize,
                        padding  = cellPadding
                    )
                }
            }
        }
        if (isTablet) {
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) { sortedDates.forEachIndexed { rowIdx, date ->
            val isForecastRow = uiState.measurements.any { it.measured.take(10) == date && it.isForecast }
            val hasSym = uiState.showSymptoms && (date in uiState.symptomMarkedDates || uiState.symptomIdsByDate[date]?.isNotEmpty() == true)
            val symptomSev: Int? = when {
                !hasSym -> null
                uiState.symptomSeverityByDate.containsKey(date) -> uiState.symptomSeverityByDate[date]
                else -> -1
            }
            val hasMed = uiState.showMedications && uiState.medicationPeriods.any { it.isActiveOnDate(date) }
            val rowBg = when {
                isForecastRow      -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.20f)
                symptomSev != null -> when {
                    symptomSev < 0     -> Color(0xFFE53935).copy(alpha = 0.08f)
                    symptomSev in 0..3 -> Color(0xFF66BB6A).copy(alpha = 0.15f)
                    symptomSev in 4..6 -> Color(0xFFFFA726).copy(alpha = 0.15f)
                    else               -> Color(0xFFE53935).copy(alpha = 0.15f)
                }
                hasMed          -> MedicationBlue.copy(alpha = MedicationRowAlpha)
                rowIdx % 2 == 0 -> evenRowBg
                else            -> Color.Transparent
            }

            Row(
                modifier          = Modifier
                    .fillMaxWidth()
                    .heightIn(min = rowMinHeight)
                    .background(rowBg)
                    .clickable {
                        val hasSym = uiState.showSymptoms && (date in uiState.symptomMarkedDates || uiState.symptomIdsByDate[date]?.isNotEmpty() == true)
                        val hasMed = uiState.showMedications && uiState.medicationPeriods.any { it.isActiveOnDate(date) }
                        
                        val dominant = uiState.measurements
                            .filter { it.measured.take(10) == date }
                            .maxByOrNull { it.value.replace(',', '.').toFloatOrNull() ?: 0f }
                        
                        onDayClick(DailyEffectiveness(
                            date = date,
                            dominantOie = dominant?.let { ee.nano.domain.enum.OieIndicator.fromId(it.indicator) },
                            oieSeverity = dominant?.let { OieSeverity.fromValue(it.value.replace(',', '.')) } ?: OieSeverity.NONE,
                            hasSymptoms = hasSym,
                            symptoms = uiState.symptomIdsByDate[date]?.mapNotNull { id -> allSymptoms.find { it.id == id }?.nameEt } ?: emptyList(),
                            takenMedication = hasMed,
                            medications = uiState.medicationPeriods.filter { it.isActiveOnDate(date) }.map { it.medicationName }
                        ))
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                StickyCell(
                    text     = DateUtils.isoToDisplay(date),
                    subText  = if (isForecastRow) AppStrings.get("forecast.label.forecasted", lang) else null,
                    width    = dateColWidth,
                    fontSize = cellFontSize,
                    padding  = cellPadding,
                    color    = if (isForecastRow) MaterialTheme.colorScheme.secondary else null
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(hScrollState)
                ) {
                    selectedIndicators.forEach { ind ->
                        val v           = byDate[date]?.get(ind.id)
                        val oieLevel = v?.let { OieSeverity.fromValue(it.toString()) }
                        StickyCell(
                            text     = if (v != null && v > 0f) "%.0f".format(v) else "–",
                            width    = dataCellWidth,
                            color    = oieLevel?.color?.copy(alpha = 0.85f),
                            fontSize = cellFontSize,
                            padding  = cellPadding
                        )
                    }
                    if (uiState.showSumSeries) {
                        val sum = sumByDate[date] ?: 0f
                        StickyCell(
                            text     = if (sum > 0f) "%.0f".format(sum) else "–",
                            width    = dataCellWidth,
                            isBold   = true,
                            fontSize = cellFontSize,
                            padding  = cellPadding
                        )
                    }
                    if (uiState.showMedications) {
                        val activeMeds = uiState.medicationPeriods.filter { it.isActiveOnDate(date) }
                        Box(
                            modifier         = Modifier
                                .padding(horizontal = cellPadding, vertical = cellPadding / 2)
                                .width(dataCellWidth * 1.5f),
                            contentAlignment = Alignment.Center
                        ) {
                            if (activeMeds.isEmpty()) {
                                Text(
                                    text      = "–",
                                    style     = MaterialTheme.typography.bodySmall,
                                    fontSize  = cellFontSize,
                                    color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                                    textAlign = TextAlign.Center
                                )
                            } else {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    activeMeds.forEach { med ->
                                        val medColor = medicationCategoryColor(med.category, med.medicationName)
                                        val displayName = AppStrings.translateMedicationName(med.medicationName, lang)
                                        Text(
                                            text      = displayName,
                                            style     = MaterialTheme.typography.bodySmall,
                                            fontSize  = cellFontSize,
                                            color     = medColor.copy(alpha = 0.85f),
                                            maxLines  = 1,
                                            overflow  = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                if (uiState.showSymptoms) {
                    if (monitoredSymptomIds.isEmpty()) {
                        val isMarked = date in uiState.symptomMarkedDates
                        val symptomText = if (isMarked) "❌" else "–"
                        StickyCell(
                            text     = symptomText,
                            width    = dataCellWidth,
                            color    = if (isMarked) Color(0xFFE53935) else null,
                            isBold   = isMarked,
                            fontSize = if (isMarked) (cellFontSize.value * 1.2f).sp else cellFontSize,
                            padding  = cellPadding
                        )
                        val event = uiState.healthEventsByDate[date]
                        val symptomIds = event?.symptomIds.orEmpty()
                        val icons = symptomIds.mapNotNull { id -> allSymptoms.find { it.id == id }?.icon }
                        val iconText = if (icons.isEmpty()) "–" else icons.joinToString(" ")
                        StickyCell(
                            text = iconText,
                            width = dataCellWidth * 1.5f,
                            color = if (icons.isNotEmpty()) MaterialTheme.colorScheme.tertiary else null,
                            fontSize = (cellFontSize.value * 1.3f).sp,
                            padding = cellPadding
                        )
                    } else {
                        val presentIds = uiState.symptomIdsByDate[date].orEmpty()
                        monitoredSymptomIds.forEach { id ->
                            if (id == -1L) {
                                val isMarked = date in uiState.symptomMarkedDates
                                val symptomText = if (isMarked) "❌" else "–"
                                StickyCell(
                                    text     = symptomText,
                                    width    = dataCellWidth,
                                    color    = if (isMarked) Color(0xFFE53935) else null,
                                    isBold   = isMarked,
                                    fontSize = if (isMarked) (cellFontSize.value * 1.2f).sp else cellFontSize,
                                    padding  = cellPadding
                                )
                            } else {
                                val isPresent = id in presentIds
                                val s = symptomsById[id]
                                val text = if (isPresent) s?.icon ?: "✓" else "–"
                                StickyCell(
                                    text     = text,
                                    width    = dataCellWidth,
                                    isBold   = isPresent,
                                    fontSize = (cellFontSize.value * 1.2f).sp,
                                    padding  = cellPadding
                                )
                            }
                        }
                    }
                }
                if (uiState.showSymptoms) {
                    val event = uiState.healthEventsByDate[date]
                    val allergens = event?.allergens.orEmpty()
                    val iconText = if (allergens.isEmpty()) "–" else "🤧".repeat(allergens.size.coerceAtMost(3))
                    StickyCell(
                        text = iconText,
                        width = dataCellWidth * 1.5f,
                        color = if (allergens.isNotEmpty()) MaterialTheme.colorScheme.error else null,
                        fontSize = (cellFontSize.value * 1.2f).sp,
                        padding = cellPadding
                    )
                }
                }
            }
        } }
    }
}

@Composable
private fun StickyCell(
    text:     String,
    subText:  String?                            = null,
    width:    androidx.compose.ui.unit.Dp,
    isHeader: Boolean                            = false,
    isBold:   Boolean                            = false,
    color:    Color?                             = null,
    fontSize: androidx.compose.ui.unit.TextUnit,
    padding:  androidx.compose.ui.unit.Dp
) {
    val textColor = color ?: if (isHeader)
        MaterialTheme.colorScheme.onPrimaryContainer
    else
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)

    Column(
        modifier = Modifier
            .padding(horizontal = padding, vertical = padding / 2)
            .width(width),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text       = text,
            style      = MaterialTheme.typography.bodySmall,
            fontSize   = fontSize,
            fontWeight = if (isHeader || isBold) FontWeight.SemiBold else FontWeight.Normal,
            color      = textColor,
            maxLines   = 1,
            textAlign  = TextAlign.Center
        )
        if (subText != null) {
            Text(
                text = subText,
                style = MaterialTheme.typography.labelSmall,
                fontSize = (fontSize.value * 0.75f).sp,
                color = textColor.copy(alpha = 0.7f),
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ActionBar(
    onExport:    () -> Unit,
    modifier:    Modifier = Modifier,
    zoomLevel:   Float = 1.0f,
    onZoomIn:    () -> Unit = {},
    onZoomOut:   () -> Unit = {},
    onZoomReset: () -> Unit = {},
    showZoomControls: Boolean = true,
    isLandscape: Boolean = false
) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = modifier.fillMaxWidth(),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (showZoomControls) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 2.dp else 4.dp)
            ) {
                IconButton(
                    onClick = onZoomOut,
                    enabled = zoomLevel > 1f,
                    modifier = if (isLandscape) Modifier.size(32.dp) else Modifier
                ) {
                    Icon(
                        Icons.Filled.ZoomOut,
                        contentDescription = AppStrings.get("analysis.zoom_out", lang),
                        tint = if (zoomLevel > 1f) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                        modifier = if (isLandscape) Modifier.size(20.dp) else Modifier
                    )
                }
                TextButton(
                    onClick = onZoomReset,
                    modifier = if (isLandscape) Modifier.height(32.dp) else Modifier
                ) {
                    Text(
                        "×${"%.1f".format(zoomLevel)}",
                        style = if (isLandscape) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                }
                IconButton(
                    onClick = onZoomIn,
                    enabled = zoomLevel < 4f,
                    modifier = if (isLandscape) Modifier.size(32.dp) else Modifier
                ) {
                    Icon(
                        Icons.Filled.ZoomIn,
                        contentDescription = AppStrings.get("analysis.zoom_in", lang),
                        tint = if (zoomLevel < 4f) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                        modifier = if (isLandscape) Modifier.size(20.dp) else Modifier
                    )
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        if (isLandscape) {
            IconButton(
                onClick = onExport,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = AppStrings.get("analysis.csv_export", lang),
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        } else {
            Button(
                onClick = onExport,
                colors  = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor   = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("CSV", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
