package ee.nano.ui.analysis.components

import ee.nano.ui.analysis.AnalysisLoadError
import ee.nano.ui.analysis.sourceServerDetailKey
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.DoseGroup
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.ui.analysis.SelectedComparisonEvidence
import ee.nano.ui.common.MarkedDayMark
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.compose.ui.tooling.preview.PreviewLightDark
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.theme.ChartTextSize
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.ui.theme.Spacing

@Composable
fun EffectivenessTimeline(
    uiState: EffectivenessTimelineUiState,
    modifier: Modifier = Modifier,
    selectedEvidence: SelectedComparisonEvidence? = null,
    onRetry: () -> Unit,
    onDayClick: (DailyEffectiveness) -> Unit = {}
) {
    val lang = LocalAppLanguage.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 120.dp),
        contentAlignment = Alignment.Center
    ) {
        when (uiState) {
            is EffectivenessTimelineUiState.Loading -> {
                CircularProgressIndicator()
            }
            is EffectivenessTimelineUiState.Error -> AnalysisLoadError(
                titleKey = "timeline.error",
                retryKey = "timeline.retry",
                detailKey = sourceServerDetailKey(uiState.sourceServerFailure),
                onRetry = onRetry
            )
            is EffectivenessTimelineUiState.RangeTooLong -> {
                Text(
                    text = AppStrings.get("timeline.error.range_too_long", lang),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = Spacing.xl),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            is EffectivenessTimelineUiState.Success -> {
                if (uiState.analysis.timeline.isEmpty()) {
                    Text(
                        text = AppStrings.get("timeline.empty", lang),
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth().wrapContentHeight(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                        ) {
                            items(
                                items = uiState.analysis.timeline,
                                key = { it.date }
                            ) { day ->
                                TimelineColumn(
                                    dayData = day,
                                    selectedEvidence = selectedEvidence,
                                    filter = uiState.analysis.filter,
                                    onClick = { onDayClick(day) }
                                )
                            }
                        }
                        if (uiState.analysis.timeline.any { it.shown.hasDayMark }) {
                            MarkedDayLegend()
                        }
                        if (uiState.analysis.timeline.any { it.shown.doses.group == DoseGroup.OTHER_ONLY }) {
                            OtherMedicineLegend()
                        }
                        if (uiState.analysis.timeline.any { it.isPollenUnknown }) {
                            UnknownDayLegend()
                        }
                    }
                }
            }
        }
    }
}

internal const val TIMELINE_UNKNOWN_LEGEND_TAG = "timeline-unknown-legend"
internal const val TIMELINE_MARKED_DAY_LEGEND_TAG = "timeline-marked-day-legend"
internal const val TIMELINE_OTHER_MEDICINE_LEGEND_TAG = "timeline-other-medicine-legend"

@Composable
private fun OtherMedicineLegend() {
    val lang = LocalAppLanguage.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            .semantics(mergeDescendants = true) {}
            .testTag(TIMELINE_OTHER_MEDICINE_LEGEND_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        OtherMedicineMark()
        Text(
            text = AppStrings.get("timeline.legend.other_medicine", lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MarkedDayLegend() {
    val lang = LocalAppLanguage.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            .semantics(mergeDescendants = true) {}
            .testTag(TIMELINE_MARKED_DAY_LEGEND_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        MarkedDayMark(modifier = Modifier.clearAndSetSemantics {}, fontSize = ChartTextSize.MarkedDayIcon)
        Text(
            text = AppStrings.get("timeline.marked_day", lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun UnknownDayLegend() {
    val lang = LocalAppLanguage.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            .semantics(mergeDescendants = true) {}
            .testTag(TIMELINE_UNKNOWN_LEGEND_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        UnknownPollenBadge(size = 20.dp)
        Text(
            text = AppStrings.get("timeline.legend.unknown", lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@PreviewLightDark
@Composable
private fun EffectivenessTimelinePreview() {
    PollenPreviewTheme {
        val sampleDay = DailyEffectiveness(
            date = "2026-08-10",
            dominantPollen = PollenIndicator.BIRCH,
            pollenSeverity = PollenSeverity.HIGH,
            hasSymptoms = true,
            hasMarkedDay = true,
            symptoms = listOf(SymptomRecord(1, "sneezing", "🤧")),
            isMedicationDay = true,
            isMedicationCourseActive = true,
            medications = listOf(MedicationRecord(1, "Cetirizine"))
        )
        EffectivenessTimeline(
            uiState = EffectivenessTimelineUiState.Success(
                EffectivenessAnalysis(listOf(sampleDay), emptyList())
            ),
            selectedEvidence = null,
            onRetry = {},
            onDayClick = {}
        )
    }
}
