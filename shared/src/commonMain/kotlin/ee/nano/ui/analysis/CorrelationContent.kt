package ee.nano.ui.analysis

import ee.nano.ui.common.InfoNote
import ee.nano.ui.common.RowIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity.HIGH
import ee.nano.domain.enum.PollenSeverity.LOW
import ee.nano.domain.enum.PollenSeverity.MODERATE
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.MedicationCohort
import ee.nano.ui.analysis.components.DailySummaryBottomSheet
import ee.nano.ui.analysis.components.EffectivenessTimeline
import ee.nano.ui.analysis.components.MedicationComparisonOverview
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.common.StandardCard
import ee.nano.ui.pollen.SavedPollenCopyNote
import ee.nano.ui.pollen.SeverityLegendRow
import ee.nano.ui.pollen.severityRangeLabel
import ee.nano.ui.theme.subtleDivider
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import ee.nano.util.formatTemplate
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.SeverityHigh
import ee.nano.ui.theme.SeverityLow
import ee.nano.ui.theme.SeverityModerate
import ee.nano.ui.theme.Spacing
import androidx.compose.foundation.shape.CircleShape

@Composable
internal fun CorrelationContent(
    correlation: CorrelationUiState,
    timeline: TimelineScreenState,
    modifier: Modifier = Modifier,
    filterNames: OverlapFilterNames = OverlapFilterNames(),
    scrollingHeader: (@Composable () -> Unit)? = null,
    onEvent: (AnalysisEvent) -> Unit
) {
    val timelineState = timeline.timeline
    val filterGaps = (timelineState as? EffectivenessTimelineUiState.Success)?.analysis?.filterGaps.orEmpty()
    val leadingContent: @Composable () -> Unit = {
        scrollingHeader?.invoke()
        if (filterGaps.isNotEmpty()) FilterGapNote(filterGaps, filterNames, onEvent = onEvent)
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (scrollingHeader != null && !correlation.hasList(timelineState)) scrollingHeader()
        Box(modifier = Modifier.fillMaxSize()) {
            CorrelationStateContent(correlation, timeline, filterNames, leadingContent, onEvent)
            OpenDaySheet(timeline, onEvent)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpenDaySheet(timeline: TimelineScreenState, onEvent: (AnalysisEvent) -> Unit) {
    val selectedDay = timeline.selectedDay ?: return
    val analysis = (timeline.timeline as? EffectivenessTimelineUiState.Success)?.analysis
    DailySummaryBottomSheet(
        timeline = analysis?.timeline ?: emptyList(),
        initialDate = selectedDay.date,
        selectedEvidence = timeline.selectedEvidence,
        filter = analysis?.filter ?: OverlapFilter(),
        onDismissRequest = { onEvent(AnalysisEvent.TimelineDaySelected(null)) },
        onLanguageChanged = { onEvent(AnalysisEvent.LanguageChanged(it)) }
    )
}

@Composable
private fun BoxScope.CorrelationStateContent(
    correlation: CorrelationUiState,
    timeline: TimelineScreenState,
    filterNames: OverlapFilterNames,
    leadingContent: @Composable () -> Unit,
    onEvent: (AnalysisEvent) -> Unit
) {
    val timelineState = timeline.timeline
    val selectedEvidence = timeline.selectedEvidence
    val onTimelineRetry = { onEvent(AnalysisEvent.RetryTimeline) }
    val onTimelineDayClick = { day: DailyEffectiveness -> onEvent(AnalysisEvent.TimelineDaySelected(day)) }
    val onSelectEvidence = { indicator: PollenIndicator, cohort: MedicationCohort -> onEvent(AnalysisEvent.EvidenceSelected(indicator, cohort)) }
    val onClearEvidence = { onEvent(AnalysisEvent.EvidenceCleared) }

    when (correlation) {
        is CorrelationUiState.Loading -> {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary
            )
        }
        is CorrelationUiState.Error -> CorrelationErrorContent(
            modifier = Modifier.align(Alignment.Center),
            sourceServerFailure = correlation.sourceServerFailure,
            onRetry = { onEvent(AnalysisEvent.RetryCorrelation) }
        )
        is CorrelationUiState.RangeTooLong -> CorrelationRangeTooLongContent(Modifier.align(Alignment.Center))
        is CorrelationUiState.Ready -> {
            CorrelationResultCard(
                result = correlation.result,
                timelineState = timelineState,
                selectedEvidence = selectedEvidence,
                onTimelineRetry = onTimelineRetry,
                onTimelineDayClick = onTimelineDayClick,
                onSelectEvidence = onSelectEvidence,
                onClearEvidence = onClearEvidence,
                unavailableStations = correlation.unavailableStations,
                excludedRecordCount = correlation.excludedRecordCount,
                filterNames = filterNames,
                leadingContent = leadingContent
            )
        }
        is CorrelationUiState.Empty -> {
            CorrelationEmptyContent(
                hasAnyDataOverall = correlation.hasAnyDataOverall,
                timelineState = timelineState,
                selectedEvidence = selectedEvidence,
                onOpenDiary = { onEvent(AnalysisEvent.OpenDiary) },
                onTimelineRetry = onTimelineRetry,
                onTimelineDayClick = onTimelineDayClick,
                onSelectEvidence = onSelectEvidence,
                onClearEvidence = onClearEvidence,
                filterNames = filterNames,
                leadingContent = leadingContent
            )
        }
    }
}

@Composable
private fun LeadingColumn(leadingContent: @Composable () -> Unit, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        leadingContent()
        content()
    }
}

private fun CorrelationUiState.hasList(timeline: EffectivenessTimelineUiState): Boolean = when (this) {
    is CorrelationUiState.Ready -> true
    is CorrelationUiState.Empty -> hasRecordedEvidence(timeline) != false
    else -> false
}

private fun hasRecordedEvidence(timeline: EffectivenessTimelineUiState): Boolean? =
    (timeline as? EffectivenessTimelineUiState.Success)?.analysis?.timeline?.any { day ->
        day.hasMarkedDay || day.hasSymptoms || day.isMedicationDay || day.isMedicationCourseActive
    }

@Composable
private fun CorrelationRangeTooLongContent(modifier: Modifier) {
    Text(
        text = AppStrings.get("timeline.error.range_too_long", LocalAppLanguage.current),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = Spacing.xl)
    )
}

@Composable
internal fun CorrelationErrorContent(
    modifier: Modifier = Modifier,
    sourceServerFailure: Boolean = false,
    onRetry: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        AnalysisLoadError(
            titleKey = "error.title",
            retryKey = "error.retry",
            detailKey = sourceServerDetailKey(sourceServerFailure),
            onRetry = onRetry
        )
        ColorLegend()
    }
}

@Composable
internal fun CorrelationResultCard(
    result: CorrelationResult,
    timelineState: EffectivenessTimelineUiState,
    selectedEvidence: SelectedComparisonEvidence?,
    onTimelineRetry: () -> Unit,
    onTimelineDayClick: (DailyEffectiveness) -> Unit,
    modifier: Modifier = Modifier,
    onSelectEvidence: (PollenIndicator, MedicationCohort) -> Unit = { _, _ -> },
    onClearEvidence: () -> Unit = {},
    unavailableStations: Set<PollenStation> = emptySet(),
    excludedRecordCount: Int = 0,
    filterNames: OverlapFilterNames = OverlapFilterNames(),
    leadingContent: @Composable () -> Unit = {}
) {
    val lang = LocalAppLanguage.current

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("recorded-patterns-ready-list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg)
        ) {
            item(key = "correlation-summary") {
                LeadingColumn(leadingContent) {
                    StandardCard(
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth(),
                        elevation = 2.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(Spacing.lg),
                            verticalArrangement = Arrangement.spacedBy(Spacing.lg)
                        ) {
                            result.savedCopyUpTo?.let { SavedPollenCopyNote(it) }

                            if (unavailableStations.isNotEmpty()) {
                                UnavailableLocationsNote(unavailableStations, excludedRecordCount, lang)
                            }

                            OverlapsLocationInfo(lang)

                            if (!result.isPollenDataAvailable) {
                                MissingPollenDataInfo(lang)
                            }

                            DominantTriggerHeader(result)

                            HorizontalDivider(color = MaterialTheme.colorScheme.subtleDivider)

                            SymptomPollenValueSections(
                                markedDayPollenValues = result.markedDayPollenValues,
                                markedDayTotalCount = result.markedDayCount,
                                markedDayMedicatedCount = result.markedDayMedicatedCount,
                                markedDayNonMedicatedCount = result.markedDayNonMedicatedCount,
                                allergySymptomPollenValues = result.allergySymptomPollenValues,
                                markedDayOtherMedicineCount = result.markedDayOtherMedicineCount,
                                filter = result.filter
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.subtleDivider)

                            ColorLegend()

                            if (result.symptomFrequency.isNotEmpty() || result.markedDayCount > 0) {
                                val markedDayItem = if (result.markedDayCount > 0) {
                                    FrequencyItem(
                                        icon = MARKED_DAY_ICON,
                                        name = AppStrings.get("pollen.marked_day_default", lang),
                                        count = result.markedDayCount,
                                        medicated = result.markedDayMedicatedCount,
                                        nonMedicated = result.markedDayNonMedicatedCount,
                                        otherMedicine = result.markedDayOtherMedicineCount
                                    )
                                } else null

                                val symptomItems = result.symptomFrequency.map {
                                    FrequencyItem(
                                        icon = it.symptom.icon,
                                        name = AppStrings.translateSymptomName(it.symptom.nameEt, lang),
                                        count = it.totalCount,
                                        medicated = it.medicatedCount,
                                        nonMedicated = it.nonMedicatedCount,
                                        otherMedicine = it.otherMedicineCount
                                    )
                                }.sortedByDescending { it.count }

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
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs)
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
                                Text(
                                    text = AppStrings.get("analysis.no_entry_note", lang),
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
                    onClearEvidence = onClearEvidence,
                    filterNames = filterNames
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
    modifier: Modifier = Modifier,
    onSelectEvidence: (PollenIndicator, MedicationCohort) -> Unit = { _, _ -> },
    onClearEvidence: () -> Unit = {},
    filterNames: OverlapFilterNames = OverlapFilterNames(),
    leadingContent: @Composable () -> Unit = {}
) {
    if (hasRecordedEvidence(timelineState) == false) {
        CorrelationAnonymousContent(
            hasAnyDataOverall = hasAnyDataOverall,
            onOpenDiary = onOpenDiary,
            modifier = modifier
        )
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("correlation-empty-timeline-list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        item(key = "overlaps-location-info") {
            LeadingColumn(leadingContent) {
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
                onClearEvidence = onClearEvidence,
                filterNames = filterNames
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
    onSelectEvidence: (PollenIndicator, MedicationCohort) -> Unit,
    onClearEvidence: () -> Unit,
    filterNames: OverlapFilterNames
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
            onClearSelection = onClearEvidence,
            filterNames = filterNames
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
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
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
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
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
                        .padding(horizontal = Spacing.md, vertical = 6.dp)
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
internal fun DominantTriggerHeader(result: CorrelationResult, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = AppStrings.get("analysis.dominant_trigger", lang),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(Spacing.xs))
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

        Spacer(Modifier.height(Spacing.sm))

        val contextStr = AppStrings.get(if (result.filter.everySymptom) "analysis.symptom_context" else "analysis.symptom_context_chosen", lang)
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
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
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

        SeverityLegendRow(
            spacing = 16.dp,
            last = { LegendItem(SeverityHigh, severityRangeLabel(HIGH, null, lang)) }
        ) {
            LegendItem(SeverityLow, severityRangeLabel(LOW, null, lang))
            LegendItem(SeverityModerate, severityRangeLabel(MODERATE, null, lang))
        }
    }
}

@Composable
private fun LegendItem(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(color, CircleShape)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private data class FrequencyItem(
    val icon: String,
    val name: String,
    val count: Int,
    val medicated: Int,
    val nonMedicated: Int,
    val otherMedicine: Int
)

@Composable
private fun FrequencySection(
    title: String,
    markedDayItem: FrequencyItem?,
    symptomItems: List<FrequencyItem>
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        if (markedDayItem != null) {
            FrequencyRow(markedDayItem)
            if (symptomItems.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = Spacing.xs, horizontal = Spacing.lg),
                    color = MaterialTheme.colorScheme.subtleDivider,
                    thickness = 0.5.dp
                )
            }
        }

        symptomItems.take(if (markedDayItem != null) 4 else 5).forEach { FrequencyRow(it) }
    }
}

@Composable
private fun FrequencyRow(item: FrequencyItem) {
    val lang = LocalAppLanguage.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = "${item.name}, " +
                    countBreakdownText(item.count, item.medicated, item.nonMedicated, item.otherMedicine, lang)
            }
            .padding(vertical = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(0.65f)) {
            RowIcon(item.icon)
            Spacer(Modifier.width(Spacing.sm))
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        Spacer(Modifier.width(Spacing.sm))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(0.35f),
            horizontalArrangement = Arrangement.End
        ) {
            Text(
                text = item.count.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (item.medicated > 0) {
                Spacer(Modifier.width(Spacing.sm))
                Text(text = "💊", fontSize = EmojiSize.Inline)
                Spacer(Modifier.width(Spacing.xs))
                Text(
                    text = item.medicated.toString(),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            if (item.otherMedicine > 0) {
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = otherMedicineText(item.otherMedicine, lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun UnavailableLocationsNote(
    stations: Set<PollenStation>,
    excludedRecordCount: Int,
    lang: AppLanguage
) {
    val names = stations.sortedBy { it.id }.joinToString(", ") { it.name(lang) }

    InfoNote(
        text = formatTemplate(
            AppStrings.getPlural("analysis.overlaps_location_unavailable", excludedRecordCount, lang),
            names,
            excludedRecordCount,
        ),
        warning = true
    )
}

@Composable
private fun MissingPollenDataInfo(lang: AppLanguage) {
    InfoNote(AppStrings.get("analysis.missing_pollen_data", lang))
}
