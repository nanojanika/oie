package ee.nano.testsupport

import ee.nano.data.local.DiaryDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal class FakeDiaryDao : DiaryDao {
    override suspend fun hasAnyDiaryData(targetUid: String?) = false
    override suspend fun getEntryCount(targetUid: String?) = 0
    override suspend fun getSymptomMarkCount(targetUid: String?) = 0
    override suspend fun getQuickMarkCount(targetUid: String?) = 0

    override suspend fun insertEntry(entry: ee.nano.domain.model.DiaryEntry) = 0L
    override suspend fun updateEntry(entry: ee.nano.domain.model.DiaryEntry) {}
    override suspend fun deleteEntry(entry: ee.nano.domain.model.DiaryEntry) {}
    override suspend fun getEntriesForDate(date: String, targetUid: String?) = emptyList<ee.nano.domain.model.DiaryEntry>()
    override suspend fun getDatesWithEntries(yearMonth: String, targetUid: String?) = emptyList<String>()
    override suspend fun getEntriesInRange(startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.DiaryEntry>()
    override suspend fun insertSymptom(symptom: ee.nano.domain.model.SymptomRecord) = 0L
    override suspend fun updateSymptom(record: ee.nano.domain.model.SymptomRecord) {}
    override suspend fun deleteSymptom(record: ee.nano.domain.model.SymptomRecord) {}
    override suspend fun deleteDiarySymptomsBySymptomId(symptomId: Long) {}
    override fun getAllSymptoms(): Flow<List<ee.nano.domain.model.SymptomRecord>> = flowOf(emptyList())
    override suspend fun getAllSymptomsOnce() = emptyList<ee.nano.domain.model.SymptomRecord>()
    override suspend fun insertDiarySymptom(ds: ee.nano.domain.model.DiarySymptom) {}
    override suspend fun getDiarySymptomsForEntry(entryId: Long) = emptyList<ee.nano.domain.model.DiarySymptom>()
    override suspend fun deleteDiarySymptom(entryId: Long, symptomId: Long) {}
    override suspend fun deleteDiarySymptomsByEntry(entryId: Long) {}
    override suspend fun getDiarySymptomsInRange(start: String, end: String, targetUid: String?) = emptyList<ee.nano.domain.model.DiarySymptom>()
    override suspend fun getDatesWithSymptomsInRange(symptomIds: List<Long>, startDate: String, endDate: String, targetUid: String?) = emptyList<String>()
    override suspend fun getEntriesWithSymptomsInRange(symptomIds: List<Long>, startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.DiaryEntry>()
    override suspend fun insertAllergen(allergen: ee.nano.domain.model.AllergenEntry) = 0L
    override suspend fun deleteAllergen(allergen: ee.nano.domain.model.AllergenEntry) {}
    override suspend fun getAllergensForEntryOnce(entryId: Long) = emptyList<ee.nano.domain.model.AllergenEntry>()
    override suspend fun deleteAllergensByEntry(entryId: Long) {}
    override suspend fun getAllergensInRange(start: String, end: String, targetUid: String?) = emptyList<ee.nano.domain.model.AllergenEntry>()
    override suspend fun insertQuickMark(mark: ee.nano.domain.model.QuickMark) = 0L
    override suspend fun deleteQuickMark(mark: ee.nano.domain.model.QuickMark) {}
    override suspend fun updateQuickMark(mark: ee.nano.domain.model.QuickMark): Int = 1
    override suspend fun getQuickMarksForDate(date: String, targetUid: String?) = emptyList<ee.nano.domain.model.QuickMark>()
    override suspend fun getQuickMarksForMonth(yearMonth: String, targetUid: String?) = emptyList<ee.nano.domain.model.QuickMark>()
    override suspend fun getQuickMarksInRange(startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.QuickMark>()
    override suspend fun insertCustomIcon(icon: ee.nano.domain.model.CustomIcon) = 0L
    override fun getAllCustomIcons(): Flow<List<ee.nano.domain.model.CustomIcon>> = flowOf(emptyList())
    override suspend fun getAllCustomIconsOnce() = emptyList<ee.nano.domain.model.CustomIcon>()
    override suspend fun insertSymptomMark(mark: ee.nano.domain.model.SymptomMark) = 0L
    override suspend fun deleteSymptomMark(mark: ee.nano.domain.model.SymptomMark) {}
    override suspend fun updateSymptomMark(mark: ee.nano.domain.model.SymptomMark) {}
    override suspend fun getSymptomMarkForDate(date: String, targetUid: String?) = null
    override suspend fun getMarkedDatesForMonth(yearMonth: String, targetUid: String?) = emptyList<String>()
    override suspend fun getSymptomMarksInRange(startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.SymptomMark>()
    override suspend fun getMarkedDatesInRange(startDate: String, endDate: String, targetUid: String?) = emptyList<String>()
    override suspend fun insertMedication(medication: ee.nano.domain.model.MedicationRecord) = 0L
    override suspend fun updateMedication(medication: ee.nano.domain.model.MedicationRecord) {}
    override suspend fun deleteMedication(medication: ee.nano.domain.model.MedicationRecord) {}
    override fun getAllMedications(targetUid: String?): Flow<List<ee.nano.domain.model.MedicationRecord>> = flowOf(emptyList())
    override suspend fun getAllMedicationsOnce(targetUid: String?) = emptyList<ee.nano.domain.model.MedicationRecord>()
    override suspend fun getAllMedicationsUnfilteredOnce() = emptyList<ee.nano.domain.model.MedicationRecord>()
    override suspend fun getMedicationByName(name: String, targetUid: String?) = null
    override suspend fun getMedicationRecord(id: Long): ee.nano.domain.model.MedicationRecord? = null
    override suspend fun insertMedicationEntry(entry: ee.nano.domain.model.MedicationEntry) = 0L
    override suspend fun updateMedicationEntry(entry: ee.nano.domain.model.MedicationEntry) {}
    override suspend fun deleteMedicationEntry(entry: ee.nano.domain.model.MedicationEntry) {}
    override suspend fun getMedicationEntriesInRange(startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.MedicationEntry>()
    override suspend fun getMedicationEntriesForDate(date: String, targetUid: String?) = emptyList<ee.nano.domain.model.MedicationEntry>()
    override suspend fun getActiveMedicationEntries() = emptyList<ee.nano.domain.model.MedicationEntry>()
    override suspend fun getMedicationEntriesForMonthOwn(startDate: String, endDate: String) = emptyList<ee.nano.domain.model.MedicationEntry>()
    override suspend fun getMedicationEntriesForMonthTarget(startDate: String, endDate: String, targetUid: String) = emptyList<ee.nano.domain.model.MedicationEntry>()
    override suspend fun deleteMedicationEntryById(id: Long) {}
    override suspend fun getActiveMedicationEntriesOwn() = emptyList<ee.nano.domain.model.MedicationEntry>()
    override suspend fun getActiveMedicationEntriesTarget(targetUid: String) = emptyList<ee.nano.domain.model.MedicationEntry>()
    override suspend fun getAllMedicationEntriesOwn() = emptyList<ee.nano.domain.model.MedicationEntry>()
    override suspend fun getAllMedicationEntriesTarget(targetUid: String) = emptyList<ee.nano.domain.model.MedicationEntry>()
    override suspend fun insertMedicationTakenLog(log: ee.nano.domain.model.MedicationTakenLog) = 0L
    override suspend fun deleteMedicationTakenLog(log: ee.nano.domain.model.MedicationTakenLog) {}
    override suspend fun getMedicationTakenLogsForEntry(entryId: Long) = emptyList<ee.nano.domain.model.MedicationTakenLog>()
    override suspend fun getMedicationTakenLogForDate(entryId: Long, date: String, targetUid: String?) = null
    override suspend fun getMedicationTakenLogsForDate(date: String, targetUid: String?) = emptyList<ee.nano.domain.model.MedicationTakenLog>()
    override suspend fun getMedicationTakenLogsInRange(startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.MedicationTakenLog>()
    override suspend fun getMedicationTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.MedicationTakenLog>()
    override suspend fun getMedicationEntry(id: Long) = null
    override suspend fun getMedicationEntryByMatch(medicationId: Long, startDate: String, targetUid: String?) = null
    override suspend fun getMedicationEntryByRemoteId(remoteId: Long): ee.nano.domain.model.MedicationEntry? = null
    override suspend fun getMedicationEntryByRemoteIdAndTarget(remoteId: Long, targetUid: String?): ee.nano.domain.model.MedicationEntry? = null
    override suspend fun getMedicationEntryByFlexibleId(id: Long, targetUid: String?): ee.nano.domain.model.MedicationEntry? = null
    override suspend fun updateMedicationStatus(id: Long, status: ee.nano.domain.enum.MedicationStatus) {}
    override suspend fun getEntriesToComplete(today: String) = emptyList<Long>()
    override suspend fun markEntriesCompleted(ids: List<Long>) {}
    override suspend fun activatePlannedEntries(today: String) {}
    override suspend fun syncMedicationStatuses(today: String) = emptyList<Long>()

    override suspend fun deleteAllDiaryEntries() {}
    override suspend fun deleteAllQuickMarks() {}
    override suspend fun deleteAllSymptomMarks() {}
    override suspend fun deleteMedicationTakenLogsForTarget(targetUid: String) {}
    override suspend fun deleteMedicationEntriesForTarget(targetUid: String) {}
    override suspend fun deleteCustomMedicationRecordsForTarget(targetUid: String) {}
    override suspend fun retargetSharedCustomMedicationRecords(targetUid: String) {}
    override suspend fun deleteUnsharedCustomMedicationRecords(targetUid: String) {}
    override suspend fun deleteDiaryEntriesForTarget(targetUid: String) {}
    override suspend fun deleteQuickMarksForTarget(targetUid: String) {}
    override suspend fun deleteSymptomMarksForTarget(targetUid: String) {}
    override suspend fun deleteAllMedicationEntries() {}
    override suspend fun deleteAllMedicationTakenLogs() {}
    override suspend fun deleteAllCustomIcons() {}
    override suspend fun deleteCustomSymptomRecords() {}
    override suspend fun deleteCustomMedicationRecords() {}
    override suspend fun getEntryById(id: Long): ee.nano.domain.model.DiaryEntry? = null
    override suspend fun getSymptomMarkById(id: Long): ee.nano.domain.model.SymptomMark? = null
    override suspend fun getAllSelfSymptomMarks() = emptyList<ee.nano.domain.model.SymptomMark>()
    override suspend fun insertPendingRemoteCleanup(cleanup: ee.nano.domain.model.PendingRemoteCleanup) = 0L
    override suspend fun getPendingRemoteCleanups() = emptyList<ee.nano.domain.model.PendingRemoteCleanup>()
    override suspend fun deletePendingRemoteCleanup(id: Long) {}
    override suspend fun deleteAllPendingRemoteCleanups() {}
    override suspend fun deletePendingRemoteCleanupsForTarget(targetUid: String) {}
}
