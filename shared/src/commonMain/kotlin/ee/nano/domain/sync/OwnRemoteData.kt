package ee.nano.domain.sync

import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface OwnRemoteData {
    val remoteOwnSymptomMarks: StateFlow<List<SymptomMark>>
    val remoteOwnMedicationEntries: StateFlow<List<MedicationEntry>>
    val remoteOwnMedicationRecords: StateFlow<List<MedicationRecord>>
    val remoteOwnMedicationTakenLogs: StateFlow<List<MedicationTakenLog>>
    val remoteOwnQuickMarks: StateFlow<List<QuickMark>>
    val remoteOwnDiaryEntries: StateFlow<List<DiaryEntry>>
    val remoteOwnDiaryDetails: StateFlow<List<DiaryEntryWithDetails>>
    val savedRowsChanged: Flow<Unit>
}
