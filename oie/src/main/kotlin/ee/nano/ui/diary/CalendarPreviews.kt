package ee.nano.ui.diary

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.OieSeverity
import ee.nano.ui.theme.OiePreviewTheme

private val sampleDays = listOf(
    CalendarDay(isPadding = true),
    CalendarDay(dateStr = "2026-05-01", dayNum = 1, oieMaxSeverity = OieSeverity.LOW),
    CalendarDay(dateStr = "2026-05-02", dayNum = 2, oieMaxSeverity = OieSeverity.MODERATE, isToday = true),
    CalendarDay(dateStr = "2026-05-03", dayNum = 3, oieMaxSeverity = OieSeverity.HIGH, hasDiaryEntry = true, symptomIcons = listOf("🤧")),
    CalendarDay(
        dateStr           = "2026-05-04",
        dayNum            = 4,
        oieMaxSeverity = OieSeverity.HIGH,
        hasDiaryEntry     = true,
        symptomIcons      = listOf("🤧", "👁", "🫁"),
        quickMarkIcons    = listOf("🌳"),
        activeMedications = listOf(
            MedicationDayInfo(
                entryId  = 1L,
                category = MedicationCategory.ANTIHISTAMINE,
                status   = MedicationStatus.ACTIVE,
                name     = "Tsetirisiin",
                isCustom = false
            )
        )
    )
)

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@Composable
private fun DayCellPreview() {
    OiePreviewTheme {
        Row(Modifier.padding(8.dp)) {
            sampleDays.forEach { day -> DayCell(day = day, modifier = Modifier.width(48.dp), onClick = {}) }
        }
    }
}
