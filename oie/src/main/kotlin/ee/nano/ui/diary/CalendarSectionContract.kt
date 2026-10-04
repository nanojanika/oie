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
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.CustomIcon
import ee.nano.util.AppLanguage

data class CalendarSectionState(
    val calendarState: CalendarUiState,
    val selectedDay: DiaryInitialData?,
    val activeSubTab: DiarySubTab,
    val isInactive: Boolean,
    val isSymptomTabReadOnly: Boolean,
    val activeTargetUid: String?,
    val activeTargetName: String?,
    val showOwnData: Boolean,
    val remoteOwnSymptomDates: Set<String>,
    val rawRemoteOwnSymptomMarks: List<SymptomMark>,
    val activeChildSymptomMarks: List<SymptomMark>,
    val activeRemoteDiaryDates: Set<String>,
    val activeRemoteSymptomIconsByDate: Map<String, List<String>>,
    val activeRemoteQuickMarksByDate: Map<String, List<String>>,
    val activeRemoteDiaryDetails: List<DiaryEntryWithDetails>,
    val activeRemoteQuickMarks: List<QuickMark>,
    val activeRemoteMedicationEntries: List<MedicationEntry>,
    val activeRemoteMedicationRecords: List<MedicationRecord>,
    val activeRemoteMedicationTakenLogs: List<MedicationTakenLog>,
    val mergedEntries: List<MedicationEntry>,
    val mergedMedications: List<MedicationRecord>,
    val mergedRemoteRecordMap: Map<Long, MedicationRecord>,
    val localEntryIds: Set<Long>,
    val mergedTakenIds: Set<Long>,
    val currentDay: String,
    val headerExpanded: Boolean,
    val useRemoteOwnData: Boolean,
    val showMedicationPicker: Boolean,
    val editingEntryId: Long?,
    val selectedDateForEntry: String?,
    val showDayMedicationsDialog: Boolean,
    val selectedDateStr: String?,
    val showManageTakenLogs: Boolean,
    val selectedChildUid: String?,
    val selectedDependentId: String?,
    val localMarkedDates: Set<String>,
    val localMarks: List<SymptomMark>,
    val allMedicationDates: List<String>,
    val medicationTakenLogs: List<MedicationTakenLog>,
    val allSymptoms: List<SymptomRecord>,
    val customIcons: List<CustomIcon>,
    val linkedChildren: List<LinkedChild>,
    val dependents: List<DependentPerson>,
    val activeProfile: UserProfile,
    val selectedContext: SelectedAppContext,
    val readOnlyReason: DiaryReadOnlyReason = DiaryReadOnlyReason.None,
    val writeRejected: Boolean = false,
    val localEntryMarkDates: Set<String> = emptySet()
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
    val onSymptomDayTap: (String) -> Unit,
    val onSymptomDayLongPress: (String, String, Int, SymptomMark?) -> Boolean,
    val onToggleSymptomMark: (String, String?) -> Unit,
    val onUpdateSymptomMarkNote: (String, String, Int, DayMarkRef?, (Boolean) -> Unit) -> Unit,
    val onUpdateRemoteOwnMark: (SymptomMark) -> Boolean,
    val onMarkMedicationTaken: (Long) -> Unit,
    val onMarkMedicationTakenOnDate: (Long, String) -> Unit,
    val onUnmarkMedicationTaken: (Long) -> Unit,
    val onUnmarkMedicationTakenOnDate: (Long, Long, String) -> Unit,
    val onEditMedicationEntry: (Long?, String?) -> Unit,
    val onDeleteMedicationEntry: (MedicationEntry) -> Unit,
    val onAddMedicationEntry: () -> Unit,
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
    val onSelectedStationChanged: (OieStation) -> Unit,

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
    val onQuickMarkUpdated: (QuickMark) -> Unit,

    val currentPersonKey: () -> String?,

    val onDeleteAllTakenLogsInRange: (Long, String, String) -> Unit,
    val onLoadTakenLogsForEntryInRange: suspend (Long, String, String) -> List<MedicationTakenLog>,
    val onDismissWriteRejected: () -> Unit = {},
    val onMarkDay: (String, String) -> Unit = { _, _ -> },
    val onRemoveSymptomMark: (String, Long) -> Unit = { _, _ -> },
    val onRemoveEntryDayMark: (String, Long) -> Unit = { _, _ -> }
)
