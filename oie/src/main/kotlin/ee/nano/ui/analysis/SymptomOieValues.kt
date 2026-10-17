package ee.nano.ui.analysis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import ee.nano.domain.analysis.OieValueSummary
import ee.nano.domain.analysis.SymptomOieSummary
import ee.nano.domain.analysis.hasSeverityTieBreak
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.theme.subtleDivider
import ee.nano.ui.theme.textColor
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import java.text.NumberFormat
import java.text.Collator
import java.util.EnumMap
import java.util.Locale
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.labelExtraSmall
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.SeverityTints
import ee.nano.ui.theme.levelMark
import kotlin.concurrent.getOrSet

private val MIN_SUB_CARD_WIDTH = 150.dp

internal fun localeFor(lang: AppLanguage): Locale =
    if (lang == AppLanguage.ET) Locale.forLanguageTag("et-EE") else Locale.ENGLISH

private val oieAverageFormats = ThreadLocal<EnumMap<AppLanguage, NumberFormat>>()

internal fun formatOieAverage(value: Float, lang: AppLanguage): String {
    val format = oieAverageFormats.getOrSet { EnumMap(AppLanguage::class.java) }.getOrPut(lang) {
        NumberFormat.getNumberInstance(localeFor(lang)).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 1
            isGroupingUsed = false
        }
    }
    return format.format(value.toDouble())
}

internal fun oieValueAccessibilityText(
    symptomName: String,
    oieValue: OieValueSummary,
    lang: AppLanguage,
    withLevel: Boolean = false
): String {
    val countBreakdown = AppStrings.getPlural("analysis.count_with_breakdown", oieValue.totalCount, lang)
        .replace("{total}", oieValue.totalCount.toString())
        .replace("{medicated}", oieValue.medicatedCount.toString())
        .replace("{nonMedicated}", oieValue.nonMedicatedCount.toString())

    val exposureInfo = AppStrings.getPlural("analysis.exposure_info", oieValue.exposedCount, lang)
        .replace("{exposed}", oieValue.exposedCount.toString())

    val base = fillPlaceholders(AppStrings.get("analysis.symptom_oie.accessibility", lang)) { name ->
        when (name) {
            "symptom" -> symptomName
            "oie" -> oieValue.indicator.displayName(lang)
            "value" -> formatOieAverage(oieValue.averageValue, lang)
            "unit" -> AppStrings.get("season.unit", lang)
            else -> null
        }
    }

    val level = OieSeverity.fromMeasured(oieValue.averageValue, oieValue.indicator)
    val levelPart = if (withLevel && level != OieSeverity.NONE) ", ${level.label(lang)}" else ""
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
    markedDayOieValues: List<OieValueSummary>,
    allergySymptomOieValues: List<SymptomOieSummary>
): Boolean = hasSeverityTieBreak(markedDayOieValues) ||
    allergySymptomOieValues.any { hasSeverityTieBreak(it.oieValues) }

@Composable
internal fun SymptomOieValueSections(
    markedDayOieValues: List<OieValueSummary>,
    markedDayTotalCount: Int,
    markedDayMedicatedCount: Int,
    markedDayNonMedicatedCount: Int,
    allergySymptomOieValues: List<SymptomOieSummary>,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val markedDayName = AppStrings.get("oie.marked_day_default", lang)
    val symptomCollator = remember(lang) { Collator.getInstance(localeFor(lang)) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Text(
            text = AppStrings.get("analysis.marked_day_impact", lang),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = Spacing.xs)
        )
        
        Box(
            modifier = Modifier.fillMaxWidth()
        ) {
            SymptomOieValueSection(
                sectionKey = "markedDay",
                icon = MARKED_DAY_ICON,
                symptomName = markedDayName,
                oieValues = markedDayOieValues,
                totalCount = markedDayTotalCount,
                medicatedCount = markedDayMedicatedCount,
                nonMedicatedCount = markedDayNonMedicatedCount,
                modifier = Modifier
                    .fillMaxWidth()
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = Spacing.xs),
            color = MaterialTheme.colorScheme.subtleDivider
        )

        Text(
            text = AppStrings.get("analysis.oie_impact", lang),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = Spacing.xs)
        )

        val localizedSummaries = allergySymptomOieValues.sortedWith { left, right ->
            val countComparison = right.totalCount.compareTo(left.totalCount)
            if (countComparison != 0) return@sortedWith countComparison
            
            val leftAverageSum = left.oieValues.sumOf { it.averageValue.toDouble() }
            val rightAverageSum = right.oieValues.sumOf { it.averageValue.toDouble() }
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
                text = AppStrings.get("analysis.no_symptoms_logged", lang),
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
                    SymptomOieValueSection(
                        sectionKey = "symptom-${summary.symptom.id}",
                        icon = summary.symptom.icon.ifBlank { "🤧" },
                        symptomName = AppStrings.translateSymptomName(summary.symptom.nameEt, lang),
                        oieValues = summary.oieValues,
                        totalCount = summary.totalCount,
                        medicatedCount = summary.medicatedCount,
                        nonMedicatedCount = summary.nonMedicatedCount,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (showStrongAllergenHint(markedDayOieValues, allergySymptomOieValues)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xs)
                    .testTag("strong-allergen-hint"),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = AppStrings.get("analysis.strong_allergen_hint", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SymptomOieValueSection(
    sectionKey: String,
    icon: String,
    symptomName: String,
    oieValues: List<OieValueSummary>,
    totalCount: Int,
    medicatedCount: Int,
    nonMedicatedCount: Int,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    Surface(
        modifier = modifier
            .testTag("symptom-oie-section-$sectionKey"),
        shape = RoundedCornerShape(8.dp),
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
                            AppStrings.getPlural("analysis.count_with_breakdown", totalCount, lang)
                                .replace("{total}", totalCount.toString())
                                .replace("{medicated}", medicatedCount.toString())
                                .replace("{nonMedicated}", nonMedicatedCount.toString())
                    }
            ) {
                Text(text = icon, fontSize = EmojiSize.Control)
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
            }

            if (oieValues.isEmpty()) {
                val emptyText = AppStrings.get("analysis.symptom_oie.no_positive_values", lang)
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
                    oieValues.forEach { oieValue ->
                        OieValueItem(
                            symptomName = symptomName,
                            oieValue = oieValue,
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
private fun OieValueItem(
    symptomName: String,
    oieValue: OieValueSummary,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val formattedValue = formatOieAverage(oieValue.averageValue, lang)
    val unit = AppStrings.get("season.unit", lang)
    Surface(
        modifier = modifier
            .clearAndSetSemantics {
                contentDescription = oieValueAccessibilityText(symptomName, oieValue, lang, withLevel = true)
            },
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = SeverityTints.ValueTile)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = oieValue.indicator.icon, fontSize = EmojiSize.Row)
            Spacer(Modifier.width(Spacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = oieValue.indicator.displayName(lang),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(6.dp))
                    val percentage = if (oieValue.exposedCount > 0) {
                        (oieValue.totalCount * 100 / oieValue.exposedCount)
                    } else 0
                    Text(
                        text = "${oieValue.totalCount}/${oieValue.exposedCount} ($percentage%)",
                        style = MaterialTheme.typography.labelExtraSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FlowRow(
                    verticalArrangement = Arrangement.Center,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    val mark = OieSeverity.fromMeasured(oieValue.averageValue, oieValue.indicator).levelMark()
                    Text(
                        text = if (mark.isEmpty()) "$formattedValue $unit" else "$formattedValue $unit $mark",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = oieValueColor(oieValue.averageValue, oieValue.indicator),
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    if (oieValue.medicatedCount > 0 || oieValue.nonMedicatedCount > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        ) {
                            if (oieValue.medicatedCount > 0) {
                                Text(text = "💊", fontSize = EmojiSize.Legend)
                                Spacer(Modifier.width(Spacing.xxs))
                                Text(
                                    text = oieValue.medicatedCount.toString(),
                                    style = MaterialTheme.typography.labelExtraSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                                if (oieValue.nonMedicatedCount > 0) Spacer(Modifier.width(Spacing.xs))
                            }
                            if (oieValue.nonMedicatedCount > 0) {
                                Text(text = "🧪", fontSize = EmojiSize.Legend)
                                Spacer(Modifier.width(Spacing.xxs))
                                Text(
                                    text = oieValue.nonMedicatedCount.toString(),
                                    style = MaterialTheme.typography.labelExtraSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun oieValueColor(value: Float, indicator: OieIndicator): Color =
    OieSeverity.fromMeasured(value, indicator).textColor(MaterialTheme.colorScheme)
