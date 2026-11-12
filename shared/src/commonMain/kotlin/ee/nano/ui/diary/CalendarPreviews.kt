package ee.nano.ui.diary

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.UserProfile
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.ui.theme.Spacing

private val sampleDays = listOf(
    CalendarDay(isPadding = true),
    CalendarDay(dateStr = "2026-05-01", dayNum = 1, pollenMaxSeverity = PollenSeverity.LOW),
    CalendarDay(dateStr = "2026-05-02", dayNum = 2, pollenMaxSeverity = PollenSeverity.MODERATE, isToday = true),
    CalendarDay(dateStr = "2026-05-03", dayNum = 3, pollenMaxSeverity = PollenSeverity.HIGH, hasDiaryEntry = true, symptomIcons = listOf("🤧")),
    CalendarDay(
        dateStr           = "2026-05-04",
        dayNum            = 4,
        pollenMaxSeverity = PollenSeverity.HIGH,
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
    PollenPreviewTheme {
        Row(Modifier.padding(Spacing.sm)) {
            sampleDays.forEach { day -> DayCell(day = day, modifier = Modifier.width(48.dp), onClick = {}) }
        }
    }
}

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@Composable
private fun CalendarSectionViewPreview() {
    PollenPreviewTheme {
        ProvideAppWindow {
            CalendarSectionView(
                state = CalendarSectionState(
                    calendarState = CalendarUiState.Ready(year = 2026, month = 5, monthLabel = "Mai 2026", days = sampleDays),
                    activeSubTab = DiarySubTab.ALLERGY,
                    activeProfile = UserProfile(nickname = "Mari"),
                    activeTargetName = "Mari",
                    currentDay = "2026-05-02"
                ),
                actions = previewCalendarActions
            )
        }
    }
}

internal val previewCalendarActions = CalendarSectionActions(
    onNavigateMonth = {},
    onNavigateToMonth = { _, _ -> },
    onDayTap = {},
    onSubTabChanged = {},
    onUpdateHeader = {},
    onSymptomDayTap = { _, _ -> },
    onDeleteRemoteSymptomMark = { _, _, _, _ -> },
    onSymptomDayLongPress = { _, _, _, _ -> false },
    onToggleSymptomMark = { _, _, _ -> },
    onUpdateSymptomMarkNote = { _, _, _, _, _ -> },
    onUpdateRemoteOwnMark = { false },
    onMarkMedicationTaken = {},
    onMarkMedicationTakenOnDate = { _, _ -> },
    onUnmarkMedicationTaken = {},
    onUnmarkMedicationTakenOnDate = { _, _, _ -> },
    onEditMedicationEntry = { _, _ -> },
    onDeleteMedicationEntry = {},
    onAddMedicationEntry = {},
    onSaveMedicationEntry = {},
    onAddCustomMedication = {},
    onDismissMedicationPicker = {},
    onDayMedicationsTap = {},
    onDismissDayMedications = {},
    onManageTakenLogsTap = {},
    onDismissManageTakenLogs = {},
    onDismissDiarySheet = {},
    onLanguageChanged = {},
    onPersonTargetChanged = {},
    onDateRangePresetChanged = {},
    onSharedDateRangeChanged = { _, _, _ -> },
    onSelectedStationChanged = {},
    onAddCustomSymptom = { _, _ -> },
    onAddCustomIcon = {},
    onUpdateSymptomRecord = {},
    onDeleteSymptomRecord = {},
    onUpdateMedicationRecord = {},
    onDeleteMedicationRecord = {},
    onSaveDiaryEntry = { _, _, _ -> },
    onDeleteDiaryEntry = {},
    onQuickMarkInserted = {},
    onQuickMarkDeleted = {},
    onQuickMarkUpdated = { _, _, _ -> },
    quickMarkStartHour = { QUICK_MARK_NEUTRAL_HOUR },
    currentPersonKey = { null },
    onDeleteAllTakenLogsInRange = { _, _, _ -> },
    onLoadTakenLogsForEntryInRange = { _, _, _ -> emptyList() }
)
