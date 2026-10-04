package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.repository.IDiaryEntryRepository

class DiaryEntryRepositoryImpl(private val dao: DiaryDao) : IDiaryEntryRepository {
    override suspend fun insertEntry(entry: DiaryEntry): Long = dao.insertEntry(entry)
    override suspend fun getEntryById(id: Long): DiaryEntry? = dao.getEntryById(id)
    override suspend fun getEntriesInRange(startDate: String, endDate: String, targetUid: String?): List<DiaryEntry> =
        dao.getEntriesInRange(startDate, endDate, targetUid)
    override suspend fun hasAnyDiaryData(targetUid: String?): Boolean = dao.hasAnyDiaryData(targetUid)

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
