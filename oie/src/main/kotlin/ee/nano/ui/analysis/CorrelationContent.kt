package ee.nano.ui.analysis

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.wrapContentWidth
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
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.MedicationCohort
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.analysis.components.DailySummaryBottomSheet
import ee.nano.ui.analysis.components.EffectivenessTimeline
import ee.nano.ui.analysis.components.MedicationComparisonOverview
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.oie.SeverityLegendRow
import ee.nano.ui.oie.severityRangeLabel
import ee.nano.ui.theme.subtleDivider
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorrelationContent(
    viewModel: CorrelationViewModel,
    timelineViewModel: EffectivenessTimelineViewModel? = null,
    onRetry: () -> Unit,
    onOpenDiary: () -> Unit,
    onLanguageChanged: (AppLanguage) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val timelineState by (timelineViewModel?.uiState?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(EffectivenessTimelineUiState.Error("Timeline unavailable")) })
    val selectedTimelineDay by (timelineViewModel?.selectedDay?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(null) })
    val selectedEvidence by (timelineViewModel?.selectedEvidence?.collectAsStateWithLifecycle()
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
                    onTimelineRetry = { timelineViewModel?.retry() },
                    onTimelineDayClick = { timelineViewModel?.selectDay(it) },
                    onSelectEvidence = { indicator, cohort -> timelineViewModel?.selectEvidence(indicator, cohort) },
                    onClearEvidence = { timelineViewModel?.clearEvidenceSelection() },
                    unavailableStations = state.unavailableStations,
                    excludedRecordCount = state.excludedRecordCount
                )
            }
            is CorrelationUiState.Empty -> {
                CorrelationEmptyContent(
                    hasAnyDataOverall = state.hasAnyDataOverall,
                    timelineState = timelineState,
                    selectedEvidence = selectedEvidence,
                    onOpenDiary = onOpenDiary,
                    onTimelineRetry = { timelineViewModel?.retry() },
                    onTimelineDayClick = { timelineViewModel?.selectDay(it) },
                    onSelectEvidence = { indicator, cohort -> timelineViewModel?.selectEvidence(indicator, cohort) },
                    onClearEvidence = { timelineViewModel?.clearEvidenceSelection() }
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
    onTimelineRetry: () -> Unit,
    onTimelineDayClick: (DailyEffectiveness) -> Unit,
    onSelectEvidence: (OieIndicator, MedicationCohort) -> Unit = { _, _ -> },
    onClearEvidence: () -> Unit = {},
    unavailableStations: Set<OieStation> = emptySet(),
    excludedRecordCount: Int = 0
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
                        if (unavailableStations.isNotEmpty()) {
                            UnavailableLocationsNote(unavailableStations, excludedRecordCount, lang)
                        }

                        OverlapsLocationInfo(lang)

                        if (!result.isOieDataAvailable) {
                            MissingOieDataInfo(lang)
                        }

                        DominantTriggerHeader(result)

                        HorizontalDivider(color = MaterialTheme.colorScheme.subtleDivider)

                        SymptomOieValueSections(
                            markedDayOieValues = result.markedDayOieValues,
                            markedDayTotalCount = result.markedDayCount,
                            markedDayMedicatedCount = result.markedDayMedicatedCount,
                            markedDayNonMedicatedCount = result.markedDayNonMedicatedCount,
                            allergySymptomOieValues = result.allergySymptomOieValues
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.subtleDivider)

                        ColorLegend()

                        if (result.symptomFrequency.isNotEmpty() || result.markedDayCount > 0) {
                            val markedDayItem = if (result.markedDayCount > 0) {
                                val wbInfo = (MARKED_DAY_ICON to AppStrings.get("oie.marked_day_default", lang))
                                Triple(wbInfo, result.markedDayCount, result.markedDayMedicatedCount to result.markedDayNonMedicatedCount)
                            } else null

                            val symptomItems = result.symptomFrequency.map {
                                val info = (it.symptom.icon to AppStrings.translateSymptomName(it.symptom.nameEt, lang))
                                Triple(info, it.totalCount, it.medicatedCount to it.nonMedicatedCount)
                            }.sortedByDescending { it.second }

                            HorizontalDivider(color = MaterialTheme.colorScheme.subtleDivider)
                            FrequencySection(
                                title = AppStrings.get("analysis.symptoms_and_wellbeing", lang),
                                markedDayItem = markedDayItem,
                                symptomItems = symptomItems
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.subtleDivider)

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
            MedicationComparisonSection(
                timelineState = timelineState,
                onTimelineRetry = onTimelineRetry,
                selectedEvidence = selectedEvidence,
                onSelectEvidence = onSelectEvidence,
                onClearEvidence = onClearEvidence
            )
        }

        item(key = "recorded-patterns-timeline") {
            RecordedPatternsTimelineSection(
                timelineState = timelineState,
                selectedEvidence = selectedEvidence,
                onTimelineRetry = onTimelineRetry,
                onTimelineDayClick = onTimelineDayClick
            )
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
internal fun CorrelationEmptyContent(
    hasAnyDataOverall: Boolean,
    timelineState: EffectivenessTimelineUiState,
    selectedEvidence: SelectedComparisonEvidence?,
    onOpenDiary: () -> Unit,
    onTimelineRetry: () -> Unit,
    onTimelineDayClick: (DailyEffectiveness) -> Unit,
    onSelectEvidence: (OieIndicator, MedicationCohort) -> Unit = { _, _ -> },
    onClearEvidence: () -> Unit = {}
) {
    val successfulTimeline = (timelineState as? EffectivenessTimelineUiState.Success)
        ?.analysis?.timeline
    val hasRecordedEvidence = successfulTimeline?.any { day ->
        day.hasMarkedDay || day.hasSymptoms || day.takenMedication || day.isMedicationCourseActive
    }
    if (hasRecordedEvidence == false) {
        CorrelationAnonymousContent(
            hasAnyDataOverall = hasAnyDataOverall,
            onOpenDiary = onOpenDiary
        )
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("correlation-empty-timeline-list"),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "overlaps-location-info") {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                OverlapsLocationInfo(
                    lang = LocalAppLanguage.current,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                )
            }
        }
        item(key = "medication-comparison") {
            MedicationComparisonSection(
                timelineState = timelineState,
                onTimelineRetry = onTimelineRetry,
                selectedEvidence = selectedEvidence,
                onSelectEvidence = onSelectEvidence,
                onClearEvidence = onClearEvidence
            )
        }
        item(key = "recorded-patterns-timeline") {
            RecordedPatternsTimelineSection(
                timelineState = timelineState,
                selectedEvidence = selectedEvidence,
                onTimelineRetry = onTimelineRetry,
                onTimelineDayClick = onTimelineDayClick
            )
        }
    }
}

@Composable
private fun MedicationComparisonSection(
    timelineState: EffectivenessTimelineUiState,
    onTimelineRetry: () -> Unit,
    selectedEvidence: SelectedComparisonEvidence?,
    onSelectEvidence: (OieIndicator, MedicationCohort) -> Unit,
    onClearEvidence: () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        MedicationComparisonOverview(
            uiState = timelineState,
            onRetry = onTimelineRetry,
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth(),
            selectedEvidence = selectedEvidence,
            onSelectEvidence = onSelectEvidence,
            onClearSelection = onClearEvidence
        )
    }
}

@Composable
private fun RecordedPatternsTimelineSection(
    timelineState: EffectivenessTimelineUiState,
    selectedEvidence: SelectedComparisonEvidence?,
    onTimelineRetry: () -> Unit,
    onTimelineDayClick: (DailyEffectiveness) -> Unit
) {
    val lang = LocalAppLanguage.current
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth(),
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

internal sealed interface DominantTriggerSummary {
    data class None(val text: String) : DominantTriggerSummary

    data class Triggers(val names: List<String>, val dayCount: String) : DominantTriggerSummary

    data class SeveralFactors(val caption: String, val names: List<String>) : DominantTriggerSummary
}

internal fun dominantTriggerSummary(result: CorrelationResult, lang: AppLanguage): DominantTriggerSummary {
    val triggers = result.dominantTriggers
    if (triggers.isEmpty() || result.dominantCount <= 0) {
        return DominantTriggerSummary.None(AppStrings.get("analysis.none", lang))
    }
    val days = "(" + AppStrings.getPlural("analysis.day_count", result.dominantCount, lang)
        .replace("{count}", result.dominantCount.toString()) + ")"
    val names = triggers.map { it.displayName(lang) }
    return if (result.dominantCount == 1 && triggers.size > 3) {
        DominantTriggerSummary.SeveralFactors("${AppStrings.get("analysis.several_factors", lang)} $days", names)
    } else {
        DominantTriggerSummary.Triggers(names, days)
    }
}

internal const val DOMINANT_TRIGGER_CHIPS_TAG = "dominant-trigger-chips"
internal const val DOMINANT_TRIGGER_CHIP_TAG = "dominant-trigger-chip"
internal const val DOMINANT_TRIGGER_CHIP_TEXT_TAG = "dominant-trigger-chip-text"
internal const val OVERLAPS_LOCATION_INFO_TAG = "overlaps-location-info"

@Composable
internal fun OverlapsLocationInfo(lang: AppLanguage, modifier: Modifier = Modifier) {
    Text(
        text = AppStrings.get("analysis.overlaps_location_info", lang),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.testTag(OVERLAPS_LOCATION_INFO_TAG)
    )
}

@Composable
private fun DominantTriggerChips(caption: String?, names: List<String>, dayCount: String?) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(DOMINANT_TRIGGER_CHIPS_TAG)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        if (caption != null) {
            Text(
                text = caption,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        names.forEach { name ->
            Surface(
                modifier = Modifier.testTag(DOMINANT_TRIGGER_CHIP_TAG),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag(DOMINANT_TRIGGER_CHIP_TEXT_TAG)
                )
            }
        }
        if (dayCount != null) {
            Text(
                text = dayCount,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
internal fun DominantTriggerHeader(result: CorrelationResult) {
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
        when (val summary = dominantTriggerSummary(result, lang)) {
            is DominantTriggerSummary.None -> Text(
                text = summary.text,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
            is DominantTriggerSummary.Triggers ->
                DominantTriggerChips(caption = null, names = summary.names, dayCount = summary.dayCount)
            is DominantTriggerSummary.SeveralFactors ->
                DominantTriggerChips(caption = summary.caption, names = summary.names, dayCount = null)
        }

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

        SeverityLegendRow(spacing = 16.dp) {
            LegendItem(ee.nano.ui.theme.SeverityLow, severityRangeLabel(OieSeverity.LOW, null, lang))
            LegendItem(ee.nano.ui.theme.SeverityModerate, severityRangeLabel(OieSeverity.MODERATE, null, lang))
            LegendItem(ee.nano.ui.theme.SeverityHigh, severityRangeLabel(OieSeverity.HIGH, null, lang))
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
    markedDayItem: Triple<Pair<String, String>, Int, Pair<Int, Int>>?,
    symptomItems: List<Triple<Pair<String, String>, Int, Pair<Int, Int>>>
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        if (markedDayItem != null) {
            val (info, count, breakdown) = markedDayItem
            FrequencyRow(info.first, info.second, count, breakdown.first, breakdown.second)
            if (symptomItems.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.subtleDivider,
                    thickness = 0.5.dp
                )
            }
        }

        symptomItems.take(if (markedDayItem != null) 4 else 5).forEach { (info, count, breakdown) ->
            FrequencyRow(info.first, info.second, count, breakdown.first, breakdown.second)
        }
    }
}

@Composable
private fun FrequencyRow(icon: String, name: String, count: Int, medicated: Int, nonMedicated: Int) {
    val lang = LocalAppLanguage.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = "$name, " + 
                    AppStrings.getPlural("analysis.count_with_breakdown", count, lang)
                        .replace("{total}", count.toString())
                        .replace("{medicated}", medicated.toString())
                        .replace("{nonMedicated}", nonMedicated.toString())
            }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(0.65f)) {
            Text(text = icon, modifier = Modifier.size(24.dp), textAlign = TextAlign.Center)
            Spacer(Modifier.width(8.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        Spacer(Modifier.width(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically, 
            modifier = Modifier.weight(0.35f),
            horizontalArrangement = Arrangement.End
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (medicated > 0) {
                Spacer(Modifier.width(8.dp))
                Text(text = "💊", fontSize = 14.sp)
                Spacer(Modifier.width(4.dp))
                Text(
                    text = medicated.toString(),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun UnavailableLocationsNote(
    stations: Set<OieStation>,
    excludedRecordCount: Int,
    lang: AppLanguage
) {
    val names = stations.sortedBy { it.id }.joinToString(", ") { it.name(lang) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            modifier = Modifier.padding(12.dp).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("ℹ️", fontSize = 20.sp, modifier = Modifier.clearAndSetSemantics {})
            Text(
                text = String.format(
                    Locale.ROOT,
                    AppStrings.getPlural("analysis.overlaps_location_unavailable", excludedRecordCount, lang),
                    names,
                    excludedRecordCount
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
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
            modifier = Modifier.padding(12.dp).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("ℹ️", fontSize = 20.sp, modifier = Modifier.clearAndSetSemantics {})
            Text(
                text = AppStrings.get("analysis.missing_oie_data", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}
