package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SyncState.PENDING
import ee.nano.domain.model.editStampAfter
import ee.nano.domain.repository.IDayMarkRepository

class DayMarkRepositoryImpl(
    private val dao: DiaryDao,
    private val stamp: RowStamp = RowStamp.System
) : IDayMarkRepository {
    private fun QuickMark.pending() = copy(syncState = PENDING, updatedAt = editStampAfter(stamp.next(), updatedAt))
    private fun SymptomMark.pending() = copy(syncState = PENDING, updatedAt = editStampAfter(stamp.next(), updatedAt))

    override suspend fun insertQuickMark(mark: QuickMark): Long = dao.insertQuickMark(mark.pending())
    override suspend fun updateQuickMark(mark: QuickMark): Int = dao.updateQuickMark(mark.pending())
    override suspend fun deleteQuickMark(mark: QuickMark) = dao.deleteQuickMark(mark)
    override suspend fun getQuickMarksForDate(date: String, targetUid: String?): List<QuickMark> =
        dao.getQuickMarksForDate(date, targetUid)
    override suspend fun getQuickMarksForMonth(yearMonth: String, targetUid: String?): List<QuickMark> =
        dao.getQuickMarksForMonth(yearMonth, targetUid)
    override suspend fun getQuickMarksInRange(startDate: String, endDate: String, targetUid: String?): List<QuickMark> =
        dao.getQuickMarksInRange(startDate, endDate, targetUid)

    override suspend fun insertSymptomMark(mark: SymptomMark): Long = dao.insertSymptomMark(mark.pending())
    override suspend fun updateSymptomMark(mark: SymptomMark) = dao.updateSymptomMark(mark.pending())
    override suspend fun deleteSymptomMark(mark: SymptomMark) = dao.deleteSymptomMark(mark)
    override suspend fun getSymptomMarkForDate(date: String, targetUid: String?): SymptomMark? =
        dao.getSymptomMarkForDate(date, targetUid)
    override suspend fun getSymptomMarkById(id: Long): SymptomMark? = dao.getSymptomMarkById(id)
    override suspend fun getAllSelfSymptomMarks(): List<SymptomMark> = dao.getAllSelfSymptomMarks()
    override suspend fun getSymptomMarksInRange(startDate: String, endDate: String, targetUid: String?): List<SymptomMark> =
        dao.getSymptomMarksInRange(startDate, endDate, targetUid)
    override suspend fun getMarkedDatesInRange(startDate: String, endDate: String, targetUid: String?): List<String> =
        dao.getMarkedDatesInRange(startDate, endDate, targetUid)
}
