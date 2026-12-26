package ee.nano.ui.analysis.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.enum.PollenIndicator.BIRCH
import ee.nano.domain.enum.PollenIndicator.GRASS
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.DoseGroup.OTHER_ONLY
import ee.nano.domain.model.MedicationCohort
import ee.nano.ui.analysis.SelectedComparisonEvidence
import ee.nano.ui.analysis.isExposed
import ee.nano.ui.analysis.isOverlap
import ee.nano.ui.common.MarkedDayMark
import ee.nano.ui.theme.AppIcons
import ee.nano.ui.theme.ChartTextSize
import ee.nano.ui.theme.style
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.ui.theme.Spacing

@Composable
fun TimelineColumn(
    dayData: DailyEffectiveness,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedEvidence: SelectedComparisonEvidence? = null,
    filter: OverlapFilter = OverlapFilter(),
) {
    val lang = LocalAppLanguage.current
    val severityLabel = timelineSeverityLabel(dayData, lang)
    val accessibilityLabel = timelineAccessibilityLabel(dayData, lang, selectedEvidence, filter)
    val isOverlap = selectedEvidence?.isOverlap(dayData.date) == true
    val isExposed = selectedEvidence?.isExposed(dayData.date) == true
    val captionStyle = MaterialTheme.typography.labelSmall
    val columnWidth = with(LocalDensity.current) {
        TimelineColumnWidth * (captionStyle.fontSize.toDp() / captionStyle.fontSize.value.dp).coerceAtLeast(1f)
    }

    Column(
        modifier = modifier
            .width(columnWidth)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = accessibilityLabel
                selected = isOverlap || isExposed
            }
            .padding(vertical = Spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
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

        if (dayData.isPollenUnknown) {
            UnknownPollenBadge(size = 40.dp)
        } else {
            val colors = timelineBadgeColors(dayData.shown.severity, MaterialTheme.colorScheme)
            val contentColor = colors.content

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(colors.fill, shape = CircleShape)
                    .badgeEdge(colors),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = dayData.shown.pollen?.icon ?: "–",
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor
                )
            }
        }

        Text(
            text = severityLabel,
            style = captionStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.heightIn(min = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (dayData.shown.hasDayMark) {
                MarkedDayMark(
                    modifier = Modifier.clearAndSetSemantics { testTag = "$TIMELINE_MARKED_DAY_TAG-${dayData.date}" },
                    fontSize = ChartTextSize.MarkedDayIcon
                )
            }
            if (dayData.shown.hasSymptoms) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }

            if (dayData.shown.doses.group == OTHER_ONLY) {
                OtherMedicineMark(Modifier.clearAndSetSemantics { testTag = "$TIMELINE_OTHER_MEDICINE_TAG-${dayData.date}" })
            } else if (dayData.isMedicationDay || dayData.isMedicationCourseActive) {
                Icon(
                    imageVector = AppIcons.Medication,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = if (dayData.isMedicationDay)
                        MaterialTheme.colorScheme.secondary
                    else
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.38f)
                )
            }
        }
    }
}

internal val TimelineColumnWidth = 64.dp

@Composable
internal fun OtherMedicineMark(modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(14.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(width = 14.dp, height = 7.dp)
                .rotate(OTHER_MEDICINE_MARK_ANGLE)
                .border(1.5.dp, MaterialTheme.colorScheme.secondary, CircleShape)
        )
    }
}

private const val OTHER_MEDICINE_MARK_ANGLE = -45f

internal const val TIMELINE_OTHER_MEDICINE_TAG = "timeline-other-medicine"

internal const val TIMELINE_MARKED_DAY_TAG = "timeline-marked-day"

internal data class TimelineBadgeColors(val fill: Color, val content: Color, val border: Color?)

internal val TIMELINE_BADGE_BORDER_WIDTH = 1.5.dp

private fun Modifier.badgeEdge(colors: TimelineBadgeColors): Modifier =
    colors.border?.let { border(TIMELINE_BADGE_BORDER_WIDTH, it, CircleShape) } ?: this

internal fun timelineBadgeColors(severity: PollenSeverity, scheme: ColorScheme): TimelineBadgeColors =
    severity.style.let { TimelineBadgeColors(it.container(scheme), it.onContainer(scheme), border = it.containerBorder) }

internal fun unknownBadgeColors(scheme: ColorScheme): TimelineBadgeColors =
    TimelineBadgeColors(scheme.surface, scheme.onSurfaceVariant, border = scheme.outline)

@Composable
internal fun UnknownPollenBadge(size: Dp, modifier: Modifier = Modifier) {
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
    if (dayData.isPollenUnknown) AppStrings.get("timeline.severity.unknown", lang)
    else dayData.shown.severity.label(lang)

internal fun timelineAccessibilityLabel(
    dayData: DailyEffectiveness,
    lang: AppLanguage,
    selectedEvidence: SelectedComparisonEvidence? = null,
    filter: OverlapFilter = OverlapFilter(),
): String {
    val pollenDescription = when {
        dayData.isPollenUnknown -> AppStrings.get("timeline.pollen.unavailable", lang)
        dayData.shown.pollen != null -> dayData.shown.pollen.displayName(lang)
        dayData.shown.severity != PollenSeverity.NONE -> AppStrings.get("timeline.pollen.unknown", lang)
        else -> AppStrings.get(if (filter.everyIndicator) "timeline.pollen.none" else "timeline.pollen.none_chosen", lang)
    }
    val symptomDescription = AppStrings.get(
        when {
            dayData.shown.hasSymptoms -> if (filter.everySymptom) "timeline.symptoms.recorded" else "timeline.symptoms.recorded_chosen"
            else -> if (filter.everySymptom) "timeline.symptoms.none" else "timeline.symptoms.none_chosen"
        },
        lang
    )
    val medicationDescription = when {
        dayData.shown.doses.group == OTHER_ONLY -> AppStrings.get("timeline.medication.other_only", lang)
        dayData.isMedicationDay -> AppStrings.get("timeline.medication.day", lang)
        dayData.isMedicationCourseActive -> AppStrings.get("timeline.medication.active_course", lang)
        else -> AppStrings.get("timeline.medication.none", lang)
    }
    val markedDayDescription = if (dayData.shown.hasDayMark) AppStrings.get("timeline.marked_day", lang) else ""

    var dayDescription = AppStrings.get("timeline.accessibility", lang)
        .replace("{date}", DateUtils.formatFullDate(dayData.date, lang))
        .replace("{pollen}", pollenDescription)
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

@PreviewLightDark
@Composable
private fun TimelineColumnPreview() {
    PollenPreviewTheme {
        Row {
            TimelineColumn(
                dayData = DailyEffectiveness(
                    date = "2026-08-10",
                    dominantPollen = BIRCH,
                    pollenSeverity = PollenSeverity.HIGH,
                    hasSymptoms = true,
                    hasMarkedDay = true,
                    symptoms = emptyList(),
                    isMedicationDay = true,
                    medications = emptyList()
                ),
                onClick = {}
            )
            TimelineColumn(
                dayData = DailyEffectiveness(
                    date = "2026-08-11",
                    dominantPollen = GRASS,
                    pollenSeverity = PollenSeverity.LOW,
                    hasSymptoms = false,
                    hasMarkedDay = false,
                    symptoms = emptyList(),
                    isMedicationDay = false,
                    medications = emptyList()
                ),
                onClick = {}
            )
        }
    }
}
