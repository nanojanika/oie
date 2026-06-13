package ee.nano.ui.analysis

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ShowChart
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.InputChip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextOverflow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisDataContent(viewModel: AnalysisDataViewModel, headerExpanded: Boolean = true) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isTablet = rememberIsActualTablet()
    var filtersExpanded by rememberSaveable { mutableStateOf(isTablet && !isLandscape) }

    LaunchedEffect(Unit) {
        viewModel.csvExportEvent.collect { csv ->
            try {
                val file = File(context.cacheDir, "oie_andmed.csv")
                file.writeText(csv)
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Õietolmu andmed")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Ekspordi CSV"))
            } catch (e: Exception) {
                Toast.makeText(context, "CSV eksport ebaõnnestus", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {

        AnimatedVisibility(
            visible = headerExpanded,
            enter   = expandVertically() + fadeIn(),
            exit    = shrinkVertically() + fadeOut()
        ) {
        Column(
            modifier            = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isLandscape) 8.dp else 16.dp, vertical = if (isLandscape) 2.dp else 4.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            Row(
                modifier          = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                InputChip(
                    selected    = filtersExpanded,
                    onClick     = { filtersExpanded = !filtersExpanded },
                    label       = {
                        Text(
                            text     = "${uiState.selectedStation.nameEt}  •  " +
                                       "${isoToShortDisplay(uiState.startDate)} – ${isoToShortDisplay(uiState.endDate)}",
                            style    = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon  = {
                        Icon(Icons.Filled.Tune, null, Modifier.size(14.dp))
                    },
                    trailingIcon = {
                        Icon(
                            imageVector        = if (filtersExpanded) Icons.Filled.ExpandLess
                                                 else Icons.Filled.ExpandMore,
                            contentDescription = if (filtersExpanded) "Peida filtrid"
                                                 else "Näita filtreid",
                            modifier           = Modifier.size(14.dp)
                        )
                    },
                    modifier    = Modifier.weight(1f)
                )

                SingleChoiceSegmentedButtonRow {
                    SegmentedButton(
                        selected = uiState.viewMode == AnalysisViewMode.GRAPH,
                        onClick  = { viewModel.setViewMode(AnalysisViewMode.GRAPH) },
                        shape    = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon     = {}
                    ) {
                        Icon(Icons.Filled.ShowChart, "Graafik", Modifier.size(16.dp))
                    }
                    SegmentedButton(
                        selected = uiState.viewMode == AnalysisViewMode.TABLE,
                        onClick  = { viewModel.setViewMode(AnalysisViewMode.TABLE) },
                        shape    = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon     = {}
                    ) {
                        Icon(Icons.Filled.BarChart, "Tabel", Modifier.size(16.dp))
                    }
                }

                Row(
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector        = Icons.Filled.Favorite,
                        contentDescription = "Sümptomid",
                        modifier           = Modifier.size(14.dp),
                        tint               = if (uiState.showSymptoms)
                                                 MaterialTheme.colorScheme.primary
                                             else
                                                 MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                    )
                    Switch(
                        checked         = uiState.showSymptoms,
                        onCheckedChange = { viewModel.toggleShowSymptoms() }
                    )
                }

                Row(
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text     = "💊",
                        fontSize = 12.sp,
                        color    = if (uiState.showMedications) Color.Unspecified
                                   else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                    )
                    Switch(
                        checked         = uiState.showMedications,
                        onCheckedChange = { viewModel.toggleShowMedications() }
                    )
                }

                if (isLandscape) {
                    IconButton(onClick = { viewModel.exportCsv() }) {
                        Icon(
                            imageVector        = Icons.Filled.Download,
                            contentDescription = "Ekspordi CSV",
                            modifier           = Modifier.size(20.dp),
                            tint               = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (!isLandscape || filtersExpanded) {
                Row(
                    modifier          = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier              = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OieStation.entries.forEach { station ->
                            FilterChip(
                                selected = station == uiState.selectedStation,
                                onClick  = { viewModel.setStation(station) },
                                label    = {
                                    Text(
                                        station.nameEt,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors   = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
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

            AnimatedVisibility(
                visible = filtersExpanded,
                enter   = expandVertically() + fadeIn(),
                exit    = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier            = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DatePresetAndRangeRow(
                        startDate       = uiState.startDate,
                        endDate         = uiState.endDate,
                        onRangeSelected = { s, e -> viewModel.setDateRange(s, e) }
                    )


                }
            }
        }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp)
        ) {
            DataContentArea(
                uiState      = uiState,
                onRetry      = { viewModel.fetchData() },
                onZoomChange = { viewModel.setZoom(it) },
                isTablet     = isTablet
            )
        }

        if (!isLandscape) {
            ActionBar(
                zoomLevel   = uiState.zoomLevel,
                onZoomIn    = { viewModel.zoomIn() },
                onZoomOut   = { viewModel.zoomOut() },
                onZoomReset = { viewModel.resetZoom() },
                onExport    = { viewModel.exportCsv() },
                modifier    = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StationSelector(
    selected: OieStation,
    onSelect: (OieStation) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OieStation.entries.forEach { station ->
            FilterChip(
                selected = station == selected,
                onClick  = { onSelect(station) },
                label    = { Text(station.nameEt, style = MaterialTheme.typography.labelMedium) },
                colors   = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePresetAndRangeRow(
    startDate:       String,
    endDate:         String,
    onRangeSelected: (String, String) -> Unit
) {
    var showStartDialog by remember { mutableStateOf(false) }
    var showEndDialog   by remember { mutableStateOf(false) }

    val activePreset: DateRangePreset? = DateRangePreset.values().firstOrNull { preset ->
        val (ps, pe) = presetToIsoRange(preset)
        ps == startDate && pe == endDate
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier              = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DateRangePreset.values().forEach { preset ->
                FilterChip(
                    selected = preset == activePreset,
                    onClick  = {
                        val (ps, pe) = presetToIsoRange(preset)
                        onRangeSelected(ps, pe)
                    },
                    label    = { Text(preset.labelEt, style = MaterialTheme.typography.labelSmall) },
                    colors   = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }

        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment     = Alignment.CenterVertically
        ) {
            InputChip(
                selected    = true,
                onClick     = { showStartDialog = true },
                label       = {
                    Text(
                        text  = isoToDisplay(startDate),
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector        = Icons.Filled.DateRange,
                        contentDescription = "Alguskuupäev",
                        modifier           = Modifier.size(14.dp)
                    )
                },
                modifier    = Modifier.weight(1f)
            )
            Text(
                text  = "–",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
            )
            InputChip(
                selected    = true,
                onClick     = { showEndDialog = true },
                label       = {
                    Text(
                        text  = isoToDisplay(endDate),
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector        = Icons.Filled.DateRange,
                        contentDescription = "Lõppkuupäev",
                        modifier           = Modifier.size(14.dp)
                    )
                },
                modifier    = Modifier.weight(1f)
            )
        }
    }

    if (showStartDialog) {
        DateInputDialog(
            title      = "Alguskuupäev",
            initialIso = startDate,
            onConfirm  = { newStart -> onRangeSelected(newStart, endDate) },
            onDismiss  = { showStartDialog = false }
        )
    }
    if (showEndDialog) {
        DateInputDialog(
            title      = "Lõppkuupäev",
            initialIso = endDate,
            onConfirm  = { newEnd -> onRangeSelected(startDate, newEnd) },
            onDismiss  = { showEndDialog = false }
        )
    }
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
    var expanded by remember { mutableStateOf(false) }
    val allIndicators = OieIndicator.values()
    val selCount = allIndicators.count { it.id in selectedIds }
    val label    = if (selCount == allIndicators.size) "Kõik indikaatorid"
                   else "$selCount/${allIndicators.size} indikaatorit"

    Box {
        OutlinedButton(
            onClick = { expanded = true }
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.width(4.dp))
            Text("▼", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        }

        DropdownMenu(
            expanded         = expanded,
            onDismissRequest = { expanded = false }
        ) {
            DropdownMenuItem(
                text    = { Text("Vali kõik", style = MaterialTheme.typography.bodySmall) },
                onClick = { onSelectAll(); expanded = false }
            )
            DropdownMenuItem(
                text    = { Text("Eemalda kõik", style = MaterialTheme.typography.bodySmall) },
                onClick = { onDeselectAll(); expanded = false }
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
                                modifier        = Modifier.size(20.dp)
                            )
                            Text(
                                "${ind.icon} ${ind.displayNameEt}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    },
                    onClick = { onToggle(ind.id) }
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
                            modifier        = Modifier.size(20.dp)
                        )
                        Text("∑ Kokku", style = MaterialTheme.typography.bodySmall)
                    }
                },
                onClick = { onToggleSum() }
            )
        }
    }
}

@Composable
private fun ViewModeRow(
    viewMode:        AnalysisViewMode,
    showSymptoms:    Boolean,
    onModeChange:    (AnalysisViewMode) -> Unit,
    onSymptomToggle: () -> Unit
) {
    Row(
        modifier              = Modifier.fillMaxWidth(),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(
                onClick  = { onModeChange(AnalysisViewMode.GRAPH) },
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (viewMode == AnalysisViewMode.GRAPH)
                            MaterialTheme.colorScheme.primaryContainer
                        else Color.Transparent
                    )
            ) {
                Icon(
                    imageVector        = Icons.Filled.ShowChart,
                    contentDescription = "Graafik",
                    tint = if (viewMode == AnalysisViewMode.GRAPH)
                               MaterialTheme.colorScheme.onPrimaryContainer
                           else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
            IconButton(
                onClick  = { onModeChange(AnalysisViewMode.TABLE) },
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (viewMode == AnalysisViewMode.TABLE)
                            MaterialTheme.colorScheme.primaryContainer
                        else Color.Transparent
                    )
            ) {
                Icon(
                    imageVector        = Icons.Filled.BarChart,
                    contentDescription = "Tabel",
                    tint = if (viewMode == AnalysisViewMode.TABLE)
                               MaterialTheme.colorScheme.onPrimaryContainer
                           else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        }

        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text  = "Sümptomid",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            )
            Switch(
                checked         = showSymptoms,
                onCheckedChange = { onSymptomToggle() }
            )
        }
    }
}

@Composable
private fun DataContentArea(
    uiState:      AnalysisDataUiState,
    onRetry:      () -> Unit,
    onZoomChange: (Float) -> Unit = {},
    isTablet:     Boolean         = false
) {
    val isLandscapeLocal = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val chartHeight = when {
        isTablet && isLandscapeLocal -> 400.dp
        isTablet                     -> 320.dp
        isLandscapeLocal             -> 260.dp
        else                         -> 220.dp
    }
    Card(
        modifier  = Modifier.fillMaxSize(),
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
                            text  = "Andmete laadimine ebaõnnestus",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        TextButton(onClick = onRetry) { Text("Proovi uuesti") }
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
                            text  = "Valitud perioodil pole andmeid",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                uiState.viewMode == AnalysisViewMode.GRAPH -> {
                    val series = buildChartSeries(uiState)
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        AnalysisLineChart(
                            series                = series,
                            markedDates           = if (uiState.showSymptoms) uiState.symptomMarkedDates else emptySet(),
                            symptomSeverityByDate = if (uiState.showSymptoms) uiState.symptomSeverityByDate else emptyMap(),
                            zoomLevel             = uiState.zoomLevel,
                            showSymptoms          = uiState.showSymptoms,
                            medicationPeriods     = if (uiState.showMedications) uiState.medicationPeriods else emptyList(),
                            chartHeight           = chartHeight,
                            onZoomChange          = onZoomChange
                        )
                    }
                }

                else -> AnalysisDataTable(uiState = uiState, isTablet = isTablet)
            }
        }
    }
}

private fun buildChartSeries(uiState: AnalysisDataUiState): List<ChartSeries> {
    val selectedIndicators = OieIndicator.values()
        .filter { it.id in uiState.selectedIndicatorIds }
        .sortedBy { it.id }

    val indicatorSeries = selectedIndicators.mapIndexed { idx, indicator ->
        val points = uiState.measurements
            .filter { it.indicator == indicator.id }
            .groupBy { it.measured.take(10) }
            .mapValues { (_, ms) -> ms.mapNotNull { it.value.toFloatOrNull() }.maxOrNull() ?: 0f }
            .toList()
            .sortedBy { it.first }

        ChartSeries(
            indicator = indicator,
            label     = "${indicator.icon} ${indicator.displayNameEt}",
            points    = points,
            color     = IndicatorSeriesColors[idx % IndicatorSeriesColors.size]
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

    return if (sumPoints.size >= 2) {
        indicatorSeries + ChartSeries(
            indicator = null,
            label     = "∑ Kokku",
            points    = sumPoints,
            color     = Color(0xFF424242)
        )
    } else {
        indicatorSeries
    }
}

@Composable
private fun AnalysisDataTable(uiState: AnalysisDataUiState, isTablet: Boolean = false) {
    val selectedIndicators = OieIndicator.values()
        .filter { it.id in uiState.selectedIndicatorIds }
        .sortedBy { it.id }

    val byDate = mutableMapOf<String, MutableMap<Int, Float>>()
    uiState.measurements.forEach { m ->
        val date = m.measured.take(10)
        byDate.getOrPut(date) { mutableMapOf() }[m.indicator] = m.value.toFloatOrNull() ?: 0f
    }
    val sortedDates = byDate.keys.sorted()

    val cellFontSize  = (12 * uiState.zoomLevel).coerceIn(10f, 20f).sp
    val cellPadding   = (4  * uiState.zoomLevel).coerceIn(3f, 10f).dp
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
                text     = "Kuupäev",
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
                        text     = "${ind.icon} ${ind.displayNameEt}",
                        width    = dataCellWidth,
                        isHeader = true,
                        fontSize = cellFontSize,
                        padding  = cellPadding
                    )
                }
                if (uiState.showSumSeries) {
                    StickyCell(
                        text     = "∑ Kokku",
                        width    = dataCellWidth,
                        isHeader = true,
                        isBold   = true,
                        fontSize = cellFontSize,
                        padding  = cellPadding
                    )
                }
                if (uiState.showMedications) {
                    StickyCell(
                        text     = "💊 Ravim",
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
            val hasSym = uiState.showSymptoms && date in uiState.symptomMarkedDates
            val symptomSev: Int? = when {
                !hasSym -> null
                uiState.symptomSeverityByDate.containsKey(date) -> uiState.symptomSeverityByDate[date]
                else -> -1
            }
            val hasMed = uiState.showMedications && uiState.medicationPeriods.any { it.coversDate(date) }
            val rowBg = when {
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
                    .background(rowBg),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StickyCell(
                    text     = isoToDisplay(date),
                    width    = dateColWidth,
                    fontSize = cellFontSize,
                    padding  = cellPadding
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
                        val activeMeds = uiState.medicationPeriods.filter { it.coversDate(date) }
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
                                        Text(
                                            text      = med.medicationName,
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
                }
            }
        } }
    }
}

@Composable
private fun StickyCell(
    text:     String,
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

    Text(
        text       = text,
        style      = MaterialTheme.typography.bodySmall,
        fontSize   = fontSize,
        fontWeight = if (isHeader || isBold) FontWeight.SemiBold else FontWeight.Normal,
        color      = textColor,
        modifier   = Modifier
            .padding(horizontal = padding, vertical = padding / 2)
            .width(width),
        maxLines   = 2,
        textAlign  = TextAlign.Center
    )
}

@Composable
private fun ActionBar(
    zoomLevel:   Float,
    onZoomIn:    () -> Unit,
    onZoomOut:   () -> Unit,
    onZoomReset: () -> Unit,
    onExport:    () -> Unit,
    modifier:    Modifier = Modifier
) {
    Row(
        modifier              = modifier.fillMaxWidth(),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = onZoomOut, enabled = zoomLevel > 1f) {
                Icon(
                    Icons.Filled.ZoomOut,
                    contentDescription = "Vähenda",
                    tint = if (zoomLevel > 1f) MaterialTheme.colorScheme.primary
                           else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                )
            }
            TextButton(onClick = onZoomReset) {
                Text(
                    "×${"%.1f".format(zoomLevel)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
            }
            IconButton(onClick = onZoomIn, enabled = zoomLevel < 4f) {
                Icon(
                    Icons.Filled.ZoomIn,
                    contentDescription = "Suurenda",
                    tint = if (zoomLevel < 4f) MaterialTheme.colorScheme.primary
                           else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                )
            }
        }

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

private fun isoToDisplay(iso: String): String {
    val parts = iso.split("-")
    return if (parts.size == 3) "${parts[2]}.${parts[1]}.${parts[0]}" else iso
}

private fun displayToIso(display: String): String? {
    val parts = display.split(".")
    if (parts.size != 3) return null
    val day   = parts[0].toIntOrNull() ?: return null
    val month = parts[1].toIntOrNull() ?: return null
    val year  = parts[2].toIntOrNull() ?: return null
    if (day < 1 || day > 31) return null
    if (month < 1 || month > 12) return null
    if (year < 2000 || year > 2100) return null
    return "%04d-%02d-%02d".format(year, month, day)
}

private fun presetToIsoRange(preset: DateRangePreset): Pair<String, String> {
    val endCal = Calendar.getInstance()
    val endIso = "%04d-%02d-%02d".format(
        endCal.get(Calendar.YEAR),
        endCal.get(Calendar.MONTH) + 1,
        endCal.get(Calendar.DAY_OF_MONTH)
    )
    val startCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -preset.days) }
    val startIso = "%04d-%02d-%02d".format(
        startCal.get(Calendar.YEAR),
        startCal.get(Calendar.MONTH) + 1,
        startCal.get(Calendar.DAY_OF_MONTH)
    )
    return startIso to endIso
}
