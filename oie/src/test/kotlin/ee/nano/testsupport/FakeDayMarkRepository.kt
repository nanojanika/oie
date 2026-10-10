package ee.nano.testsupport

import android.database.sqlite.SQLiteConstraintException
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IDayMarkRepository
import java.util.TreeMap

internal class FakeDayMarkRepository(
    quickMarks: List<QuickMark> = emptyList(),
    symptomMarks: List<SymptomMark> = emptyList(),
) : IDayMarkRepository {

    private val quickRows = TreeMap<Long, QuickMark>()
    private val markRows = TreeMap<Long, SymptomMark>()
    private var lastQuickId = 0L
    private var lastMarkId = 0L

    init {
        quickMarks.forEach { insertQuickRow(it) }
        symptomMarks.forEach { insertMarkRow(it) }
    }

    val quickMarks: List<QuickMark> get() = quickRows.values.toList()

    val symptomMarks: List<SymptomMark> get() = markRows.values.toList()

    override suspend fun insertQuickMark(mark: QuickMark): Long = insertQuickRow(mark)

    private fun insertQuickRow(mark: QuickMark): Long {
        val id = if (mark.id == 0L) lastQuickId + 1 else mark.id
        if (id in quickRows) throw SQLiteConstraintException("UNIQUE constraint failed: quick_marks.id")
        quickRows[id] = mark.copy(id = id)
        lastQuickId = maxOf(lastQuickId, id)
        return id
    }

    override suspend fun updateQuickMark(mark: QuickMark): Int {
        if (mark.id !in quickRows) return 0
        quickRows[mark.id] = mark
        return 1
    }

    override suspend fun deleteQuickMark(mark: QuickMark) {
        quickRows.remove(mark.id)
    }

    override suspend fun getQuickMarksForDate(date: String, targetUid: String?): List<QuickMark> =
        quickFor(targetUid) { it.date == date }

    override suspend fun getQuickMarksForMonth(yearMonth: String, targetUid: String?): List<QuickMark> =
        quickFor(targetUid) { it.date.startsWith("$yearMonth-") }

    override suspend fun getQuickMarksInRange(startDate: String, endDate: String, targetUid: String?): List<QuickMark> =
        quickFor(targetUid) { it.date in startDate..endDate }

    override suspend fun insertSymptomMark(mark: SymptomMark): Long = insertMarkRow(mark)

    private fun insertMarkRow(mark: SymptomMark): Long {
        if (mark.targetUid == null && markRows.values.any { it.isSelfOn(mark.date) && (mark.id == 0L || it.id != mark.id) }) {
            throw SQLiteConstraintException(DayRecordConstraints.ONE_SELF_MARK_PER_DATE)
        }
        val id = if (mark.id == 0L) lastMarkId + 1 else mark.id
        if (id in markRows) throw SQLiteConstraintException("UNIQUE constraint failed: symptom_marks.id")
        checkPersonIndex(mark, id)
        markRows[id] = mark.copy(id = id)
        lastMarkId = maxOf(lastMarkId, id)
        return id
    }

    override suspend fun updateSymptomMark(mark: SymptomMark) {
        if (mark.id !in markRows) return
        if (mark.targetUid == null && markRows.values.any { it.isSelfOn(mark.date) && it.id != mark.id }) {
            throw SQLiteConstraintException(DayRecordConstraints.ONE_SELF_MARK_PER_DATE)
        }
        checkPersonIndex(mark, mark.id)
        markRows[mark.id] = mark
    }

    override suspend fun deleteSymptomMark(mark: SymptomMark) {
        markRows.remove(mark.id)
    }

    override suspend fun getSymptomMarkForDate(date: String, targetUid: String?): SymptomMark? =
        markRows.values.firstOrNull { it.targetUid == targetUid && it.date == date }

    override suspend fun getSymptomMarkById(id: Long): SymptomMark? = markRows[id]

    override suspend fun getAllSelfSymptomMarks(): List<SymptomMark> = marksFor(null) { true }

    override suspend fun getSymptomMarksInRange(startDate: String, endDate: String, targetUid: String?): List<SymptomMark> =
        marksFor(targetUid) { it.date in startDate..endDate }

    override suspend fun getMarkedDatesInRange(startDate: String, endDate: String, targetUid: String?): List<String> =
        marksFor(targetUid) { it.date in startDate..endDate }.map { it.date }

    private fun SymptomMark.isSelfOn(day: String) = targetUid == null && date == day

    private fun checkPersonIndex(mark: SymptomMark, id: Long) {
        if (mark.targetUid != null && markRows.values.any { it.id != id && it.targetUid == mark.targetUid && it.date == mark.date }) {
            throw SQLiteConstraintException("UNIQUE constraint failed: symptom_marks.date, symptom_marks.target_uid")
        }
    }

    private fun quickFor(targetUid: String?, keep: (QuickMark) -> Boolean): List<QuickMark> =
        quickRows.values.filter { it.targetUid == targetUid && keep(it) }.sortedWith(compareBy({ it.date }, { it.createdAt }))

    private fun marksFor(targetUid: String?, keep: (SymptomMark) -> Boolean): List<SymptomMark> =
        markRows.values.filter { it.targetUid == targetUid && keep(it) }.sortedBy { it.date }
}
