package ee.nano.ui.diary

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomRecord

data class MedicationDayInfo(
    val entryId:  Long,
    val category: MedicationCategory,
    val status:   MedicationStatus,
    val name:     String,
    val isCustom: Boolean
)

data class CalendarDay(
    val dateStr: String = "",
    val dayNum: Int = 0,
    val oieMaxSeverity: OieSeverity = OieSeverity.NONE,
    val hasDiaryEntry: Boolean = false,
    val isToday: Boolean = false,
    val isPadding: Boolean = false,
    val quickMarkIcons: List<String> = emptyList(),
    val symptomIcons: List<String> = emptyList(),
    val activeMedications: List<MedicationDayInfo> = emptyList()
)

sealed class CalendarUiState {
    data object Loading : CalendarUiState()
    data class Ready(
        val year: Int,
        val month: Int,
        val monthLabel: String,
        val days: List<CalendarDay>,
        val entries: List<DiaryEntry> = emptyList()
    ) : CalendarUiState()
}

data class DiaryInitialData(
    val dateStr: String,
    val displayDate: String,
    val existingEntry: DiaryEntry?,
    val initialSelectedSymptoms: Map<Long, Int?>,
    val initialAllergens: List<AllergenEntry>,
    val oieSummary: List<OieMeasurement>,
    val quickMarks: List<QuickMark> = emptyList(),
    val activeMedications: List<MedicationDayInfo> = emptyList(),
    val stationId: Int = OieStation.DEFAULT.id,
    val syncedSymptomRecords: List<SymptomRecord> = emptyList(),
    val opening: Int = 0
)

data class SyncedDayRows(
    val ownerUid: String?,
    val diaryDetails: List<DiaryEntryWithDetails> = emptyList(),
    val quickMarks: List<QuickMark> = emptyList(),
    val medicationEntries: List<MedicationEntry> = emptyList(),
    val medicationRecords: List<MedicationRecord> = emptyList()
)

data class DayMarkRef(val id: Long)
