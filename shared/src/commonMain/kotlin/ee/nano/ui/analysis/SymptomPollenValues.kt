package ee.nano.ui.analysis

import ee.nano.ui.common.InfoNote
import ee.nano.ui.common.iconTint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.analysis.PollenValueSummary
import ee.nano.domain.analysis.SymptomPollenSummary
import ee.nano.domain.analysis.hasSeverityTieBreak
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.theme.nestedCardHintText
import ee.nano.ui.theme.subtleDivider
import ee.nano.ui.theme.textColor
import ee.nano.util.AppLanguage
import ee.nano.util.AppLanguage.ET
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.collatorComparator
import ee.nano.util.toNumberFormatText
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.labelExtraSmall
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.SeverityTints
import ee.nano.ui.theme.levelMark

private val MIN_SUB_CARD_WIDTH = 150.dp

internal fun formatPollenAverage(value: Float, lang: AppLanguage): String =
    if (lang == ET) {
        value.toNumberFormatText(maxFractionDigits = 1, decimalSeparator = ',', minusSign = "\u2212")
    } else {
        value.toNumberFormatText(maxFractionDigits = 1, decimalSeparator = '.', minusSign = "-")
    }

internal fun otherMedicineText(count: Int, lang: AppLanguage): String =
    AppStrings.get("analysis.other_medicine_count", lang).replace("{count}", count.toString())

internal fun countBreakdownText(total: Int, medicated: Int, nonMedicated: Int, otherMedicine: Int, lang: AppLanguage): String {
    val split = AppStrings.getPlural("analysis.count_with_breakdown", total, lang)
        .replace("{total}", total.toString())
        .replace("{medicated}", medicated.toString())
        .replace("{nonMedicated}", nonMedicated.toString())
    return if (otherMedicine > 0) "$split, ${otherMedicineText(otherMedicine, lang)}" else split
}

internal fun pollenValueAccessibilityText(
    symptomName: String,
    pollenValue: PollenValueSummary,
    lang: AppLanguage,
    withLevel: Boolean = false
): String {
    val countBreakdown = countBreakdownText(
        pollenValue.totalCount,
        pollenValue.medicatedCount,
        pollenValue.nonMedicatedCount,
        pollenValue.otherMedicineCount,
        lang
    )

    val exposureInfo = AppStrings.getPlural("analysis.exposure_info", pollenValue.exposedCount, lang)
        .replace("{exposed}", pollenValue.exposedCount.toString())

    val base = fillPlaceholders(AppStrings.get("analysis.symptom_pollen.accessibility", lang)) { name ->
        when (name) {
            "symptom" -> symptomName
            "pollen" -> pollenValue.indicator.displayName(lang)
            "value" -> formatPollenAverage(pollenValue.averageValue, lang)
            "unit" -> AppStrings.get("season.unit", lang)
            else -> null
        }
    }

    val level = PollenSeverity.fromMeasured(pollenValue.averageValue, pollenValue.indicator)
    val levelPart = if (withLevel && level != PollenSeverity.NONE) ", ${level.label(lang)}" else ""
    return "$base$levelPart ($countBreakdown, $exposureInfo)"
}

internal fun fillPlaceholders(template: String, valueOf: (String) -> String?): String {
    val out = StringBuilder(template.length + PLACEHOLDER_EXTRA_CAPACITY)
    var index = 0
    while (index < template.length) {
        val end = if (template[index] == '{') template.indexOf('}', index + 1) else -1
        val value = if (end > index) valueOf(template.substring(index + 1, end)) else null
        if (value != null) {
            out.append(value)
            index = end + 1
        } else {
            out.append(template[index])
            index++
        }
    }
    return out.toString()
}

private const val PLACEHOLDER_EXTRA_CAPACITY = 64

internal fun showStrongAllergenHint(
    markedDayPollenValues: List<PollenValueSummary>,
    allergySymptomPollenValues: List<SymptomPollenSummary>
): Boolean = hasSeverityTieBreak(markedDayPollenValues) ||
    allergySymptomPollenValues.any { hasSeverityTieBreak(it.pollenValues) }

@Composable
internal fun SymptomPollenValueSections(
    markedDayPollenValues: List<PollenValueSummary>,
    markedDayTotalCount: Int,
    markedDayMedicatedCount: Int,
    markedDayNonMedicatedCount: Int,
    allergySymptomPollenValues: List<SymptomPollenSummary>,
    modifier: Modifier = Modifier,
    markedDayOtherMedicineCount: Int = 0,
    filter: OverlapFilter = OverlapFilter()
) {
    val lang = LocalAppLanguage.current
    val markedDayName = AppStrings.get("pollen.marked_day_default", lang)
    val symptomCollator = remember(lang) { collatorComparator(if (lang == ET) "et-EE" else "en") }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        if (filter.showsDayMarks) {
            Text(
                text = AppStrings.get("analysis.marked_day_impact", lang),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = Spacing.xs)
            )

            Box(
                modifier = Modifier.fillMaxWidth()
            ) {
                SymptomPollenValueSection(
                    sectionKey = "markedDay",
                    icon = MARKED_DAY_ICON,
                    symptomName = markedDayName,
                    pollenValues = markedDayPollenValues,
                    totalCount = markedDayTotalCount,
                    medicatedCount = markedDayMedicatedCount,
                    nonMedicatedCount = markedDayNonMedicatedCount,
                    otherMedicineCount = markedDayOtherMedicineCount,
                    modifier = Modifier
                        .fillMaxWidth()
                )
            }
        }

        if (filter.showsDayMarks && filter.showsSymptoms) {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = Spacing.xs),
                color = MaterialTheme.colorScheme.subtleDivider
            )
        }

        if (filter.showsSymptoms) {
            Text(
                text = AppStrings.get("analysis.pollen_impact", lang),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = Spacing.xs)
            )

            val localizedSummaries = allergySymptomPollenValues.sortedWith { left, right ->
                val countComparison = right.totalCount.compareTo(left.totalCount)
                if (countComparison != 0) return@sortedWith countComparison

                val leftAverageSum = left.pollenValues.sumOf { it.averageValue.toDouble() }
                val rightAverageSum = right.pollenValues.sumOf { it.averageValue.toDouble() }
                val avgComparison = rightAverageSum.compareTo(leftAverageSum)
                if (avgComparison != 0) return@sortedWith avgComparison

                val nameComparison = symptomCollator.compare(
                    AppStrings.translateSymptomName(left.symptom.nameEt, lang),
                    AppStrings.translateSymptomName(right.symptom.nameEt, lang)
                )
                if (nameComparison != 0) nameComparison else left.symptom.id.compareTo(right.symptom.id)
            }

            if (localizedSummaries.isEmpty()) {
                Text(
                    text = AppStrings.get(if (filter.everySymptom) "analysis.no_symptoms_logged" else "analysis.no_chosen_symptoms_logged", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs)
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    localizedSummaries.forEach { summary ->
                        SymptomPollenValueSection(
                            sectionKey = "symptom-${summary.symptom.id}",
                            icon = summary.symptom.icon.ifBlank { "🤧" },
                            symptomName = AppStrings.translateSymptomName(summary.symptom.nameEt, lang),
                            pollenValues = summary.pollenValues,
                            totalCount = summary.totalCount,
                            medicatedCount = summary.medicatedCount,
                            nonMedicatedCount = summary.nonMedicatedCount,
                            otherMedicineCount = summary.otherMedicineCount,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        if (showStrongAllergenHint(markedDayPollenValues, allergySymptomPollenValues)) {
            InfoNote(
                text = AppStrings.get("analysis.strong_allergen_hint", lang),
                modifier = Modifier.testTag("strong-allergen-hint")
            )
        }
    }
}

@Composable
private fun SymptomPollenValueSection(
    sectionKey: String,
    icon: String,
    symptomName: String,
    pollenValues: List<PollenValueSummary>,
    totalCount: Int,
    medicatedCount: Int,
    nonMedicatedCount: Int,
    otherMedicineCount: Int,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    Surface(
        modifier = modifier
            .testTag("symptom-pollen-section-$sectionKey"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    ) {
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {
                        contentDescription = "$symptomName, " +
                            countBreakdownText(totalCount, medicatedCount, nonMedicatedCount, otherMedicineCount, lang)
                    }
            ) {
                Text(text = icon, color = iconTint(icon), fontSize = EmojiSize.Control)
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = symptomName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = totalCount.toString(),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (medicatedCount > 0) {
                    Spacer(Modifier.width(Spacing.sm))
                    Text(text = "💊", fontSize = EmojiSize.Body)
                    Spacer(Modifier.width(Spacing.xs))
                    Text(
                        text = medicatedCount.toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                if (otherMedicineCount > 0) {
                    Spacer(Modifier.width(Spacing.sm))
                    Text(
                        text = otherMedicineText(otherMedicineCount, lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (pollenValues.isEmpty()) {
                val emptyText = AppStrings.get("analysis.symptom_pollen.no_positive_values", lang)
                Text(
                    text = emptyText,
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = "$symptomName: $emptyText"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    pollenValues.forEach { pollenValue ->
                        PollenValueItem(
                            symptomName = symptomName,
                            pollenValue = pollenValue,
                            modifier = Modifier
                                .widthIn(min = MIN_SUB_CARD_WIDTH)
                                .weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PollenValueItem(
    symptomName: String,
    pollenValue: PollenValueSummary,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val formattedValue = formatPollenAverage(pollenValue.averageValue, lang)
    val unit = AppStrings.get("season.unit", lang)
    Surface(
        modifier = modifier
            .clearAndSetSemantics {
                contentDescription = pollenValueAccessibilityText(symptomName, pollenValue, lang, withLevel = true)
            },
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = SeverityTints.ValueTile)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = pollenValue.indicator.icon, fontSize = EmojiSize.Row)
            Spacer(Modifier.width(Spacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = pollenValue.indicator.displayName(lang),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(6.dp))
                    val percentage = if (pollenValue.exposedCount > 0) {
                        (pollenValue.totalCount * 100 / pollenValue.exposedCount)
                    } else 0
                    Text(
                        text = "${pollenValue.totalCount}/${pollenValue.exposedCount} ($percentage%)",
                        style = MaterialTheme.typography.labelExtraSmall,
                        color = MaterialTheme.colorScheme.nestedCardHintText(0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FlowRow(
                    verticalArrangement = Arrangement.Center,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    val mark = PollenSeverity.fromMeasured(pollenValue.averageValue, pollenValue.indicator).levelMark()
                    Text(
                        text = if (mark.isEmpty()) "$formattedValue $unit" else "$formattedValue $unit $mark",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = pollenValueColor(pollenValue.averageValue, pollenValue.indicator),
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    if (pollenValue.totalCount > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        ) {
                            if (pollenValue.medicatedCount > 0) {
                                Text(text = "💊", fontSize = EmojiSize.Legend)
                                Spacer(Modifier.width(Spacing.xxs))
                                Text(
                                    text = pollenValue.medicatedCount.toString(),
                                    style = MaterialTheme.typography.labelExtraSmall,
                                    color = MaterialTheme.colorScheme.nestedCardHintText(0.7f)
                                )
                                if (pollenValue.nonMedicatedCount > 0) Spacer(Modifier.width(Spacing.xs))
                            }
                            if (pollenValue.nonMedicatedCount > 0) {
                                Text(text = "🧪", fontSize = EmojiSize.Legend)
                                Spacer(Modifier.width(Spacing.xxs))
                                Text(
                                    text = pollenValue.nonMedicatedCount.toString(),
                                    style = MaterialTheme.typography.labelExtraSmall,
                                    color = MaterialTheme.colorScheme.nestedCardHintText(0.7f)
                                )
                            }
                        }
                        if (pollenValue.otherMedicineCount > 0) {
                            Text(
                                text = otherMedicineText(pollenValue.otherMedicineCount, lang),
                                style = MaterialTheme.typography.labelExtraSmall,
                                color = MaterialTheme.colorScheme.nestedCardHintText(0.7f),
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun pollenValueColor(value: Float, indicator: PollenIndicator): Color =
    PollenSeverity.fromMeasured(value, indicator).textColor(MaterialTheme.colorScheme)
