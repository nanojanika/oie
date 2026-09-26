package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.data.local.SymptomDao
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IDiaryRepository
import kotlinx.coroutines.flow.Flow

class DiaryRepositoryImpl(
    private val diaryDao: DiaryDao,
    private val symptomDao: SymptomDao
) : IDiaryRepository {

    override suspend fun insertEntry(entry: DiaryEntry): Long = diaryDao.insertEntry(entry)
    override suspend fun updateEntry(entry: DiaryEntry) = diaryDao.updateEntry(entry)
    override suspend fun deleteEntry(entry: DiaryEntry) = diaryDao.deleteEntry(entry)
    override suspend fun getEntriesForDate(date: String, targetUid: String?) = diaryDao.getEntriesForDate(date, targetUid)
    override suspend fun getDatesWithEntries(yearMonth: String, targetUid: String?) = diaryDao.getDatesWithEntries(yearMonth, targetUid)
    override suspend fun getEntriesInRange(startDate: String, endDate: String, targetUid: String?) = diaryDao.getEntriesInRange(startDate, endDate, targetUid)

    override suspend fun insertSymptom(symptom: SymptomRecord): Long = symptomDao.insertSymptom(symptom)
    override fun getAllSymptoms(): Flow<List<SymptomRecord>> = symptomDao.getAllSymptoms()
    override suspend fun getAllSymptomsOnce(): List<SymptomRecord> = symptomDao.getAllSymptomsOnce()

    override suspend fun insertDiarySymptom(ds: DiarySymptom) = symptomDao.insertDiarySymptom(ds)
    override suspend fun getDiarySymptomsForEntry(entryId: Long) = symptomDao.getDiarySymptomsForEntry(entryId)
    override suspend fun deleteDiarySymptomsByEntry(entryId: Long) = symptomDao.deleteDiarySymptomsByEntry(entryId)
    override suspend fun getDiarySymptomsInRange(start: String, end: String, targetUid: String?) = symptomDao.getDiarySymptomsInRange(start, end, targetUid)

    override suspend fun insertAllergen(allergen: AllergenEntry): Long = diaryDao.insertAllergen(allergen)
    override suspend fun deleteAllergen(allergen: AllergenEntry) = diaryDao.deleteAllergen(allergen)
    override suspend fun getAllergensForEntryOnce(entryId: Long) = diaryDao.getAllergensForEntryOnce(entryId)
    override suspend fun deleteAllergensByEntry(entryId: Long) = diaryDao.deleteAllergensByEntry(entryId)
    override suspend fun getAllergensInRange(start: String, end: String, targetUid: String?) = diaryDao.getAllergensInRange(start, end, targetUid)

    override suspend fun insertQuickMark(mark: QuickMark): Long = diaryDao.insertQuickMark(mark)
    override suspend fun deleteQuickMark(mark: QuickMark) = diaryDao.deleteQuickMark(mark)
    override suspend fun getQuickMarksForDate(date: String, targetUid: String?) = diaryDao.getQuickMarksForDate(date, targetUid)
    override suspend fun getQuickMarksForMonth(yearMonth: String, targetUid: String?) = diaryDao.getQuickMarksForMonth(yearMonth, targetUid)

    override suspend fun insertCustomIcon(icon: CustomIcon): Long = diaryDao.insertCustomIcon(icon)
    override fun getAllCustomIcons(): Flow<List<CustomIcon>> = diaryDao.getAllCustomIcons()

    override suspend fun insertSymptomMark(mark: SymptomMark): Long = diaryDao.insertSymptomMark(mark)
    override suspend fun deleteSymptomMark(mark: SymptomMark) = diaryDao.deleteSymptomMark(mark)
    override suspend fun updateSymptomMark(mark: SymptomMark) = diaryDao.updateSymptomMark(mark)
    override suspend fun getSymptomMarkForDate(date: String, targetUid: String?) = diaryDao.getSymptomMarkForDate(date, targetUid)
    override suspend fun getSymptomMarksInRange(startDate: String, endDate: String, targetUid: String?) = diaryDao.getSymptomMarksInRange(startDate, endDate, targetUid)
    override suspend fun getMarkedDatesInRange(startDate: String, endDate: String, targetUid: String?) = diaryDao.getMarkedDatesInRange(startDate, endDate, targetUid)
}
