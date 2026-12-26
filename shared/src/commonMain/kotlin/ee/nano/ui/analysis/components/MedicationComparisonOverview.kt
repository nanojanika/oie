package ee.nano.ui.analysis.components

import ee.nano.ui.common.InfoNote
import ee.nano.ui.common.RowIcon
import ee.nano.ui.common.describedByParent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.pollen.SavedPollenCopyNote
import ee.nano.ui.analysis.AnalysisLoadError
import ee.nano.ui.analysis.sourceServerDetailKey
import ee.nano.ui.theme.nestedCardHintText
import ee.nano.ui.analysis.OverlapFilterNames
import ee.nano.util.AppLanguage
import ee.nano.domain.model.*
import ee.nano.domain.model.MedicationCohort.MEDICATION
import ee.nano.domain.model.MedicationCohort.NON_MEDICATION
import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.enum.PollenIndicator
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.ui.analysis.SelectedComparisonEvidence
import ee.nano.ui.analysis.formatPollenAverage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.RoundingUtils
import ee.nano.util.formatTemplate
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.theme.textColor
import ee.nano.ui.theme.subtleDivider

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.labelTiny
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.SeverityTints
import ee.nano.ui.common.outlinedAssistChipBorder

@Composable
internal fun MedicationComparisonOverview(
    uiState: EffectivenessTimelineUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    selectedEvidence: SelectedComparisonEvidence? = null,
    onSelectEvidence: (PollenIndicator, MedicationCohort) -> Unit = { _, _ -> },
    onClearSelection: () -> Unit = {},
    filterNames: OverlapFilterNames = OverlapFilterNames()
) {
    val lang = LocalAppLanguage.current

    Column(modifier = modifier.fillMaxWidth()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Text(
                text = AppStrings.get("analysis.effectiveness.title", lang),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
            if (selectedEvidence != null) {
                AssistChip(
                    onClick = onClearSelection,
                    border = outlinedAssistChipBorder(),
                    label = { Text(AppStrings.get("analysis.effectiveness.action.clear", lang)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize)
                        )
                    },
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .testTag("evidence-selection-clear")
                )
            }
        }

        when (uiState) {
            is EffectivenessTimelineUiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing.xxl)
                        .semantics {
                            contentDescription = AppStrings.get("loading", lang)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
            is EffectivenessTimelineUiState.Error -> AnalysisLoadError(
                titleKey = "timeline.error",
                retryKey = "timeline.retry",
                detailKey = sourceServerDetailKey(uiState.sourceServerFailure),
                onRetry = onRetry,
                modifier = Modifier.padding(Spacing.lg),
                showLegend = true
            )
            is EffectivenessTimelineUiState.RangeTooLong -> {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(Spacing.xl),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = AppStrings.get("timeline.error.range_too_long", lang),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            is EffectivenessTimelineUiState.Success -> {
                if (uiState.analysis.timeline.isEmpty()) {
                    EmptyState(lang)
                } else {
                    unavailableSelectedCityNote(uiState.analysis, lang)?.let { note ->
                        InfoNote(
                            text = note,
                            modifier = Modifier
                                .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
                                .testTag(MEDICATION_COMPARISON_UNAVAILABLE_NOTE_TAG),
                            warning = true
                        )
                    }
                    if (uiState.analysis.deviceRecordsOnly) {
                        InfoNote(
                            text = AppStrings.get("analysis.device_records_only", lang),
                            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                            warning = true
                        )
                    }
                    uiState.analysis.savedCopyUpTo?.let { upTo ->
                        SavedPollenCopyNote(upTo, Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs))
                    }

                    val allComparisons = uiState.analysis.pollenComparisons.filter { it.hasDays }

                    if (allComparisons.isNotEmpty()) {
                        Text(
                            text = AppStrings.get("analysis.effectiveness.medication_day_meaning", lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = Spacing.lg).testTag(MEDICATION_DAY_MEANING_TAG)
                        )
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val cardWidth = (maxWidth * 0.85f).coerceAtMost(320.dp)
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalFadingEdges(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                            ) {
                                items(allComparisons, key = { it.indicator }) { comparison ->
                                    PollenComparisonCard(
                                        comparison = comparison,
                                        modifier = Modifier.width(cardWidth),
                                        selectedEvidence = selectedEvidence,
                                        onSelectEvidence = onSelectEvidence,
                                        filter = uiState.analysis.filter,
                                        filterNames = filterNames
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.analysis.pollenComparisons.isNotEmpty()) {
                        Text(
                            text = AppStrings.get("analysis.effectiveness.interpretation.disclaimer", lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier
                                .padding(horizontal = Spacing.xl, vertical = Spacing.md)
                                .fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = AppStrings.get("analysis.no_entry_note", lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier
                                .padding(start = Spacing.xl, end = Spacing.xl, bottom = Spacing.md)
                                .fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(Spacing.sm))
    }
}

internal const val MEDICATION_DAY_MEANING_TAG = "medication-day-meaning"
internal const val MEDICATION_COMPARISON_UNAVAILABLE_NOTE_TAG = "medication-comparison-unavailable-note"

internal fun unavailableSelectedCityNote(analysis: EffectivenessAnalysis, lang: AppLanguage): String? {
    val station = analysis.failedSelectedStation ?: return null
    return formatTemplate(
        AppStrings.get("analysis.effectiveness.selected_city_unavailable", lang),
        station.name(lang),
    )
}

@Composable
private fun EmptyState(lang: AppLanguage) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(Spacing.xxl)
            .semantics(mergeDescendants = true) {
                contentDescription = "${AppStrings.get("analysis.effectiveness.not_ready.title", lang)}. ${AppStrings.get("analysis.effectiveness.not_ready.body", lang)}"
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = AppStrings.get("analysis.effectiveness.not_ready.title", lang),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.describedByParent()
        )
        Spacer(modifier = Modifier.height(Spacing.sm))
        Text(
            text = AppStrings.get("analysis.effectiveness.not_ready.body", lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.describedByParent()
        )
    }
}

@Composable
internal fun PollenComparisonCard(
    comparison: PollenComparison,
    modifier: Modifier = Modifier,
    selectedEvidence: SelectedComparisonEvidence? = null,
    onSelectEvidence: (PollenIndicator, MedicationCohort) -> Unit = { _, _ -> },
    filter: OverlapFilter = OverlapFilter(),
    filterNames: OverlapFilterNames = OverlapFilterNames()
) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = SeverityTints.ComparisonCard)
        )
    ) {
        Column(modifier = Modifier.padding(Spacing.lg)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = comparison.indicator.icon, fontSize = EmojiSize.Control)
                    Spacer(modifier = Modifier.width(Spacing.sm))
                    Text(
                        text = comparison.indicator.displayName(lang),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (comparison.hasDays) {
                Spacer(modifier = Modifier.height(Spacing.lg))
                DetailedComparisonSection(
                    indicator = comparison.indicator,
                    evidence = comparison.evidence,
                    summaryTexts = comparisonSummaryTexts(comparison, filter, filterNames, lang),
                    selectedCohort = selectedEvidence
                        ?.takeIf { it.indicator == comparison.indicator }
                        ?.cohort,
                    onSelectCohort = { cohort -> onSelectEvidence(comparison.indicator, cohort) }
                )
            }
        }
    }
}

@Composable
private fun DetailedComparisonSection(
    indicator: PollenIndicator,
    evidence: ComparisonEvidence,
    summaryTexts: ComparisonSummaryTexts,
    selectedCohort: MedicationCohort?,
    onSelectCohort: (MedicationCohort) -> Unit
) {
    val lang = LocalAppLanguage.current

    val medStats = evidence.medicationStats
    val nonMedStats = evidence.nonMedicationStats

    val medDenominator = medStats.denominator
    val nonMedDenominator = nonMedStats.denominator

    val medSymptoms = medStats.symptomFrequencies.associateBy { it.symptom.id }
    val nonMedSymptoms = nonMedStats.symptomFrequencies.associateBy { it.symptom.id }

    val allSymptomIds = (medSymptoms.keys + nonMedSymptoms.keys).toList()
    val allSymptoms = allSymptomIds.mapNotNull { id ->
        (medSymptoms[id] ?: nonMedSymptoms[id])?.symptom
    }.distinctBy { it.id }.sortedBy { it.nameEt }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        Text(
            text = AppStrings.get("analysis.effectiveness.detailed_overview", lang),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val medDayLabel = AppStrings.getPlural("analysis.day_count", medStats.denominator, lang).replace("{count}", medStats.denominator.toString())
            val nonMedDayLabel = AppStrings.getPlural("analysis.day_count", nonMedStats.denominator, lang).replace("{count}", nonMedStats.denominator.toString())
            val medRatePercent = RoundingUtils.wholePercentageOf(medStats.numerator, medDenominator)
            val nonMedRatePercent = RoundingUtils.wholePercentageOf(nonMedStats.numerator, nonMedDenominator)

            Spacer(modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(Spacing.sm))
            Spacer(modifier = Modifier.weight(0.5f))

            Spacer(modifier = Modifier.width(Spacing.xs))
            CohortHeader(
                indicator = indicator,
                cohort = MEDICATION,
                icon = "💊",
                label = summaryTexts.medicationLabel,
                summary = "($medDayLabel, $medRatePercent%)",
                isSelected = selectedCohort == MEDICATION,
                onSelect = { onSelectCohort(MEDICATION) },
                modifier = Modifier.weight(0.25f)
            )
            Spacer(modifier = Modifier.width(Spacing.xs))
            CohortHeader(
                indicator = indicator,
                cohort = NON_MEDICATION,
                icon = "🧪",
                label = AppStrings.get("analysis.effectiveness.non_medication_day", lang),
                summary = "($nonMedDayLabel, $nonMedRatePercent%)",
                isSelected = selectedCohort == NON_MEDICATION,
                onSelect = { onSelectCohort(NON_MEDICATION) },
                modifier = Modifier.weight(0.25f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(Spacing.sm))
            Spacer(modifier = Modifier.weight(0.5f))

            val unit = AppStrings.get("season.unit", lang)

            Text(
                text = if (medDenominator > 0) {
                    AppStrings.get("analysis.effectiveness.avg_pollen", lang)
                        .replace("{value}", formatPollenAverage(medStats.pollenAvg, lang))
                        .replace("{unit}", unit)
                } else "-",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.nestedCardHintText(0.6f),
                modifier = Modifier.weight(0.25f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.width(Spacing.xs))

            Text(
                text = if (nonMedDenominator > 0) {
                    AppStrings.get("analysis.effectiveness.avg_pollen", lang)
                        .replace("{value}", formatPollenAverage(nonMedStats.pollenAvg, lang))
                        .replace("{unit}", unit)
                } else "-",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.nestedCardHintText(0.6f),
                modifier = Modifier.weight(0.25f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(Spacing.xs))

        if (medStats.markedDayCount > 0 || nonMedStats.markedDayCount > 0) {
            ComparisonItemRow(
                icon = MARKED_DAY_ICON,
                name = AppStrings.get("pollen.marked_day_default", lang),
                medCount = medStats.markedDayCount,
                medDenominator = medDenominator,
                nonMedCount = nonMedStats.markedDayCount,
                nonMedDenominator = nonMedDenominator
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = Spacing.xs, horizontal = Spacing.md),
                color = MaterialTheme.colorScheme.subtleDivider,
                thickness = 0.5.dp
            )
        }

        allSymptoms.forEach { symptom ->
            val medCount = medSymptoms[symptom.id]?.count ?: 0
            val nonMedCount = nonMedSymptoms[symptom.id]?.count ?: 0
            ComparisonItemRow(
                icon = symptom.icon,
                name = AppStrings.translateSymptomName(symptom.nameEt, lang),
                medCount = medCount,
                medDenominator = medDenominator,
                nonMedCount = nonMedCount,
                nonMedDenominator = nonMedDenominator
            )
        }

        ComparisonSummary(indicator = indicator, texts = summaryTexts)
    }
}

@Composable
private fun CohortHeader(
    indicator: PollenIndicator,
    cohort: MedicationCohort,
    icon: String,
    label: String,
    summary: String,
    isSelected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val state = AppStrings.get(
        if (isSelected) "analysis.effectiveness.selection.selected"
        else "analysis.effectiveness.selection.not_selected",
        lang
    )
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(
                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent
            )
            .then(
                if (isSelected) {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                } else Modifier
            )
            .selectable(selected = isSelected, role = Role.Button, onClick = onSelect)
            .heightIn(min = 48.dp)
            .padding(vertical = Spacing.xs, horizontal = Spacing.xxs)
            .semantics(mergeDescendants = true) {
                contentDescription = "${indicator.displayName(lang)}, $label, ${summary.removeSurrounding("(", ")")}"
                stateDescription = state
            }
            .testTag("evidence-header-${indicator.name}-${cohort.name}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "$icon $label",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isSelected) FontWeight.Bold else null,
            color = if (isSelected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.nestedCardHintText(0.7f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.describedByParent()
        )
        Text(
            text = summary,
            style = MaterialTheme.typography.labelTiny,
            color = MaterialTheme.colorScheme.nestedCardHintText(0.6f),
            textAlign = TextAlign.Center,
            modifier = Modifier.describedByParent()
        )
    }
}

@Composable
private fun ComparisonItemRow(
    icon: String,
    name: String,
    medCount: Int,
    medDenominator: Int,
    nonMedCount: Int,
    nonMedDenominator: Int
) {
    val medPercent = RoundingUtils.wholePercentageOf(medCount, medDenominator)
    val nonMedPercent = RoundingUtils.wholePercentageOf(nonMedCount, nonMedDenominator)
    val highlight = PollenSeverity.HIGH.textColor(MaterialTheme.colorScheme)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowIcon(icon, fontSize = EmojiSize.Body)
        Spacer(modifier = Modifier.width(Spacing.sm))
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(0.5f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.width(Spacing.xs))
        Column(modifier = Modifier.weight(0.25f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = medCount.toString(),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = if (medCount > nonMedCount && medDenominator > 0 && nonMedDenominator > 0) highlight else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (medDenominator > 0) {
                Text(
                    text = "($medPercent%)",
                    style = MaterialTheme.typography.labelTiny,
                    color = MaterialTheme.colorScheme.nestedCardHintText(0.6f)
                )
            }
        }
        Spacer(modifier = Modifier.width(Spacing.xs))
        Column(modifier = Modifier.weight(0.25f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = nonMedCount.toString(),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = if (nonMedCount > medCount && medDenominator > 0 && nonMedDenominator > 0) highlight else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (nonMedDenominator > 0) {
                Text(
                    text = "($nonMedPercent%)",
                    style = MaterialTheme.typography.labelTiny,
                    color = MaterialTheme.colorScheme.nestedCardHintText(0.6f)
                )
            }
        }
    }
}

@Composable
private fun Modifier.horizontalFadingEdges() = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val edgeWidth = 32.dp.toPx()
        val width = size.width

        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color.Black),
                startX = 0f,
                endX = edgeWidth
            ),
            blendMode = BlendMode.DstIn
        )

        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Black, Color.Transparent),
                startX = width - edgeWidth,
                endX = width
            ),
            blendMode = BlendMode.DstIn
        )
    }
