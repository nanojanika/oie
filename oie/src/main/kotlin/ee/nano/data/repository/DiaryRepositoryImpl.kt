package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IDiaryRepository
import kotlinx.coroutines.flow.Flow

class DiaryRepositoryImpl(private val dao: DiaryDao) : IDiaryRepository {

    override suspend fun insertEntry(entry: DiaryEntry): Long = dao.insertEntry(entry)
    override suspend fun updateEntry(entry: DiaryEntry) = dao.updateEntry(entry)
    override suspend fun deleteEntry(entry: DiaryEntry) = dao.deleteEntry(entry)
    override suspend fun getEntriesForDate(date: String, targetUid: String?) = dao.getEntriesForDate(date, targetUid)
    override suspend fun getDatesWithEntries(yearMonth: String, targetUid: String?) = dao.getDatesWithEntries(yearMonth, targetUid)
    override suspend fun getEntriesInRange(startDate: String, endDate: String, targetUid: String?) = dao.getEntriesInRange(startDate, endDate, targetUid)

    override suspend fun insertSymptom(symptom: SymptomRecord): Long = dao.insertSymptom(symptom)
    override fun getAllSymptoms(): Flow<List<SymptomRecord>> = dao.getAllSymptoms()
    override suspend fun getAllSymptomsOnce(): List<SymptomRecord> = dao.getAllSymptomsOnce()

    override suspend fun insertDiarySymptom(ds: DiarySymptom) = dao.insertDiarySymptom(ds)
    override suspend fun getDiarySymptomsForEntry(entryId: Long) = dao.getDiarySymptomsForEntry(entryId)
    override suspend fun deleteDiarySymptomsByEntry(entryId: Long) = dao.deleteDiarySymptomsByEntry(entryId)
    override suspend fun getDiarySymptomsInRange(start: String, end: String, targetUid: String?) = dao.getDiarySymptomsInRange(start, end, targetUid)

    override suspend fun insertAllergen(allergen: AllergenEntry): Long = dao.insertAllergen(allergen)
    override suspend fun deleteAllergen(allergen: AllergenEntry) = dao.deleteAllergen(allergen)
    override suspend fun getAllergensForEntryOnce(entryId: Long) = dao.getAllergensForEntryOnce(entryId)
    override suspend fun deleteAllergensByEntry(entryId: Long) = dao.deleteAllergensByEntry(entryId)
    override suspend fun getAllergensInRange(start: String, end: String) = dao.getAllergensInRange(start, end)

    override suspend fun insertQuickMark(mark: QuickMark): Long = dao.insertQuickMark(mark)
    override suspend fun deleteQuickMark(mark: QuickMark) = dao.deleteQuickMark(mark)
    override suspend fun getQuickMarksForDate(date: String, targetUid: String?) = dao.getQuickMarksForDate(date, targetUid)
    override suspend fun getQuickMarksForMonth(yearMonth: String, targetUid: String?) = dao.getQuickMarksForMonth(yearMonth, targetUid)

    override suspend fun insertCustomIcon(icon: CustomIcon): Long = dao.insertCustomIcon(icon)
    override fun getAllCustomIcons(): Flow<List<CustomIcon>> = dao.getAllCustomIcons()

    override suspend fun insertSymptomMark(mark: SymptomMark): Long = dao.insertSymptomMark(mark)
    override suspend fun deleteSymptomMark(mark: SymptomMark) = dao.deleteSymptomMark(mark)
    override suspend fun updateSymptomMark(mark: SymptomMark) = dao.updateSymptomMark(mark)
    override suspend fun getSymptomMarkForDate(date: String, targetUid: String?) = dao.getSymptomMarkForDate(date, targetUid)
    override suspend fun getSymptomMarksInRange(startDate: String, endDate: String, targetUid: String?) = dao.getSymptomMarksInRange(startDate, endDate, targetUid)
    override suspend fun getMarkedDatesInRange(startDate: String, endDate: String, targetUid: String?) = dao.getMarkedDatesInRange(startDate, endDate, targetUid)
}
