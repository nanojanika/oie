package ee.nano.domain.repository

import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom

interface IDiaryEntryRepository {

    suspend fun insertEntry(entry: DiaryEntry): Long

    suspend fun getEntryById(id: Long): DiaryEntry?

    suspend fun getEntriesInRange(startDate: String, endDate: String, targetUid: String?): List<DiaryEntry>

    suspend fun hasAnyDiaryData(targetUid: String?): Boolean

    suspend fun getDiarySymptomsInRange(start: String, end: String, targetUid: String?): List<DiarySymptom>

    suspend fun getAllergensInRange(start: String, end: String, targetUid: String?): List<AllergenEntry>

    suspend fun getEntriesWithSymptomsInRange(symptomIds: List<Long>, startDate: String, endDate: String, targetUid: String?): List<DiaryEntry>

    suspend fun getDatesWithSymptomsInRange(symptomIds: List<Long>, startDate: String, endDate: String, targetUid: String?): List<String>
}
