package ee.nano.ui.diary

import ee.nano.ui.common.describedByParent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.theme.*
import ee.nano.ui.common.calendarDayDescription
import ee.nano.util.LocalAppLanguage

@Composable
fun DayCell(
    day:             CalendarDay,
    modifier:        Modifier = Modifier,
    extraHasDiary:   Boolean = false,
    extraSymptomIcons: List<String> = emptyList(),
    extraQuickIcons: List<String> = emptyList(),
    weekdayLabel:    String? = null,
    onClick:         () -> Unit
) {
    val cellLayout     = rememberCalendarCellLayout()
    val compactHeight  = cellLayout.compactHeight
    val cellRatio      = cellLayout.ratio
    val lang = LocalAppLanguage.current
    val showsDiary   = day.hasDiaryEntry || extraHasDiary
    val symptomIcons = (day.symptomIcons + extraSymptomIcons).distinct()
    val description =if (day.isPadding) null else calendarDayDescription(
        day            = day,
        lang           = lang,
        hasDiaryEntry  = showsDiary,
        symptomIcons   = if (symptomIcons.size > 1 || showsDiary) symptomIcons else emptyList(),
        quickMarkIcons = day.quickMarkIcons + extraQuickIcons
    )
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .calendarDaySlot(cellRatio, weekRow = weekdayLabel != null)
            .testTag(allergyDayTag(day))
            .clickable(interactionSource = interactions, indication = null, enabled = !day.isPadding, onClick = onClick)
            .then(description?.let { d -> Modifier.semantics { contentDescription = d } } ?: Modifier)
            .calendarDayInset(compactHeight)
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (day.isToday) Modifier.border(
                    SymptomCalendarDefaults.TODAY_BORDER_WIDTH, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                ) else Modifier
            )
            .indication(interactions, LocalIndication.current),
        contentAlignment = Alignment.Center
    ) {
        if (!day.isPadding && day.activeMedications.isNotEmpty()) {
            MedicationLeftStrip(medications = day.activeMedications)
        }
        if (!day.isPadding) {
            DayCellMarks(day, showsDiary, symptomIcons, day.quickMarkIcons + extraQuickIcons, compactHeight, describedByCell = description != null)
        }
        weekdayLabel?.let { WeekdayLabel(it, describedByCell = description != null) }
    }
}

@Composable
private fun DayCellMarks(
    day: CalendarDay,
    showsDiary: Boolean,
    symptomIcons: List<String>,
    quickIcons: List<String>,
    compactHeight: Boolean,
    describedByCell: Boolean = false
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text      = day.dayNum.toString(),
            style     = if (compactHeight) MaterialTheme.typography.bodyExtraSmall else MaterialTheme.typography.bodySmall,
            fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
            color     = if (day.isToday) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
            modifier  = Modifier.describedByParent(describedByCell)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
            verticalAlignment     = Alignment.CenterVertically
        ) {
            if (day.pollenMaxSeverity != PollenSeverity.NONE) {
                PollenLevelDots(day.pollenMaxSeverity)
            }
            if (showsDiary) {
                Text(text = symptomIcons.singleOrNull() ?: "📝", fontSize = EmojiSize.Cell, modifier = Modifier.describedByParent(describedByCell))
            }
        }
        if (symptomIcons.size > 1) {
            CalendarIconRow(icons = symptomIcons, describedByCell = describedByCell)
        }
        if (quickIcons.isNotEmpty()) {
            CalendarIconRow(icons = quickIcons, describedByCell = describedByCell)
        }
        if (day.activeMedications.isNotEmpty()) {
            Text(text = "💊", fontSize = EmojiSize.CellMedication, modifier = Modifier.describedByParent(describedByCell))
        }
    }
}

@Composable
fun CalendarIconRow(icons: List<String>, modifier: Modifier = Modifier, describedByCell: Boolean = false) {
    val distinct = icons.distinct()
    val visible  = distinct.take(2)
    val overflow = distinct.size - visible.size

    Row(
        modifier              = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment     = Alignment.CenterVertically
    ) {
        visible.forEach { emoji ->
            Text(
                text     = emoji,
                fontSize = EmojiSize.Cell,
                modifier = Modifier.padding(horizontal = 0.5.dp).describedByParent(describedByCell)
            )
        }
        if (overflow > 0) {
            Text(
                text      = "+$overflow",
                style     = MaterialTheme.typography.cellCount,
                color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontWeight = FontWeight.Bold,
                modifier  = Modifier.describedByParent(describedByCell)
            )
        }
    }
}

@Composable
fun DotIndicator(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(SymptomCalendarDefaults.POLLEN_DOT_SIZE)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun BoxScope.MedicationLeftStrip(
    medications: List<MedicationDayInfo>,
    modifier:    Modifier = Modifier
) {
    val strips = medications.take(2)
    val stripWidthDp = if (strips.size >= 2) 1.5.dp else 3.dp

    Box(modifier = modifier.matchParentSize()) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val height = size.height
            strips.forEachIndexed { idx, med ->
                val color  = medicationCategoryColor(med.category, med.name)
                val xStart = idx * stripWidthDp.toPx()
                if (med.status == MedicationStatus.PLANNED) {
                    drawLine(
                        color       = color.copy(alpha = MedicationStripAlpha),
                        start       = Offset(xStart + stripWidthDp.toPx() / 2f, 0f),
                        end         = Offset(xStart + stripWidthDp.toPx() / 2f, height),
                        strokeWidth = stripWidthDp.toPx(),
                        pathEffect  = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                    )
                } else {
                    drawRect(
                        color    = color.copy(alpha = MedicationStripAlpha),
                        topLeft  = Offset(xStart, 0f),
                        size     = androidx.compose.ui.geometry.Size(stripWidthDp.toPx(), height)
                    )
                }
            }
        }
    }
}

fun medicationOtherColor(name: String): Color {
    val idx = (name.hashCode().and(0x7FFFFFFF)) % MedicationOtherColors.size
    return MedicationOtherColors[idx]
}

fun medicationCategoryColor(category: MedicationCategory, name: String = ""): Color {
    if (name.isNotBlank()) {
        val idx = (name.hashCode().and(0x7FFFFFFF)) % MedicationDistinctColors.size
        return MedicationDistinctColors[idx]
    }
    return when (category) {
        MedicationCategory.ANTIHISTAMINE  -> MedicationBlue
        MedicationCategory.NASAL_SPRAY    -> MedicationTeal
        MedicationCategory.EYE_DROPS      -> MedicationPurple
        MedicationCategory.CORTICOSTEROID -> MedicationAmber
        MedicationCategory.DECONGESTANT   -> MedicationGrey
        MedicationCategory.IMMUNOTHERAPY  -> MedicationGrey
        MedicationCategory.OTHER          -> medicationOtherColor(name)
    }
}

internal fun allergyDayTag(day: CalendarDay): String = if (day.isPadding) "allergy-padding" else "allergy-day-${day.dateStr}"

internal const val POLLEN_DOTS_TAG = "pollen-dots"

@Composable
fun PollenLevelDots(severity: PollenSeverity, modifier: Modifier = Modifier) {
    val count = severity.levelMark().length
    if (count == 0) return
    Row(
        modifier              = modifier.testTag("$POLLEN_DOTS_TAG-$count"),
        horizontalArrangement = Arrangement.spacedBy(1.dp),
        verticalAlignment     = Alignment.CenterVertically
    ) {
        repeat(count) { DotIndicator(color = severity.color) }
    }
}
