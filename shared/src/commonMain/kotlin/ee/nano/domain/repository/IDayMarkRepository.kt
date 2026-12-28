package ee.nano.domain.repository

import ee.nano.domain.model.SymptomMark

interface IDayMarkRepository {

    suspend fun insertSymptomMark(mark: SymptomMark): Long

    suspend fun updateSymptomMark(mark: SymptomMark)

    suspend fun deleteSymptomMark(mark: SymptomMark)

    suspend fun getSymptomMarkForDate(date: String, targetUid: String?): SymptomMark?

    suspend fun getSymptomMarkById(id: Long): SymptomMark?

    suspend fun getAllSelfSymptomMarks(): List<SymptomMark>

    suspend fun getSymptomMarksInRange(startDate: String, endDate: String, targetUid: String?): List<SymptomMark>

    suspend fun getMarkedDatesInRange(startDate: String, endDate: String, targetUid: String?): List<String>
}
