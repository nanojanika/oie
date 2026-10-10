package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithRows
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.SyncState
import ee.nano.domain.repository.IDiaryEntryRepository

class DiaryEntryRepositoryImpl(
    private val dao: DiaryDao,
    private val stamp: RowStamp = RowStamp.System
) : IDiaryEntryRepository {
    private fun DiaryEntry.pending() = copy(syncState = SyncState.PENDING, updatedAt = stamp.next())
    private suspend fun <T> entryRows(entryId: Long, change: suspend () -> T): T {
        var result: Any? = null
        dao.changeEntryRows(entryId, stamp.next()) { result = change() }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    override suspend fun insertEntry(entry: DiaryEntry): Long = dao.insertEntry(entry.pending())
    override suspend fun updateEntry(entry: DiaryEntry) = dao.updateEntry(entry.pending())
    override suspend fun deleteEntry(entry: DiaryEntry) = dao.deleteEntry(entry)
    override suspend fun getEntriesForDate(date: String, targetUid: String?): List<DiaryEntry> = dao.getEntriesForDate(date, targetUid)
    override suspend fun getEntryById(id: Long): DiaryEntry? = dao.getEntryById(id)
    override suspend fun getEntryWithRows(id: Long): DiaryEntryWithRows? = dao.getEntryWithRows(id)
    override suspend fun getEntryWithRowsForDate(date: String, targetUid: String?): DiaryEntryWithRows? =
        dao.getEntryWithRowsForDate(date, targetUid)
    override suspend fun getDatesWithEntries(yearMonth: String, targetUid: String?): List<String> =
        dao.getDatesWithEntries(yearMonth, targetUid)
    override suspend fun getEntriesInRange(startDate: String, endDate: String, targetUid: String?): List<DiaryEntry> =
        dao.getEntriesInRange(startDate, endDate, targetUid)
    override suspend fun hasAnyDiaryData(targetUid: String?): Boolean = dao.hasAnyDiaryData(targetUid)

    override suspend fun insertDiarySymptom(ds: DiarySymptom) = entryRows(ds.diaryEntryId) { dao.insertDiarySymptom(ds) }
    override suspend fun getDiarySymptomsForEntry(entryId: Long): List<DiarySymptom> = dao.getDiarySymptomsForEntry(entryId)
    override suspend fun deleteDiarySymptom(entryId: Long, symptomId: Long) = entryRows(entryId) { dao.deleteDiarySymptom(entryId, symptomId) }
    override suspend fun deleteDiarySymptomsByEntry(entryId: Long) = entryRows(entryId) { dao.deleteDiarySymptomsByEntry(entryId) }
    override suspend fun insertAllergen(allergen: AllergenEntry): Long = entryRows(allergen.diaryEntryId) { dao.insertAllergen(allergen) }
    override suspend fun getAllergensForEntryOnce(entryId: Long): List<AllergenEntry> = dao.getAllergensForEntryOnce(entryId)
    override suspend fun deleteAllergensByEntry(entryId: Long) = entryRows(entryId) { dao.deleteAllergensByEntry(entryId) }
    override suspend fun replaceEntryRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>) =
        dao.replaceEntryRows(entry.pending(), symptoms, allergens)
    override suspend fun insertEntryWithRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>): Long =
        dao.insertEntryWithRows(entry.pending(), symptoms, allergens)
    override suspend fun replaceEntryRowsQueuingCleanup(
        entry: DiaryEntry,
        symptoms: List<DiarySymptom>,
        allergens: List<AllergenEntry>,
        cleanup: PendingRemoteCleanup,
    ) = dao.replaceEntryRowsQueuingCleanup(entry.pending(), symptoms, allergens, cleanup)
    override suspend fun updateEntryWithSymptom(entry: DiaryEntry, symptom: DiarySymptom) = dao.updateEntryWithSymptom(entry.pending(), symptom)
    override suspend fun removeDiarySymptomOrEmptyEntry(entry: DiaryEntry, symptomId: Long): Boolean =
        dao.removeDiarySymptomOrEmptyEntry(entry.id, symptomId, stamp.next())
    override suspend fun getDiarySymptomsInRange(start: String, end: String, targetUid: String?): List<DiarySymptom> =
        dao.getDiarySymptomsInRange(start, end, targetUid)
    override suspend fun getAllergensInRange(start: String, end: String, targetUid: String?): List<AllergenEntry> =
        dao.getAllergensInRange(start, end, targetUid)
    override suspend fun getEntriesWithSymptomsInRange(
        symptomIds: List<Long>,
        startDate: String,
        endDate: String,
        targetUid: String?,
    ): List<DiaryEntry> = dao.getEntriesWithSymptomsInRange(symptomIds, startDate, endDate, targetUid)
    override suspend fun getDatesWithSymptomsInRange(
        symptomIds: List<Long>,
        startDate: String,
        endDate: String,
        targetUid: String?,
    ): List<String> = dao.getDatesWithSymptomsInRange(symptomIds, startDate, endDate, targetUid)
}
