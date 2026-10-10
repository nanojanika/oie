package ee.nano.domain.repository

import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithRows
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PendingRemoteCleanup

interface IDiaryEntryRepository {

    suspend fun insertEntry(entry: DiaryEntry): Long

    suspend fun updateEntry(entry: DiaryEntry)

    suspend fun deleteEntry(entry: DiaryEntry)

    suspend fun getEntriesForDate(date: String, targetUid: String?): List<DiaryEntry>

    suspend fun getEntryById(id: Long): DiaryEntry?

    suspend fun getEntryWithRows(id: Long): DiaryEntryWithRows?

    suspend fun getEntryWithRowsForDate(date: String, targetUid: String?): DiaryEntryWithRows?

    suspend fun getDatesWithEntries(yearMonth: String, targetUid: String?): List<String>

    suspend fun getEntriesInRange(startDate: String, endDate: String, targetUid: String?): List<DiaryEntry>

    suspend fun hasAnyDiaryData(targetUid: String?): Boolean

    suspend fun insertDiarySymptom(ds: DiarySymptom)

    suspend fun getDiarySymptomsForEntry(entryId: Long): List<DiarySymptom>

    suspend fun deleteDiarySymptom(entryId: Long, symptomId: Long)

    suspend fun deleteDiarySymptomsByEntry(entryId: Long)

    suspend fun insertAllergen(allergen: AllergenEntry): Long

    suspend fun getAllergensForEntryOnce(entryId: Long): List<AllergenEntry>

    suspend fun deleteAllergensByEntry(entryId: Long)

    suspend fun replaceEntryRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>)

    suspend fun insertEntryWithRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>): Long

    suspend fun replaceEntryRowsQueuingCleanup(
        entry: DiaryEntry,
        symptoms: List<DiarySymptom>,
        allergens: List<AllergenEntry>,
        cleanup: PendingRemoteCleanup,
    )

    suspend fun updateEntryWithSymptom(entry: DiaryEntry, symptom: DiarySymptom)

    suspend fun removeDiarySymptomOrEmptyEntry(entry: DiaryEntry, symptomId: Long): Boolean

    suspend fun getDiarySymptomsInRange(start: String, end: String, targetUid: String?): List<DiarySymptom>

    suspend fun getAllergensInRange(start: String, end: String, targetUid: String?): List<AllergenEntry>

    suspend fun getEntriesWithSymptomsInRange(symptomIds: List<Long>, startDate: String, endDate: String, targetUid: String?): List<DiaryEntry>

    suspend fun getDatesWithSymptomsInRange(symptomIds: List<Long>, startDate: String, endDate: String, targetUid: String?): List<String>
}
