package ee.nano.ui.diary

import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.UserProfile
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.CustomIcon
import ee.nano.util.AppLanguage

data class CalendarSectionState(
    val calendarState: CalendarUiState = CalendarUiState.Loading,
    val selectedDay: DiaryInitialData? = null,
    val activeSubTab: DiarySubTab = DiarySubTab.SYMPTOM,
    val isInactive: Boolean = false,
    val isSymptomTabReadOnly: Boolean = false,
    val activeTargetUid: String? = null,
    val activeTargetName: String? = null,
    val showOwnData: Boolean = true,
    val remoteOwnSymptomDates: Set<String> = emptySet(),
    val rawRemoteOwnSymptomMarks: List<SymptomMark> = emptyList(),
    val activeChildSymptomMarks: List<SymptomMark> = emptyList(),
    val activeRemoteDiaryDates: Set<String> = emptySet(),
    val activeRemoteSymptomIconsByDate: Map<String, List<String>> = emptyMap(),
    val activeRemoteQuickMarksByDate: Map<String, List<String>> = emptyMap(),
    val activeRemoteDiaryDetails: List<DiaryEntryWithDetails> = emptyList(),
    val activeRemoteQuickMarks: List<QuickMark> = emptyList(),
    val activeRemoteMedicationEntries: List<MedicationEntry> = emptyList(),
    val activeRemoteMedicationRecords: List<MedicationRecord> = emptyList(),
    val activeRemoteMedicationTakenLogs: List<MedicationTakenLog> = emptyList(),
    val mergedEntries: List<MedicationEntry> = emptyList(),
    val mergedMedications: List<MedicationRecord> = emptyList(),
    val mergedRemoteRecordMap: Map<Long, MedicationRecord> = emptyMap(),
    val localEntryIds: Set<Long> = emptySet(),
    val mergedTakenIds: Set<Long> = emptySet(),
    val currentDay: String = "",
    val headerExpanded: Boolean = false,
    val useRemoteOwnData: Boolean = false,
    val showMedicationPicker: Boolean = false,
    val editingEntryId: Long? = null,
    val selectedDateForEntry: String? = null,
    val showDayMedicationsDialog: Boolean = false,
    val selectedDateStr: String? = null,
    val showManageTakenLogs: Boolean = false,
    val selectedChildUid: String? = null,
    val selectedDependentId: String? = null,
    val localMarkedDates: Set<String> = emptySet(),
    val localMarks: List<SymptomMark> = emptyList(),
    val allMedicationDates: List<String> = emptyList(),
    val medicationTakenLogs: List<MedicationTakenLog> = emptyList(),
    val allSymptoms: List<SymptomRecord> = emptyList(),
    val customIcons: List<CustomIcon> = emptyList(),
    val linkedChildren: List<LinkedChild> = emptyList(),
    val dependents: List<DependentPerson> = emptyList(),
    val activeProfile: UserProfile = UserProfile(),
    val selectedContext: SelectedAppContext = SelectedAppContext(),
    val readOnlyReason: DiaryReadOnlyReason = DiaryReadOnlyReason.None,
    val writeRejected: Boolean = false,
    val courseFocus: CourseFocus? = null,
    val entryAuthors: EntryAuthors = EntryAuthors(),
    val doseTakers: DoseTakers = DoseTakers()
)

sealed interface DiaryReadOnlyReason {
    data object None : DiaryReadOnlyReason
    data object OwnAccountInactive : DiaryReadOnlyReason
    data class ChildInactive(val childName: String) : DiaryReadOnlyReason
    data object ChildLoading : DiaryReadOnlyReason
    data object ChildNotLinked : DiaryReadOnlyReason
}

data class CalendarSectionActions(
    val onNavigateMonth: (Int) -> Unit,
    val onNavigateToMonth: (Int, Int) -> Unit,
    val onDayTap: (String) -> Unit,
    val onSubTabChanged: (DiarySubTab) -> Unit,
    val onUpdateHeader: (Boolean) -> Unit,
    val onSymptomDayTap: (String, (RemovedDayMark) -> Unit) -> Unit,
    val onDeleteRemoteSymptomMark: (RemovedDayMark.Home, String, Long, Set<Long>) -> Unit,
    val onSymptomDayLongPress: (String, String, Int, SymptomMark?) -> Boolean,
    val onToggleSymptomMark: (String, String?, (RemovedDayMark) -> Unit) -> Unit,
    val onUpdateSymptomMarkNote: (String, String, Int, DayMarkRef?, (Boolean) -> Unit) -> Unit,
    val onUpdateRemoteOwnMark: (SymptomMark) -> Boolean,
    val onMarkMedicationTaken: (Long) -> Unit,
    val onMarkMedicationTakenOnDate: (Long, String) -> Unit,
    val onUnmarkMedicationTaken: (Long) -> Unit,
    val onUnmarkMedicationTakenOnDate: (Long, Long, String) -> Unit,
    val onEditMedicationEntry: (Long?, String?) -> Unit,
    val onDeleteMedicationEntry: (MedicationEntry) -> Unit,
    val onAddMedicationEntry: (startDate: String?) -> Unit,
    val onSaveMedicationEntry: (MedicationEntry) -> Unit,
    val onAddCustomMedication: (MedicationRecord) -> Unit,
    val onDismissMedicationPicker: () -> Unit,
    val onDayMedicationsTap: (String) -> Unit,
    val onDismissDayMedications: () -> Unit,
    val onManageTakenLogsTap: () -> Unit,
    val onDismissManageTakenLogs: () -> Unit,
    val onDismissDiarySheet: () -> Unit,
    val onLanguageChanged: (AppLanguage) -> Unit,

    val onPersonTargetChanged: (String?) -> Unit,
    val onDateRangePresetChanged: (DateRangePreset) -> Unit,
    val onSharedDateRangeChanged: (String, String, Boolean) -> Unit,
    val onSelectedStationChanged: (PollenStation) -> Unit,

    val onAddCustomSymptom: (String, String) -> Unit,
    val onAddCustomIcon: (String) -> Unit,
    val onUpdateSymptomRecord: (SymptomRecord) -> Unit,
    val onDeleteSymptomRecord: (SymptomRecord) -> Unit,
    val onUpdateMedicationRecord: (MedicationRecord) -> Unit,
    val onDeleteMedicationRecord: (MedicationRecord) -> Unit,

    val onSaveDiaryEntry: (DiaryEntry, List<DiarySymptom>, List<AllergenEntry>) -> Unit,
    val onDeleteDiaryEntry: (Long) -> Unit,
    val onQuickMarkInserted: (QuickMark) -> Unit,
    val onQuickMarkDeleted: (Long) -> Unit,
    val onQuickMarkUpdated: (mark: QuickMark, person: String?, onApplied: (Boolean) -> Unit) -> Unit,
    val quickMarkStartHour: (String) -> Int,

    val currentPersonKey: () -> String?,

    val onDeleteAllTakenLogsInRange: (Long, String, String) -> Unit,
    val onLoadTakenLogsForEntryInRange: suspend (Long, String, String) -> List<MedicationTakenLog>,
    val onDismissWriteRejected: () -> Unit = {},
    val onMarkDay: (String, String, Int) -> Unit = { _, _, _ -> },
    val onRemoveSymptomMark: (String, Long) -> Unit = { _, _ -> },
    val onRestoreDayMark: (RemovedDayMark, (Boolean) -> Unit) -> Unit = { _, onApplied -> onApplied(false) },
    val onCourseFocused: () -> Unit = {}
)
