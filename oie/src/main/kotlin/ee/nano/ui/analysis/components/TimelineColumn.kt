package ee.nano.ui.analysis.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
fun TimelineColumn(
    dayData: DailyEffectiveness,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = LocalAppLanguage.current
    val severityLabel = dayData.oieSeverity.label(lang)
    val accessibilityLabel = timelineAccessibilityLabel(dayData, lang)

    Column(
        modifier = modifier
            .width(64.dp)
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .semantics { contentDescription = accessibilityLabel }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val dayLabel = dayData.date.substringAfterLast('-', dayData.date).take(2)
        Text(
            text = dayLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val backgroundColor = when (dayData.oieSeverity) {
            OieSeverity.LOW -> MaterialTheme.colorScheme.surfaceContainerLow
            OieSeverity.MODERATE -> MaterialTheme.colorScheme.secondaryContainer
            OieSeverity.HIGH -> MaterialTheme.colorScheme.errorContainer
            OieSeverity.VERY_HIGH -> MaterialTheme.colorScheme.error
            OieSeverity.NONE -> MaterialTheme.colorScheme.surfaceContainerHighest
        }

        val contentColor = when (dayData.oieSeverity) {
            OieSeverity.VERY_HIGH -> MaterialTheme.colorScheme.onError
            OieSeverity.HIGH -> MaterialTheme.colorScheme.onErrorContainer
            OieSeverity.MODERATE -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(backgroundColor),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = dayData.dominantOie?.icon ?: "–",
                style = MaterialTheme.typography.titleMedium,
                color = contentColor
            )
        }

        Text(
            text = severityLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.height(16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (dayData.hasSymptoms) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }

            if (dayData.takenMedication) {
                Icon(
                    imageVector = Icons.Default.Medication,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

internal fun timelineAccessibilityLabel(
    dayData: DailyEffectiveness,
    lang: AppLanguage,
): String {
    val oieDescription = when {
        dayData.dominantOie != null -> dayData.dominantOie.displayName(lang)
        dayData.oieSeverity != OieSeverity.NONE -> AppStrings.get("timeline.oie.unknown", lang)
        else -> AppStrings.get("timeline.oie.none", lang)
    }
    val symptomDescription = AppStrings.get(
        if (dayData.hasSymptoms) "timeline.symptoms.recorded" else "timeline.symptoms.none",
        lang
    )
    val medicationDescription = AppStrings.get(
        if (dayData.takenMedication) "timeline.medication.taken" else "timeline.medication.not_taken",
        lang
    )

    return AppStrings.get("timeline.accessibility", lang)
        .replace("{date}", dayData.date)
        .replace("{oie}", oieDescription)
        .replace("{severity}", dayData.oieSeverity.label(lang))
        .replace("{symptoms}", symptomDescription)
        .replace("{medication}", medicationDescription)
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF)
@Composable
fun TimelineColumnPreview() {
    MaterialTheme {
        Row {
            TimelineColumn(
                dayData = DailyEffectiveness(
                    date = "2026-08-10",
                    dominantOie = OieIndicator.BIRCH,
                    oieSeverity = OieSeverity.HIGH,
                    hasSymptoms = true,
                    symptoms = emptyList(),
                    takenMedication = true,
                    medications = emptyList()
                ),
                onClick = {}
            )
            TimelineColumn(
                dayData = DailyEffectiveness(
                    date = "2026-08-11",
                    dominantOie = OieIndicator.GRASS,
                    oieSeverity = OieSeverity.LOW,
                    hasSymptoms = false,
                    symptoms = emptyList(),
                    takenMedication = false,
                    medications = emptyList()
                ),
                onClick = {}
            )
        }
    }
}
