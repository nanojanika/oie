package ee.nano.ui.analysis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.analysis.OieValueSummary
import ee.nano.domain.analysis.SymptomOieSummary
import ee.nano.ui.theme.SeverityHigh
import ee.nano.ui.theme.SeverityLow
import ee.nano.ui.theme.SeverityModerate
import ee.nano.ui.theme.SeverityVeryHigh
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import java.text.NumberFormat
import java.text.Collator
import java.util.Locale

private val ACCESSIBILITY_PLACEHOLDER = Regex("\\{(symptom|oie|value|unit)\\}")

private fun localeFor(lang: AppLanguage): Locale =
    if (lang == AppLanguage.ET) Locale.forLanguageTag("et-EE") else Locale.ENGLISH

internal fun formatOieAverage(value: Float, lang: AppLanguage): String {
    return NumberFormat.getNumberInstance(localeFor(lang)).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 1
        isGroupingUsed = false
    }.format(value.toDouble())
}

internal fun oieValueAccessibilityText(
    symptomName: String,
    oieValue: OieValueSummary,
    lang: AppLanguage
): String {
    val replacements = mapOf(
        "symptom" to symptomName,
        "oie" to oieValue.indicator.displayName(lang),
        "value" to formatOieAverage(oieValue.averageValue, lang),
        "unit" to AppStrings.get("season.unit", lang)
    )
    return ACCESSIBILITY_PLACEHOLDER.replace(
        AppStrings.get("analysis.symptom_oie.accessibility", lang)
    ) { match -> replacements.getValue(match.groupValues[1]) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SymptomOieValueSections(
    wellbeingOieValues: List<OieValueSummary>,
    allergySymptomOieValues: List<SymptomOieSummary>,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val wellbeingName = AppStrings.get("oie.wellbeing_default", lang)
    val symptomCollator = remember(lang) { Collator.getInstance(localeFor(lang)) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = AppStrings.get("analysis.wellbeing_impact", lang),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        SymptomOieValueSection(
            sectionKey = "wellbeing",
            icon = "❌",
            symptomName = wellbeingName,
            oieValues = wellbeingOieValues
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        Text(
            text = AppStrings.get("analysis.oie_impact", lang),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        val localizedSummaries = allergySymptomOieValues.sortedWith { left, right ->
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
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            localizedSummaries.forEach { summary ->
                SymptomOieValueSection(
                    sectionKey = "symptom-${summary.symptom.id}",
                    icon = summary.symptom.icon.ifBlank { "🤧" },
                    symptomName = AppStrings.translateSymptomName(summary.symptom.nameEt, lang),
                    oieValues = summary.oieValues
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SymptomOieValueSection(
    sectionKey: String,
    icon: String,
    symptomName: String,
    oieValues: List<OieValueSummary>
) {
    val lang = LocalAppLanguage.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("symptom-oie-section-$sectionKey"),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = icon, fontSize = 20.sp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = symptomName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    oieValues.forEach { oieValue ->
                        OieValueItem(
                            symptomName = symptomName,
                            oieValue = oieValue,
                            modifier = Modifier
                                .widthIn(min = 160.dp)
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
                contentDescription = oieValueAccessibilityText(symptomName, oieValue, lang)
            },
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = oieValue.indicator.icon, fontSize = 18.sp)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = oieValue.indicator.displayName(lang),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "$formattedValue $unit",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = oieValueColor(oieValue.averageValue)
                )
            }
        }
    }
}

@Composable
private fun oieValueColor(value: Float): Color = when {
    value <= 10f -> SeverityLow
    value <= 100f -> SeverityModerate
    value <= 500f -> SeverityHigh
    else -> SeverityVeryHigh
}
