package ee.nano

import android.content.Intent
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisDataContent(viewModel: AnalysisDataViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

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
            } catch (_: Exception) {
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier            = Modifier.fillMaxSize(),
            contentPadding      = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { StationSelector(uiState.selectedStation) { viewModel.setStation(it) } }

            item {
                DateRangeRow(
                    startDate       = uiState.startDate,
                    endDate         = uiState.endDate,
                    onRangeSelected = { s, e -> viewModel.setDateRange(s, e) }
                )
            }

            item {
                IndicatorSelector(
                    selectedIds = uiState.selectedIndicatorIds,
                    onToggle    = { viewModel.toggleIndicator(it) }
                )
            }

            item {
                ViewModeRow(
                    viewMode        = uiState.viewMode,
                    showSymptoms    = uiState.showSymptoms,
                    onModeChange    = { viewModel.setViewMode(it) },
                    onSymptomToggle = { viewModel.toggleShowSymptoms() }
                )
            }

            item {
                DataContentArea(
                    uiState = uiState,
                    onRetry = { viewModel.fetchData() }
                )
            }

            item {
                ActionBar(
                    zoomLevel   = uiState.zoomLevel,
                    onZoomIn    = { viewModel.zoomIn() },
                    onZoomOut   = { viewModel.zoomOut() },
                    onZoomReset = { viewModel.resetZoom() },
                    onExport    = { viewModel.exportCsv() }
                )
            }

            item { Spacer(Modifier.height(8.dp)) }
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
private fun DateRangeRow(
    startDate:       String,
    endDate:         String,
    onRangeSelected: (String, String) -> Unit
) {
    var showStartDialog by remember { mutableStateOf(false) }
    var showEndDialog   by remember { mutableStateOf(false) }

    Row(
        modifier              = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment     = Alignment.CenterVertically
    ) {
        Text(
            text  = "Periood:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
        )
        OutlinedButton(
            onClick = { showStartDialog = true },
            modifier = Modifier.weight(1f)
        ) {
            Text(isoToDisplay(startDate), style = MaterialTheme.typography.labelMedium)
        }
        Text("–", style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = { showEndDialog = true },
            modifier = Modifier.weight(1f)
        ) {
            Text(isoToDisplay(endDate), style = MaterialTheme.typography.labelMedium)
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
private fun DateInputDialog(
    title:      String,
    initialIso: String,
    onConfirm:  (String) -> Unit,
    onDismiss:  () -> Unit
) {
    var text by remember { mutableStateOf(isoToDisplay(initialIso)) }
    var error by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value         = text,
                    onValueChange = { text = it; error = false },
                    label         = { Text("pp.KK.aaaa") },
                    isError       = error,
                    singleLine    = true
                )
                if (error) {
                    Text(
                        "Vigane kuupäev. Kasuta pp.KK.aaaa",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val iso = displayToIso(text.trim())
                if (iso != null) {
                    onConfirm(iso)
                    onDismiss()
                } else {
                    error = true
                }
            }) { Text("OK") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Tühista") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IndicatorSelector(
    selectedIds: Set<Int>,
    onToggle:    (Int) -> Unit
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
    uiState: AnalysisDataUiState,
    onRetry: () -> Unit
) {
    Card(
        modifier  = Modifier.fillMaxWidth(),
        shape     = MaterialTheme.shapes.medium,
        colors    = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Box(modifier = Modifier.padding(12.dp)) {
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
                    AnalysisLineChart(
                        series                = series,
                        markedDates           = if (uiState.showSymptoms) uiState.symptomMarkedDates else emptySet(),
                        symptomSeverityByDate = if (uiState.showSymptoms) uiState.symptomSeverityByDate else emptyMap(),
                        zoomLevel             = uiState.zoomLevel,
                        showSymptoms          = uiState.showSymptoms
                    )
                }

                else -> AnalysisDataTable(uiState = uiState)
            }
        }
    }
}

private fun buildChartSeries(uiState: AnalysisDataUiState): List<ChartSeries> {
    val selectedIndicators = OieIndicator.values()
        .filter { it.id in uiState.selectedIndicatorIds }
        .sortedBy { it.id }

    return selectedIndicators.mapIndexed { idx, indicator ->
        val points = uiState.measurements
            .filter { it.indicator == indicator.id }
            .groupBy { it.measured.take(10) }
            .mapValues { (_, ms) -> ms.mapNotNull { it.value.toFloatOrNull() }.maxOrNull() ?: 0f }
            .toList()
            .sortedBy { it.first }

        ChartSeries(
            indicator = indicator,
            points    = points,
            color     = IndicatorSeriesColors[idx % IndicatorSeriesColors.size]
        )
    }
}

@Composable
private fun AnalysisDataTable(uiState: AnalysisDataUiState) {
    val selectedIndicators = OieIndicator.values()
        .filter { it.id in uiState.selectedIndicatorIds }
        .sortedBy { it.id }

    val byDate = mutableMapOf<String, MutableMap<Int, Float>>()
    uiState.measurements.forEach { m ->
        val date = m.measured.take(10)
        byDate.getOrPut(date) { mutableMapOf() }[m.indicator] = m.value.toFloatOrNull() ?: 0f
    }
    val sortedDates = byDate.keys.sorted()

    val cellFontSize = (12 * uiState.zoomLevel).coerceIn(10f, 20f).sp
    val cellPadding  = (4 * uiState.zoomLevel).coerceIn(3f, 10f).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    ) {
        TableRow(isHeader = true) {
            TableCell("Kuupäev", isHeader = true, fontSize = cellFontSize, padding = cellPadding)
            selectedIndicators.forEach { ind ->
                TableCell(
                    "${ind.icon} ${ind.displayNameEt}",
                    isHeader = true,
                    fontSize = cellFontSize,
                    padding  = cellPadding
                )
            }
            if (uiState.showSymptoms) {
                TableCell("Sümptom", isHeader = true, fontSize = cellFontSize, padding = cellPadding)
            }
        }

        sortedDates.forEachIndexed { rowIdx, date ->
            val hasSym = uiState.showSymptoms && date in uiState.symptomMarkedDates
            TableRow(isEven = rowIdx % 2 == 0, hasSymptom = hasSym) {
                TableCell(isoToDisplay(date), fontSize = cellFontSize, padding = cellPadding)
                selectedIndicators.forEach { ind ->
                    val v           = byDate[date]?.get(ind.id)
                    val oieLevel = v?.let { OieSeverity.fromValue(it.toString()) }
                    TableCell(
                        text     = if (v != null && v > 0f) "%.0f".format(v) else "–",
                        color    = oieLevel?.color?.copy(alpha = 0.85f),
                        fontSize = cellFontSize,
                        padding  = cellPadding
                    )
                }
                if (uiState.showSymptoms) {
                    SymptomSeverityCell(
                        date                  = date,
                        symptomMarkedDates    = uiState.symptomMarkedDates,
                        symptomSeverityByDate = uiState.symptomSeverityByDate,
                        padding               = cellPadding
                    )
                }
            }
        }
    }
}

@Composable
private fun SymptomSeverityCell(
    date:                  String,
    symptomMarkedDates:    Set<String>,
    symptomSeverityByDate: Map<String, Int>,
    padding:               androidx.compose.ui.unit.Dp
) {
    val hasSymptom = date in symptomMarkedDates
    val severity   = symptomSeverityByDate[date]

    Box(
        modifier         = Modifier
            .padding(horizontal = padding, vertical = padding / 2)
            .width(80.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            !hasSymptom -> Text(
                text  = "–",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.40f)
            )

            severity != null -> {
                val bgColor = when (severity) {
                    in 0..3 -> Color(0xFF66BB6A)
                    in 4..6 -> Color(0xFFFFA726)
                    else    -> Color(0xFFE53935)
                }
                Box(
                    modifier         = Modifier
                        .size(width = 44.dp, height = 22.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(bgColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text       = "$severity/10",
                        style      = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color      = Color.White
                    )
                }
            }

            else -> {
                Box(
                    modifier         = Modifier
                        .size(width = 44.dp, height = 22.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFFE53935)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text       = "✕",
                        style      = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color      = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun TableRow(
    isHeader:   Boolean = false,
    isEven:     Boolean = true,
    hasSymptom: Boolean = false,
    content:    @Composable () -> Unit
) {
    val bg = when {
        isHeader -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f)
        isEven   -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        else     -> Color.Transparent
    }
    Row(
        modifier          = Modifier.background(bg),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasSymptom) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(22.dp)
                    .background(Color(0xFFE53935).copy(alpha = 0.70f))
            )
        }
        content()
    }
}

@Composable
private fun TableCell(
    text:     String,
    isHeader: Boolean = false,
    color:    Color?  = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 12.sp,
    padding:  androidx.compose.ui.unit.Dp       = 4.dp
) {
    val textColor = color ?: if (isHeader)
        MaterialTheme.colorScheme.onPrimaryContainer
    else
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)

    Text(
        text       = text,
        style      = MaterialTheme.typography.bodySmall,
        fontSize   = fontSize,
        fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
        color      = textColor,
        modifier   = Modifier
            .padding(horizontal = padding, vertical = padding / 2)
            .width(80.dp),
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
    onExport:    () -> Unit
) {
    Row(
        modifier              = Modifier.fillMaxWidth(),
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
