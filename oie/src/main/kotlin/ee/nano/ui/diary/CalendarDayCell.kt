package ee.nano.ui.diary

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.OieSeverity
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.theme.*
import ee.nano.ui.common.calendarDayDescription
import ee.nano.util.LocalAppLanguage

@Composable
fun DayCell(
    day:             CalendarDay,
    modifier:        Modifier = Modifier,
    showOwnData:     Boolean = true,
    extraHasDiary:   Boolean = false,
    extraSymptomIcons: List<String> = emptyList(),
    extraQuickIcons: List<String> = emptyList(),
    onClick:         () -> Unit
) {
    val isLandscape    = rememberIsLandscape()
    val isActualTablet = rememberIsActualTablet()
    val cellRatio      = when {
        isActualTablet && isLandscape -> SymptomCalendarDefaults.RATIO_TABLET_LANDSCAPE
        isActualTablet                -> SymptomCalendarDefaults.RATIO_TABLET_PORTRAIT
        isLandscape                   -> SymptomCalendarDefaults.RATIO_PHONE_LANDSCAPE
        else                          -> SymptomCalendarDefaults.RATIO_PHONE_PORTRAIT
    }
    val lang = LocalAppLanguage.current
    val showsDiary   = (day.hasDiaryEntry || extraHasDiary) && showOwnData
    val symptomIcons = day.symptomIcons + extraSymptomIcons
    val description =if (day.isPadding) null else calendarDayDescription(
        day            = day,
        lang           = lang,
        hasDiaryEntry  = showsDiary,
        symptomIcons   = if (symptomIcons.size > 1 || showsDiary) symptomIcons else emptyList(),
        quickMarkIcons = day.quickMarkIcons + extraQuickIcons
    )
    Box(
        modifier = modifier
            .aspectRatio(cellRatio)
            .padding(if (isLandscape) SymptomCalendarDefaults.CELL_PADDING_LANDSCAPE else SymptomCalendarDefaults.CELL_PADDING_PORTRAIT)
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (day.isToday) Modifier.border(
                    SymptomCalendarDefaults.TODAY_BORDER_WIDTH, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                ) else Modifier
            )
            .clickable(enabled = !day.isPadding, onClick = onClick)
            .then(description?.let { d -> Modifier.semantics { contentDescription = d } } ?: Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (!day.isPadding && day.activeMedications.isNotEmpty()) {
            MedicationLeftStrip(medications = day.activeMedications)
        }
        if (!day.isPadding) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text      = day.dayNum.toString(),
                    style     = MaterialTheme.typography.bodySmall,
                    fontSize  = if (isLandscape) 10.sp else MaterialTheme.typography.bodySmall.fontSize,
                    fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                    color     = if (day.isToday) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    if (day.oieMaxSeverity != OieSeverity.NONE) {
                        DotIndicator(color = day.oieMaxSeverity.color)
                    }
                    val mergedSymptomIcons = day.symptomIcons + extraSymptomIcons
                    if ((day.hasDiaryEntry || extraHasDiary) && showOwnData) {
                        if (mergedSymptomIcons.size == 1) {
                            Text(text = mergedSymptomIcons[0], fontSize = 8.sp)
                        } else {
                            Text(text = "📝", fontSize = 8.sp)
                        }
                    }
                }
                val mergedSymptomIcons = day.symptomIcons + extraSymptomIcons
                if (mergedSymptomIcons.size > 1) {
                    CalendarIconRow(icons = mergedSymptomIcons)
                }
                val mergedQuickIcons = day.quickMarkIcons + extraQuickIcons
                if (mergedQuickIcons.isNotEmpty()) {
                    CalendarIconRow(icons = mergedQuickIcons)
                }
                if (day.activeMedications.isNotEmpty()) {
                    Text(text = "💊", fontSize = 7.sp)
                }
            }
        }
    }
}

@Composable
fun CalendarIconRow(icons: List<String>) {
    val distinct = icons.distinct()
    val visible  = distinct.take(2)
    val overflow = distinct.size - visible.size

    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment     = Alignment.CenterVertically
    ) {
        visible.forEach { emoji ->
            Text(
                text     = emoji,
                fontSize = 8.sp,
                modifier = Modifier.padding(horizontal = 0.5.dp)
            )
        }
        if (overflow > 0) {
            Text(
                text      = "+$overflow",
                fontSize  = 7.sp,
                color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun DotIndicator(color: Color) {
    Box(
        modifier = Modifier
            .size(SymptomCalendarDefaults.OIE_DOT_SIZE)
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
    val palette = listOf(
        Color(0xFF8D6E63),
        Color(0xFF78909C),
        Color(0xFFAB47BC),
        Color(0xFFEC407A),
        Color(0xFF5C6BC0),
        Color(0xFF26C6DA),
        Color(0xFFD4E157),
        Color(0xFFFF7043),
    )
    val idx = (name.hashCode().and(0x7FFFFFFF)) % palette.size
    return palette[idx]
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
