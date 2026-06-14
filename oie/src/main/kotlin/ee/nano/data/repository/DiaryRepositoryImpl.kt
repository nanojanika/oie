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
    override suspend fun getEntriesForDate(date: String) = dao.getEntriesForDate(date)
    override suspend fun getDatesWithEntries(yearMonth: String) = dao.getDatesWithEntries(yearMonth)
    override suspend fun getEntriesInRange(startDate: String, endDate: String) = dao.getEntriesInRange(startDate, endDate)

    override suspend fun insertSymptom(symptom: SymptomRecord): Long = dao.insertSymptom(symptom)
    override fun getAllSymptoms(): Flow<List<SymptomRecord>> = dao.getAllSymptoms()
    override suspend fun getAllSymptomsOnce(): List<SymptomRecord> = dao.getAllSymptomsOnce()

    override suspend fun insertDiarySymptom(ds: DiarySymptom) = dao.insertDiarySymptom(ds)
    override suspend fun getDiarySymptomsForEntry(entryId: Long) = dao.getDiarySymptomsForEntry(entryId)
    override suspend fun deleteDiarySymptomsByEntry(entryId: Long) = dao.deleteDiarySymptomsByEntry(entryId)
    override suspend fun getDiarySymptomsInRange(start: String, end: String) = dao.getDiarySymptomsInRange(start, end)

    override suspend fun insertAllergen(allergen: AllergenEntry): Long = dao.insertAllergen(allergen)
    override suspend fun deleteAllergen(allergen: AllergenEntry) = dao.deleteAllergen(allergen)
    override suspend fun getAllergensForEntryOnce(entryId: Long) = dao.getAllergensForEntryOnce(entryId)
    override suspend fun deleteAllergensByEntry(entryId: Long) = dao.deleteAllergensByEntry(entryId)
    override suspend fun getAllergensInRange(start: String, end: String) = dao.getAllergensInRange(start, end)

    override suspend fun insertQuickMark(mark: QuickMark): Long = dao.insertQuickMark(mark)
    override suspend fun deleteQuickMark(mark: QuickMark) = dao.deleteQuickMark(mark)
    override suspend fun getQuickMarksForDate(date: String) = dao.getQuickMarksForDate(date)
    override suspend fun getQuickMarksForMonth(yearMonth: String) = dao.getQuickMarksForMonth(yearMonth)

    override suspend fun insertCustomIcon(icon: CustomIcon): Long = dao.insertCustomIcon(icon)
    override fun getAllCustomIcons(): Flow<List<CustomIcon>> = dao.getAllCustomIcons()

    override suspend fun insertSymptomMark(mark: SymptomMark): Long = dao.insertSymptomMark(mark)
    override suspend fun deleteSymptomMark(mark: SymptomMark) = dao.deleteSymptomMark(mark)
    override suspend fun updateSymptomMark(mark: SymptomMark) = dao.updateSymptomMark(mark)
    override suspend fun getSymptomMarkForDate(date: String) = dao.getSymptomMarkForDate(date)
    override suspend fun getSymptomMarksInRange(startDate: String, endDate: String) = dao.getSymptomMarksInRange(startDate, endDate)
    override suspend fun getMarkedDatesInRange(startDate: String, endDate: String) = dao.getMarkedDatesInRange(startDate, endDate)
}
