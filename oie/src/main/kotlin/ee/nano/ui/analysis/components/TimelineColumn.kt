package ee.nano.ui.analysis.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.MedicationCohort
import ee.nano.ui.analysis.SelectedComparisonEvidence
import ee.nano.ui.analysis.isExposed
import ee.nano.ui.analysis.isOverlap
import ee.nano.ui.theme.SeverityLow
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
fun TimelineColumn(
    dayData: DailyEffectiveness,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedEvidence: SelectedComparisonEvidence? = null,
) {
    val lang = LocalAppLanguage.current
    val severityLabel = timelineSeverityLabel(dayData, lang)
    val accessibilityLabel = timelineAccessibilityLabel(dayData, lang, selectedEvidence)
    val isOverlap = selectedEvidence?.isOverlap(dayData.date) == true
    val isExposed = selectedEvidence?.isExposed(dayData.date) == true

    Column(
        modifier = modifier
            .width(64.dp)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = accessibilityLabel
                selected = isOverlap || isExposed
            }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        val dayLabel = dayData.date.substringAfterLast('-', dayData.date).take(2)
        Text(
            text = dayLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Box(modifier = Modifier.size(12.dp), contentAlignment = Alignment.Center) {
            if (isOverlap) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            } else if (isExposed) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                )
            }
        }

        if (dayData.isOieUnknown) {
            UnknownOieBadge(size = 40.dp)
        } else {
            val colors = timelineBadgeColors(dayData.oieSeverity, MaterialTheme.colorScheme)
            val contentColor = colors.content

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(colors.fill, shape = CircleShape)
                    .badgeEdge(colors),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = dayData.dominantOie?.icon ?: "–",
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor
                )
            }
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
            modifier = Modifier.heightIn(min = 16.dp),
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

            if (dayData.takenMedication || dayData.isMedicationCourseActive) {
                Icon(
                    imageVector = Icons.Default.Medication,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = if (dayData.takenMedication) 
                        MaterialTheme.colorScheme.secondary 
                    else 
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.38f)
                )
            }
        }
    }
}

internal data class TimelineBadgeColors(val fill: Color, val content: Color, val border: Color?)

internal val TIMELINE_BADGE_BORDER_WIDTH = 1.5.dp

private fun Modifier.badgeEdge(colors: TimelineBadgeColors): Modifier =
    colors.border?.let { border(TIMELINE_BADGE_BORDER_WIDTH, it, CircleShape) } ?: this

internal fun timelineBadgeColors(severity: OieSeverity, scheme: ColorScheme): TimelineBadgeColors = when (severity) {
    OieSeverity.NONE -> TimelineBadgeColors(scheme.surfaceContainerLow, scheme.onSurface, border = null)
    OieSeverity.LOW -> TimelineBadgeColors(scheme.primaryContainer, scheme.onPrimaryContainer, border = SeverityLow)
    OieSeverity.MODERATE -> TimelineBadgeColors(scheme.secondaryContainer, scheme.onSecondaryContainer, border = null)
    OieSeverity.HIGH -> TimelineBadgeColors(scheme.errorContainer, scheme.onErrorContainer, border = null)
}

internal fun unknownBadgeColors(scheme: ColorScheme): TimelineBadgeColors =
    TimelineBadgeColors(scheme.surface, scheme.onSurfaceVariant, border = scheme.outline)

@Composable
internal fun UnknownOieBadge(size: Dp, modifier: Modifier = Modifier) {
    val colors = unknownBadgeColors(MaterialTheme.colorScheme)
    Box(
        modifier = modifier
            .size(size)
            .background(colors.fill, shape = CircleShape)
            .badgeEdge(colors)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "?",
            style = if (size >= 32.dp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.content
        )
    }
}

internal fun timelineSeverityLabel(dayData: DailyEffectiveness, lang: AppLanguage): String =
    if (dayData.isOieUnknown) AppStrings.get("timeline.severity.unknown", lang)
    else dayData.oieSeverity.label(lang)

internal fun timelineAccessibilityLabel(
    dayData: DailyEffectiveness,
    lang: AppLanguage,
    selectedEvidence: SelectedComparisonEvidence? = null,
): String {
    val oieDescription = when {
        dayData.isOieUnknown -> AppStrings.get("timeline.oie.unavailable", lang)
        dayData.dominantOie != null -> dayData.dominantOie.displayName(lang)
        dayData.oieSeverity != OieSeverity.NONE -> AppStrings.get("timeline.oie.unknown", lang)
        else -> AppStrings.get("timeline.oie.none", lang)
    }
    val symptomDescription = AppStrings.get(
        if (dayData.hasSymptoms) "timeline.symptoms.recorded" else "timeline.symptoms.none",
        lang
    )
    val medicationDescription = when {
        dayData.takenMedication -> AppStrings.get("timeline.medication.taken", lang)
        dayData.isMedicationCourseActive -> AppStrings.get("timeline.medication.active_course", lang)
        else -> AppStrings.get("timeline.medication.not_taken", lang)
    }
    val markedDayDescription = if (dayData.hasMarkedDay) AppStrings.get("timeline.marked_day", lang) else ""

    var dayDescription = AppStrings.get("timeline.accessibility", lang)
        .replace("{date}", dayData.date)
        .replace("{oie}", oieDescription)
        .replace("{severity}", timelineSeverityLabel(dayData, lang))
        .replace("{symptoms}", symptomDescription)
        .replace("{medication}", medicationDescription)

    if (markedDayDescription.isNotEmpty()) {
        dayDescription = dayDescription.replace("{markedDay}", markedDayDescription)
    } else {
        dayDescription = dayDescription.replace(", {markedDay}", "").replace("{markedDay}, ", "")
    }

    val isOverlap = selectedEvidence?.isOverlap(dayData.date) == true
    val isExposed = selectedEvidence?.isExposed(dayData.date) == true

    if (!isOverlap && !isExposed) return dayDescription

    val cohort = AppStrings.get(
        if (selectedEvidence.cohort == MedicationCohort.MEDICATION) {
            "analysis.effectiveness.medication_day"
        } else {
            "analysis.effectiveness.non_medication_day"
        },
        lang
    )
    val contribution = buildString {
        val overlapText = AppStrings.get("analysis.effectiveness.evidence.symptom_overlap", lang)
        val exposureText = AppStrings.get("analysis.effectiveness.evidence.exposure_only", lang)

        if (isOverlap) {
            append(overlapText)
        }
        if (isOverlap && isExposed) {
            append(", ")
        }
        if (isExposed) {
            append(exposureText)
        }
    }
    return "$dayDescription. ${selectedEvidence.indicator.displayName(lang)}, $cohort, $contribution"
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
                    hasMarkedDay = true,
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
                    hasMarkedDay = false,
                    symptoms = emptyList(),
                    takenMedication = false,
                    medications = emptyList()
                ),
                onClick = {}
            )
        }
    }
}
