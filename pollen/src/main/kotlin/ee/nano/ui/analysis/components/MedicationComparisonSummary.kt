package ee.nano.ui.analysis.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.ComparisonEvidence
import ee.nano.domain.model.MedicationCohortStats
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.RoundingUtils
import kotlin.math.abs

internal data class ComparisonSummaryTexts(
    val medicationLine: String,
    val nonMedicationLine: String,
    val difference: ComparisonDifferenceTexts?
)

internal data class ComparisonDifferenceTexts(
    val visible: String,
    val spoken: String,
    val interpretation: String
)

internal fun comparisonSummaryTexts(evidence: ComparisonEvidence, lang: AppLanguage): ComparisonSummaryTexts {
    val med = evidence.medicationStats
    val nonMed = evidence.nonMedicationStats
    val difference = if (med.denominator > 0 && nonMed.denominator > 0) {
        comparisonDifferenceTexts(
            RoundingUtils.wholePercentageOf(med.numerator, med.denominator) -
                RoundingUtils.wholePercentageOf(nonMed.numerator, nonMed.denominator),
            lang
        )
    } else null
    return ComparisonSummaryTexts(
        medicationLine = cohortLine(AppStrings.get("analysis.effectiveness.medication_day", lang), med, lang),
        nonMedicationLine = cohortLine(AppStrings.get("analysis.effectiveness.non_medication_day", lang), nonMed, lang),
        difference = difference
    )
}

private fun cohortLine(label: String, stats: MedicationCohortStats, lang: AppLanguage): String =
    when {
        stats.denominator == 0 ->
            AppStrings.get("analysis.effectiveness.no_exposure", lang).replace("{cohort}", label)
        stats.numerator == 0 ->
            AppStrings.getPlural("analysis.effectiveness.progress_none", stats.denominator, lang)
                .replace("{cohort}", label)
                .replace("{total}", stats.denominator.toString())
        else ->
            AppStrings.getPlural("analysis.effectiveness.progress_format", stats.denominator, lang)
                .replace("{cohort}", label)
                .replace("{current}", stats.numerator.toString())
                .replace("{total}", stats.denominator.toString())
    }

private fun comparisonDifferenceTexts(difference: Int, lang: AppLanguage): ComparisonDifferenceTexts {
    val points = abs(difference)
    val (sign, signKey, interpretationKey) = when {
        difference == 0 -> Triple("", "analysis.effectiveness.sign.zero", "analysis.effectiveness.diff_same")
        difference > 0 -> Triple("+", "analysis.effectiveness.sign.positive", "analysis.effectiveness.diff_more")
        else -> Triple("\u2212", "analysis.effectiveness.sign.negative", "analysis.effectiveness.diff_less")
    }
    val direction = AppStrings.get("analysis.effectiveness.diff_direction", lang)
    val value = points.toString()
    return ComparisonDifferenceTexts(
        visible = AppStrings.get("analysis.effectiveness.diff_format", lang)
            .replace("{direction}", direction)
            .replace("{sign}", sign)
            .replace("{value}", value),
        spoken = AppStrings.getPlural("analysis.effectiveness.diff_accessibility", points, lang)
            .replace("{direction}", direction)
            .replace("{amount}", AppStrings.get(signKey, lang).replace("{value}", value)),
        interpretation = AppStrings.getPlural(interpretationKey, points, lang)
            .replace("{association}", AppStrings.get("analysis.effectiveness.interpretation.association", lang))
            .replace("{monitoring}", AppStrings.get("analysis.effectiveness.interpretation.worth_monitoring", lang))
            .replace("{value}", value)
    )
}

internal const val COMPARISON_SUMMARY_TAG = "comparison-summary"

@Composable
internal fun ComparisonSummary(
    indicator: PollenIndicator,
    texts: ComparisonSummaryTexts,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = Spacing.sm)
            .testTag("$COMPARISON_SUMMARY_TAG-${indicator.name}"),
        verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
    ) {
        val style = MaterialTheme.typography.bodySmall
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Text(text = texts.medicationLine, style = style, color = color)
        Text(text = texts.nonMedicationLine, style = style, color = color)
        texts.difference?.let { difference ->
            Text(
                text = difference.visible,
                style = style,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { contentDescription = difference.spoken }
            )
            Text(text = difference.interpretation, style = style, color = color)
        }
    }
}
