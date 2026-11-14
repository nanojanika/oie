package ee.nano.domain.sync

import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import kotlinx.coroutines.flow.StateFlow

interface LinkedChildrenData {
    val linkedChildren: StateFlow<List<LinkedChild>>
    val linkedChildrenLoaded: StateFlow<Boolean>
    val childrenLinkedParents: StateFlow<Map<String, List<LinkedParent>>>
    val childrenQuickMarks: StateFlow<Map<String, List<QuickMark>>>
    val childrenDiaryEntries: StateFlow<Map<String, List<DiaryEntry>>>
    val childrenDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>>
    val childrenSymptomMarks: StateFlow<Map<String, List<SymptomMark>>>
    val childrenMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>>
    val childrenMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>>
    val childrenMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>>
    val childrenEvidenceErrors: StateFlow<Map<String, Map<String, String>>>

    suspend fun isInactiveLinkedChild(uid: String): Boolean?
}
