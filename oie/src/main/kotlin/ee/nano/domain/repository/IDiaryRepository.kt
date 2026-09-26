package ee.nano.domain.repository

import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import kotlinx.coroutines.flow.Flow

interface IDiaryRepository {

    suspend fun insertEntry(entry: DiaryEntry): Long
    suspend fun updateEntry(entry: DiaryEntry)
    suspend fun deleteEntry(entry: DiaryEntry)
    suspend fun getEntriesForDate(date: String, targetUid: String?): List<DiaryEntry>
    suspend fun getDatesWithEntries(yearMonth: String, targetUid: String?): List<String>
    suspend fun getEntriesInRange(startDate: String, endDate: String, targetUid: String?): List<DiaryEntry>

    suspend fun insertSymptom(symptom: SymptomRecord): Long
    fun getAllSymptoms(): Flow<List<SymptomRecord>>
    suspend fun getAllSymptomsOnce(): List<SymptomRecord>

    suspend fun insertDiarySymptom(ds: DiarySymptom)
    suspend fun getDiarySymptomsForEntry(entryId: Long): List<DiarySymptom>
    suspend fun deleteDiarySymptomsByEntry(entryId: Long)
    suspend fun getDiarySymptomsInRange(start: String, end: String, targetUid: String?): List<DiarySymptom>

    suspend fun insertAllergen(allergen: AllergenEntry): Long
    suspend fun deleteAllergen(allergen: AllergenEntry)
    suspend fun getAllergensForEntryOnce(entryId: Long): List<AllergenEntry>
    suspend fun deleteAllergensByEntry(entryId: Long)
    suspend fun getAllergensInRange(start: String, end: String, targetUid: String?): List<AllergenEntry>

    suspend fun insertQuickMark(mark: QuickMark): Long
    suspend fun deleteQuickMark(mark: QuickMark)
    suspend fun getQuickMarksForDate(date: String, targetUid: String?): List<QuickMark>
    suspend fun getQuickMarksForMonth(yearMonth: String, targetUid: String?): List<QuickMark>

    suspend fun insertCustomIcon(icon: CustomIcon): Long
    fun getAllCustomIcons(): Flow<List<CustomIcon>>

    suspend fun insertSymptomMark(mark: SymptomMark): Long
    suspend fun deleteSymptomMark(mark: SymptomMark)
    suspend fun updateSymptomMark(mark: SymptomMark)
    suspend fun getSymptomMarkForDate(date: String, targetUid: String?): SymptomMark?
    suspend fun getSymptomMarksInRange(startDate: String, endDate: String, targetUid: String?): List<SymptomMark>
    suspend fun getMarkedDatesInRange(startDate: String, endDate: String, targetUid: String?): List<String>
}
