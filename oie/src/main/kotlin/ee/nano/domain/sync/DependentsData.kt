package ee.nano.domain.sync

import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import kotlinx.coroutines.flow.StateFlow

interface DependentsData {
    val dependents: StateFlow<List<DependentPerson>>
    val dependentsSettled: StateFlow<Boolean>
    val dependentSymptomMarks: StateFlow<Map<String, List<SymptomMark>>>
    val dependentQuickMarks: StateFlow<Map<String, List<QuickMark>>>
    val dependentDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>>
    val dependentMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>>
    val dependentMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>>
    val dependentMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>>
}
