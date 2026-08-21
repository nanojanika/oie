package ee.nano.ui.analysis

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.analysis.CorrelationStrength
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.MedicationCohort
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.analysis.components.DailySummaryBottomSheet
import ee.nano.ui.analysis.components.EffectivenessTimeline
import ee.nano.ui.analysis.components.MedicationComparisonOverview
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorrelationContent(
    viewModel: CorrelationViewModel,
    timelineViewModel: EffectivenessTimelineViewModel? = null,
    onRetry: () -> Unit,
    onOpenDiary: () -> Unit,
    onLanguageChanged: (AppLanguage) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val timelineState by (timelineViewModel?.uiState?.collectAsState()
        ?: remember { mutableStateOf(EffectivenessTimelineUiState.Error("Timeline unavailable")) })
    val selectedTimelineDay by (timelineViewModel?.selectedDay?.collectAsState()
        ?: remember { mutableStateOf(null) })
    val selectedEvidence by (timelineViewModel?.selectedEvidence?.collectAsState()
        ?: remember { mutableStateOf(null) })
    val selectedFilter by (timelineViewModel?.selectedFilter?.collectAsState()
        ?: remember { mutableStateOf(null) })

    val lang = LocalAppLanguage.current

    Box(modifier = Modifier.fillMaxSize()) {
        when (val state = uiState) {
            is CorrelationUiState.Loading -> {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            is CorrelationUiState.Error -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = AppStrings.get("error.title", lang),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    TextButton(onClick = onRetry) {
                        Text(AppStrings.get("error.retry", lang))
                    }
                }
            }
            is CorrelationUiState.Ready -> {
                CorrelationResultCard(
                    result = state.result,
                    timelineState = timelineState,
                    selectedEvidence = selectedEvidence,
                    selectedFilter = selectedFilter,
                    onTimelineRetry = { timelineViewModel?.retry() },
                    onTimelineDayClick = { timelineViewModel?.selectDay(it) },
                    onSelectEvidence = { indicator, cohort -> timelineViewModel?.selectEvidence(indicator, cohort) },
                    onSelectEvidenceType = { timelineViewModel?.selectEvidenceType(it) },
                    onClearFilter = { timelineViewModel?.clearFilter() }
                )
            }
            is CorrelationUiState.Empty -> {
                CorrelationAnonymousContent(
                    hasAnyDataOverall = state.hasAnyDataOverall,
                    onOpenDiary = onOpenDiary
                )
            }
        }

        if (selectedTimelineDay != null) {
            val timeline = (timelineState as? EffectivenessTimelineUiState.Success)?.analysis?.timeline ?: emptyList()
            DailySummaryBottomSheet(
                timeline = timeline,
                initialDate = selectedTimelineDay?.date,
                selectedEvidence = selectedEvidence,
                onDismissRequest = { timelineViewModel?.selectDay(null) },
                onLanguageChanged = onLanguageChanged
            )
        }
    }
}

@Composable
internal fun CorrelationResultCard(
    result: CorrelationResult,
    timelineState: EffectivenessTimelineUiState,
    selectedEvidence: SelectedComparisonEvidence?,
    selectedFilter: ComparisonEvidenceType?,
    onTimelineRetry: () -> Unit,
    onTimelineDayClick: (DailyEffectiveness) -> Unit,
    onSelectEvidence: (OieIndicator, MedicationCohort) -> Unit,
    onSelectEvidenceType: (ComparisonEvidenceType) -> Unit,
    onClearFilter: () -> Unit
) {
    val lang = LocalAppLanguage.current

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("recorded-patterns-ready-list"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
        item(key = "correlation-summary") {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Card(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (!result.isOieDataAvailable) {
                            MissingOieDataInfo(lang)
                        }

                        DominantTriggerHeader(result)

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Text(
                            text = AppStrings.get("analysis.oie_impact", lang),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        result.allergyImpacts.forEach { correlation ->
                            OieSymptomRow(correlation)
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Text(
                            text = AppStrings.get("analysis.wellbeing_impact", lang),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        result.wellbeingCorrelations.forEach { correlation ->
                            IndicatorCorrelationRow(correlation)
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        ColorLegend()

                        if (result.symptomFrequency.isNotEmpty() || result.wellbeingCount > 0) {
                            val wellbeingItem = if (result.wellbeingCount > 0) {
                                ("❌" to AppStrings.get("oie.wellbeing_default", lang)) to result.wellbeingCount
                            } else null

                            val symptomItems = result.symptomFrequency.map {
                                (it.first.icon to AppStrings.translateSymptomName(it.first.nameEt, lang)) to it.second
                            }.sortedByDescending { it.second }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            FrequencySection(
                                title = AppStrings.get("analysis.symptoms_and_wellbeing", lang),
                                wellbeingItem = wellbeingItem,
                                symptomItems = symptomItems
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = AppStrings.get("analysis.logic_title", lang),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = AppStrings.get("analysis.logic_desc", lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item(key = "medication-comparison") {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                MedicationComparisonOverview(
                    uiState = timelineState,
                    selectedEvidence = selectedEvidence,
                    selectedFilter = selectedFilter,
                    onSelectEvidence = onSelectEvidence,
                    onSelectEvidenceType = onSelectEvidenceType,
                    onClearFilter = onClearFilter,
                    onRetry = onTimelineRetry,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                )
            }
        }

        item(key = "recorded-patterns-timeline") {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 0.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = AppStrings.get("analysis.recorded_patterns_timeline", lang),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    EffectivenessTimeline(
                        uiState = timelineState,
                        selectedEvidence = selectedEvidence,
                        onRetry = onTimelineRetry,
                        onDayClick = onTimelineDayClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .wrapContentHeight()
                            .heightIn(min = 140.dp)
                    )
                }
            }
        }
        }

        if (timelineState is EffectivenessTimelineUiState.Success && timelineState.analysis.timeline.isNotEmpty()) {
            Spacer(
                modifier = Modifier
                    .size(1.dp)
                    .align(Alignment.TopEnd)
                    .testTag("medication-comparison-ready")
            )
            Spacer(
                modifier = Modifier
                    .size(1.dp)
                    .align(Alignment.BottomEnd)
                    .testTag("recorded-patterns-timeline-ready")
            )
        }
    }
}

@Composable
private fun DominantTriggerHeader(result: CorrelationResult) {
    val lang = LocalAppLanguage.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = AppStrings.get("analysis.dominant_trigger", lang),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        val triggers = result.dominantTriggers
        val triggerText = when {
            triggers.isEmpty() -> AppStrings.get("analysis.none", lang)
            result.dominantCount == 1 && triggers.size > 3 -> {
                val several = AppStrings.get("analysis.several_factors", lang)
                val days = AppStrings.get("analysis.day_count", lang).replace("{count}", "1")
                "$several ($days)"
            }
            else -> {
                val names = triggers.joinToString(", ") { it.displayName(lang) }
                val days = AppStrings.get("analysis.day_count", lang).replace("{count}", result.dominantCount.toString())
                "$names ($days)"
            }
        }
        Text(
            text = triggerText,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(8.dp))

        val contextStr = AppStrings.get("analysis.symptom_context", lang)
            .replace("{days}", result.totalSymptomDays.toString())
            .replace("{total}", result.totalDays.toString())

        Text(
            text = contextStr,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OieSymptomRow(correlation: ee.nano.domain.analysis.IndicatorCorrelation) {
    val lang = LocalAppLanguage.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = correlation.indicator?.icon ?: "❓",
                    fontSize = 20.sp
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = correlation.indicator?.displayName(lang) ?: "Unknown",
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(8.dp))

            Text(
                text = correlation.overlapCount.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = colorForAverage(correlation.overlapCount, correlation.symptomDayAvg)
            )
        }

        if (correlation.symptomFrequencies.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                correlation.symptomFrequencies.forEach { (symptom, count) ->
                    Row(
                        modifier = Modifier
                            .background(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = symptom.icon,
                            fontSize = 16.sp
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "x$count",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IndicatorCorrelationRow(correlation: ee.nano.domain.analysis.IndicatorCorrelation) {
    val lang = LocalAppLanguage.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = correlation.indicator?.icon ?: "❓",
                fontSize = 20.sp
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = correlation.indicator?.displayName(lang) ?: "Unknown",
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = correlation.overlapCount.toString(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = colorForAverage(correlation.overlapCount, correlation.symptomDayAvg)
        )
    }
}

@Composable
private fun colorForAverage(overlapCount: Int, avg: Float): Color = when {
    overlapCount == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
    avg <= 10f  -> ee.nano.ui.theme.SeverityLow
    avg <= 100f -> ee.nano.ui.theme.SeverityModerate
    avg <= 500f -> ee.nano.ui.theme.SeverityHigh
    else        -> ee.nano.ui.theme.SeverityVeryHigh
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorLegend() {
    val lang = LocalAppLanguage.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = AppStrings.get("analysis.color_legend.title", lang),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = AppStrings.get("analysis.color_legend.desc", lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LegendItem(ee.nano.ui.theme.SeverityLow, AppStrings.get("analysis.color_legend.low", lang))
            LegendItem(ee.nano.ui.theme.SeverityModerate, AppStrings.get("analysis.color_legend.mod", lang))
            LegendItem(ee.nano.ui.theme.SeverityHigh, AppStrings.get("analysis.color_legend.high", lang))
        }
    }
}

@Composable
private fun LegendItem(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(color, RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FrequencySection(
    title: String,
    wellbeingItem: Pair<Pair<String, String>, Int>?,
    symptomItems: List<Pair<Pair<String, String>, Int>>
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        if (wellbeingItem != null) {
            val (info, count) = wellbeingItem
            FrequencyRow(info.first, info.second, count)
            if (symptomItems.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    thickness = 0.5.dp
                )
            }
        }

        symptomItems.take(if (wellbeingItem != null) 4 else 5).forEach { (info, count) ->
            FrequencyRow(info.first, info.second, count)
        }
    }
}

@Composable
private fun FrequencyRow(icon: String, name: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = icon, modifier = Modifier.size(24.dp), textAlign = TextAlign.Center)
            Spacer(Modifier.width(8.dp))
            Text(text = name, style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun MissingOieDataInfo(lang: AppLanguage) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("ℹ️", fontSize = 20.sp)
            Text(
                text = AppStrings.get("analysis.missing_oie_data", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}
