package ee.nano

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun CorrelationStrength.color(): Color = when (this) {
    CorrelationStrength.NONE     -> SeverityNone
    CorrelationStrength.LOW      -> SeverityLow
    CorrelationStrength.MODERATE -> SeverityModerate
    CorrelationStrength.HIGH     -> SeverityHigh
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorrelationSectionContent(
    viewModel:        CorrelationViewModel,
    syncViewModel:    SyncViewModel? = null,
    dataViewModel:    AnalysisDataViewModel? = null
) {
    val uiState            by viewModel.uiState.collectAsState()
    val selectedPreset     by viewModel.selectedPreset.collectAsState()
    val symptomMarkedDates by viewModel.symptomMarkedDates.collectAsState()

    if (syncViewModel != null) {
        val selectedChildUids    by syncViewModel.selectedChildUids.collectAsState()
        val childrenSymptomMarks by syncViewModel.childrenSymptomMarks.collectAsState()
        val childrenDiaryEntries by syncViewModel.childrenDiaryEntries.collectAsState()

        val childEntries     = syncViewModel.selectedChildEntries()
        val childMarks       = selectedChildUids.flatMap { uid -> childrenSymptomMarks[uid] ?: emptyList() }
        val childDataEntries = selectedChildUids.flatMap { uid -> childrenDiaryEntries[uid] ?: emptyList() }

        viewModel.setChildEntries(childEntries)
        viewModel.setChildSymptomMarks(childMarks)

        dataViewModel?.setExternalSymptomData(childMarks, childDataEntries)
    }

    var activeSubTabName by rememberSaveable { mutableStateOf(AnalysisSubTab.CORRELATION.name) }
    val activeSubTab = AnalysisSubTab.valueOf(activeSubTabName)
    val subTabs = AnalysisSubTab.values()

    Column(modifier = Modifier.fillMaxSize()) {

        TopAppBar(
            title = {
                Text(
                    text       = "Analüüs",
                    style      = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            colors = TopAppBarDefaults.smallTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        if (syncViewModel != null) {
            ChildFilterBar(syncViewModel = syncViewModel, showOwnChip = true)
        }

        TabRow(
            selectedTabIndex = subTabs.indexOf(activeSubTab),
            containerColor   = MaterialTheme.colorScheme.surface
        ) {
            subTabs.forEach { tab ->
                Tab(
                    selected = tab == activeSubTab,
                    onClick  = { activeSubTabName = tab.name },
                    text     = { Text(tab.labelEt, style = MaterialTheme.typography.labelLarge) }
                )
            }
        }

        when (activeSubTab) {
            AnalysisSubTab.CORRELATION -> CorrelationTabContent(
                uiState            = uiState,
                selectedPreset     = selectedPreset,
                symptomMarkedDates = symptomMarkedDates,
                onPresetSelect     = { viewModel.selectPreset(it) }
            )
            AnalysisSubTab.DATA -> {
                if (dataViewModel != null) {
                    AnalysisDataContent(viewModel = dataViewModel)
                } else {
                    Box(
                        modifier         = Modifier.fillMaxSize().padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text  = "Andmete vaade pole saadaval",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CorrelationTabContent(
    uiState:            CorrelationUiState,
    selectedPreset:     DateRangePreset,
    symptomMarkedDates: Set<String>,
    onPresetSelect:     (DateRangePreset) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DateRangePreset.values().forEach { preset ->
                FilterChip(
                    selected = preset == selectedPreset,
                    onClick  = { onPresetSelect(preset) },
                    label    = { Text(preset.labelEt, style = MaterialTheme.typography.labelMedium) },
                    colors   = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }

        when (val state = uiState) {
            is CorrelationUiState.Loading -> Box(
                modifier         = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }

            is CorrelationUiState.Empty -> EmptyAnalysisState()

            is CorrelationUiState.Error -> Box(
                modifier         = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text      = "Viga: ${state.message}",
                    color     = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }

            is CorrelationUiState.Ready -> CorrelationContent(
                result             = state.result,
                symptomMarkedDates = symptomMarkedDates
            )
        }
    }
}

@Composable
private fun CorrelationContent(
    result:             CorrelationResult,
    symptomMarkedDates: Set<String> = emptySet()
) {
    LazyColumn(
        modifier       = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SummaryCard(result) }

        if (result.indicatorCorrelations.isNotEmpty()) {
            item {
                Text(
                    text       = "Korrelatsioon indikaatori kaupa",
                    style      = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
            }
            items(result.indicatorCorrelations) { ic ->
                IndicatorCorrelationCard(ic)
            }
        }

        val chartsWithData = result.indicatorCorrelations.filter { it.dataPoints.size >= 2 }
        if (chartsWithData.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text       = "Graafik",
                    style      = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
            }
            items(chartsWithData) { ic ->
                IndicatorLineChart(ic, symptomMarkedDates)
            }
            item {
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    Text(
                        text  = "✕ = sümptomipäev",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE53935)
                    )
                }
            }
        }

        if (result.symptomFrequency.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text       = "Sümptomite sagedus",
                    style      = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
            }
            items(result.symptomFrequency.take(6)) { (symptom, count) ->
                FrequencyRow(label = "${symptom.icon} ${symptom.nameEt}", count = count)
            }
        }

        if (result.allergenFrequency.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text       = "Muud allergeenid",
                    style      = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
            }
            items(result.allergenFrequency.take(5)) { (name, cat, count) ->
                FrequencyRow(label = "$name (${cat.labelEt})", count = count)
            }
        }

        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun IndicatorLineChart(
    ic:                 IndicatorCorrelation,
    symptomMarkedDates: Set<String>,
    chartHeight:        Dp = 120.dp
) {
    val strengthColor = ic.strength.color()
    Card(
        modifier  = Modifier.fillMaxWidth(),
        shape     = MaterialTheme.shapes.medium,
        colors    = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text       = "${ic.indicator?.icon ?: "🌿"} ${ic.indicator?.displayNameEt ?: ic.indicatorId.toString()}",
                style      = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            )
            OieSparkline(
                dataPoints  = ic.dataPoints,
                lineColor   = strengthColor,
                markedDates = symptomMarkedDates,
                modifier    = Modifier
                    .fillMaxWidth()
                    .height(chartHeight)
            )
        }
    }
}

@Composable
private fun SummaryCard(result: CorrelationResult) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.large,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text       = "Kokkuvõte",
                style      = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color      = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.65f)
            )

            if (result.dominantTrigger != null) {
                Text(
                    text  = "Tugevim seos: ${result.dominantTrigger.icon} ${result.dominantTrigger.displayNameEt}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text  = "Korrelatsioon: ${result.dominantStrength.labelEt}",
                    style = MaterialTheme.typography.bodySmall,
                    color = result.dominantStrength.color()
                )
            } else {
                Text(
                    text  = "Olulist korrelatsiooni ei leitud.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                StatPill("${result.totalEntries}", "kirjet")
                StatPill("${result.totalSymptomDays}", "sümptomipäeva")
            }
        }
    }
}

@Composable
private fun StatPill(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text       = value,
            style      = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color      = MaterialTheme.colorScheme.onSecondaryContainer
        )
        Text(
            text  = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.60f)
        )
    }
}

@Composable
private fun IndicatorCorrelationCard(ic: IndicatorCorrelation) {
    val strengthColor = ic.strength.color()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.medium,
        colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier              = Modifier.fillMaxWidth(),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text       = "${ic.indicator?.icon ?: "🌿"} ${ic.indicator?.displayNameEt ?: ic.indicatorId.toString()}",
                    style      = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                CorrelationBadge(ic.strength)
            }

            if (ic.totalSymptomCount > 0 || ic.symptomDayAvg > 0f) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    MiniStat("Sümptomipäevade keskmine", "%.1f tk/m³".format(ic.symptomDayAvg))
                    MiniStat("Muude päevade keskmine",  "%.1f tk/m³".format(ic.nonSymptomDayAvg))
                }
            }

            if (ic.dataPoints.size >= 2) {
                OieSparkline(
                    dataPoints = ic.dataPoints,
                    lineColor  = strengthColor,
                    modifier   = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                )
            }
        }
    }
}

private val IndicatorCorrelation.totalSymptomCount: Int
    get() = if (symptomDayAvg > 0f) 1 else 0

@Composable
private fun CorrelationBadge(strength: CorrelationStrength) {
    val color = strength.color()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.13f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text       = strength.labelEt,
            style      = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color      = color
        )
    }
}

@Composable
private fun MiniStat(label: String, value: String) {
    Column {
        Text(
            text  = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
            fontSize = 10.sp
        )
        Text(
            text       = value,
            style      = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun FrequencyRow(label: String, count: Int) {
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text  = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
            modifier = Modifier.weight(1f)
        )
        Text(
            text       = "$count×",
            style      = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color      = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun EmptyAnalysisState() {
    Box(
        modifier         = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("📒", fontSize = 48.sp)
            Text(
                text       = "Analüüsiks pole andmeid",
                style      = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign  = TextAlign.Center
            )
            Text(
                text      = "Lisa esmalt päevikusissekandeid Päevik vahekaardil.",
                style     = MaterialTheme.typography.bodySmall,
                color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                textAlign = TextAlign.Center
            )
        }
    }
}
