package ee.nano.data.repository.contract

import android.database.sqlite.SQLiteConstraintException
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IDayMarkRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

abstract class DayMarkContract : RepositoryContract<IDayMarkRepository>() {

    private fun quick(date: String, createdAt: Long, targetUid: String? = null, icon: String = "🤧", id: Long = 0) =
        QuickMark(id = id, date = date, icon = icon, createdAt = createdAt, targetUid = targetUid, syncState = SyncState.PENDING, updatedAt = CONTRACT_STAMP)

    private fun mark(date: String, targetUid: String? = null, notes: String = "", id: Long = 0) =
        SymptomMark(id = id, date = date, notes = notes, createdAt = 1_000L, targetUid = targetUid, syncState = SyncState.PENDING, updatedAt = CONTRACT_STAMP)

    private fun assertAborts(message: String, write: suspend () -> Unit) {
        val thrown = assertThrows(SQLiteConstraintException::class.java) { runBlocking { write() } }
        assertTrue(thrown.message.orEmpty(), thrown.message.orEmpty().contains(message))
    }

    @Test
    fun `absent marks read empty or null and writes to an absent id change nothing`() = runBlocking {
        assertEquals(emptyList<QuickMark>(), repository.getQuickMarksForDate(DAY, null))
        assertNull(repository.getSymptomMarkForDate(DAY, null))
        assertNull(repository.getSymptomMarkById(7))
        assertEquals(emptyList<SymptomMark>(), repository.getAllSelfSymptomMarks())

        assertEquals(0, repository.updateQuickMark(quick(DAY, createdAt = 1, id = 7)))
        repository.deleteQuickMark(quick(DAY, createdAt = 1, id = 7))
        repository.updateSymptomMark(mark(DAY, id = 7))
        repository.deleteSymptomMark(mark(DAY, id = 7))

        assertEquals(emptyList<QuickMark>(), repository.getQuickMarksInRange(MONTH_START, MONTH_END, null))
        assertEquals(emptyList<SymptomMark>(), repository.getSymptomMarksInRange(MONTH_START, MONTH_END, null))
    }

    @Test
    fun `a quick mark is read back whole under the id it returns, and ids are not reused after a delete`() = runBlocking {
        val first = repository.insertQuickMark(quick(DAY, createdAt = 1).copy(timeSlot = TimeSlot.HOURLY, hour = 14, stationId = 7))
        repository.deleteQuickMark(quick(DAY, createdAt = 1, id = first))
        val second = repository.insertQuickMark(quick(DAY, createdAt = 2, icon = "💧"))

        assertEquals(1L, first)
        assertEquals(2L, second)
        assertEquals(listOf(quick(DAY, createdAt = 2, icon = "💧", id = second)), repository.getQuickMarksForDate(DAY, null))
    }

    @Test
    fun `quick marks read by date then oldest first, for the asked person only, within inclusive bounds`() = runBlocking {
        repository.insertQuickMark(quick("2026-05-31", createdAt = 1))
        repository.insertQuickMark(quick("2026-06-30", createdAt = 5, icon = "b"))
        repository.insertQuickMark(quick("2026-06-01", createdAt = 9, icon = "late"))
        repository.insertQuickMark(quick("2026-06-30", createdAt = 3, icon = "a"))
        repository.insertQuickMark(quick("2026-06-01", createdAt = 2, icon = "early"))
        repository.insertQuickMark(quick("2026-06-15", createdAt = 4, targetUid = "child"))
        repository.insertQuickMark(quick("2026-07-01", createdAt = 1))

        val selfJune = listOf("early", "late", "a", "b")
        assertEquals(selfJune, repository.getQuickMarksInRange(MONTH_START, MONTH_END, null).map { it.icon })
        assertEquals(selfJune, repository.getQuickMarksForMonth("2026-06", null).map { it.icon })
        assertEquals(listOf("early", "late"), repository.getQuickMarksForDate(MONTH_START, null).map { it.icon })
        assertEquals(listOf("2026-06-15"), repository.getQuickMarksForMonth("2026-06", "child").map { it.date })
        assertEquals(emptyList<QuickMark>(), repository.getQuickMarksForDate("2026-06-15", null))
    }

    @Test
    fun `a month read keeps every date of that month, even one synced unpadded or with a time`() = runBlocking {
        repository.insertQuickMark(quick("2026-06-9", createdAt = 1, icon = "unpadded"))
        repository.insertQuickMark(quick("2026-06-31T08:00", createdAt = 2, icon = "timed"))
        repository.insertQuickMark(quick("2026-060-01", createdAt = 3, icon = "not june"))
        repository.insertQuickMark(quick("2026-07-01", createdAt = 4, icon = "july"))

        assertEquals(setOf("unpadded", "timed"), repository.getQuickMarksForMonth("2026-06", null).map { it.icon }.toSet())
    }

    @Test
    fun `a quick mark update keeps its id and returns 1, and returns 0 once the mark is deleted`() = runBlocking {
        val id = repository.insertQuickMark(quick(DAY, createdAt = 1))

        assertEquals(1, repository.updateQuickMark(quick(DAY, createdAt = 1, icon = "🌈", id = id)))
        assertEquals(listOf(quick(DAY, createdAt = 1, icon = "🌈", id = id)), repository.getQuickMarksForDate(DAY, null))

        repository.deleteQuickMark(quick(DAY, createdAt = 1, id = id))
        assertEquals(0, repository.updateQuickMark(quick(DAY, createdAt = 1, icon = "⭐", id = id)))
        assertEquals(emptyList<QuickMark>(), repository.getQuickMarksForDate(DAY, null))
    }

    @Test
    fun `many quick marks share a day, but a stored id aborts the insert and keeps the row`() = runBlocking {
        repository.insertQuickMark(quick(DAY, createdAt = 1, id = 5))
        repository.insertQuickMark(quick(DAY, createdAt = 2))

        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { repository.insertQuickMark(quick(DAY, createdAt = 3, icon = "💧", id = 5)) }
        }

        assertEquals(listOf(5L, 6L), repository.getQuickMarksForDate(DAY, null).map { it.id })
        assertEquals("🤧", repository.getQuickMarksForDate(DAY, null).first().icon)
    }

    @Test
    fun `a day mark is read back by date and by the id it returns`() = runBlocking {
        val id = repository.insertSymptomMark(mark(DAY, notes = "halb päev").copy(stationId = 7))

        val expected = mark(DAY, notes = "halb päev", id = id).copy(stationId = 7)
        assertEquals(expected, repository.getSymptomMarkForDate(DAY, null))
        assertEquals(expected, repository.getSymptomMarkById(id))
        assertNull(repository.getSymptomMarkForDate(DAY, "child"))
    }

    @Test
    fun `day marks read by date, for the asked person only, within inclusive bounds`() = runBlocking {
        repository.insertSymptomMark(mark("2026-06-30"))
        repository.insertSymptomMark(mark("2026-05-31"))
        repository.insertSymptomMark(mark("2026-06-01"))
        repository.insertSymptomMark(mark("2026-07-01"))
        repository.insertSymptomMark(mark("2026-06-10", targetUid = "child"))
        repository.insertSymptomMark(mark("2026-06-12", targetUid = "child"))

        assertEquals(listOf("2026-06-01", "2026-06-30"), repository.getSymptomMarksInRange(MONTH_START, MONTH_END, null).map { it.date })
        assertEquals(setOf("2026-06-01", "2026-06-30"), repository.getMarkedDatesInRange(MONTH_START, MONTH_END, null).toSet())
        assertEquals(setOf("2026-06-10", "2026-06-12"), repository.getMarkedDatesInRange(MONTH_START, MONTH_END, "child").toSet())
        assertEquals(
            listOf("2026-05-31", "2026-06-01", "2026-06-30", "2026-07-01"),
            repository.getAllSelfSymptomMarks().map { it.date },
        )
    }

    @Test
    fun `a day mark update rewrites its row, and a delete removes exactly that row`() = runBlocking {
        val kept = repository.insertSymptomMark(mark(DAY))
        val deleted = repository.insertSymptomMark(mark(DAY, targetUid = "child"))

        repository.updateSymptomMark(mark(DAY, notes = "kõrge", id = kept))
        repository.deleteSymptomMark(mark(DAY, targetUid = "child", id = deleted))

        assertEquals(listOf(mark(DAY, notes = "kõrge", id = kept)), repository.getAllSelfSymptomMarks())
        assertNull(repository.getSymptomMarkById(deleted))
    }

    @Test
    fun `a second self mark on a date aborts with the guard's message and keeps the first`() = runBlocking {
        val first = repository.insertSymptomMark(mark(DAY, notes = "esimene"))
        repository.insertSymptomMark(mark(DAY, targetUid = "child-a"))
        repository.insertSymptomMark(mark(DAY, targetUid = "child-b"))

        assertAborts(DayRecordConstraints.ONE_SELF_MARK_PER_DATE) { repository.insertSymptomMark(mark(DAY)) }
        assertAborts(DayRecordConstraints.ONE_SELF_MARK_PER_DATE) { repository.insertSymptomMark(mark(DAY, id = 99)) }

        assertEquals(listOf(mark(DAY, notes = "esimene", id = first)), repository.getAllSelfSymptomMarks())
        assertNull(repository.getSymptomMarkById(99))
    }

    @Test
    fun `moving a self mark onto a marked self date aborts with the guard's message and changes nothing`() = runBlocking {
        repository.insertSymptomMark(mark(DAY))
        val moved = repository.insertSymptomMark(mark(OTHER_DAY))

        assertAborts(DayRecordConstraints.ONE_SELF_MARK_PER_DATE) { repository.updateSymptomMark(mark(DAY, id = moved)) }

        assertEquals(listOf(DAY, OTHER_DAY), repository.getAllSelfSymptomMarks().map { it.date })
    }

    @Test
    fun `a linked person's second mark on a date aborts on the unique index and keeps the first`() = runBlocking {
        val first = repository.insertSymptomMark(mark(DAY, targetUid = "child", notes = "esimene"))

        assertAborts("UNIQUE constraint failed: symptom_marks") { repository.insertSymptomMark(mark(DAY, targetUid = "child")) }

        assertEquals(mark(DAY, targetUid = "child", notes = "esimene", id = first), repository.getSymptomMarkForDate(DAY, "child"))
    }

    @Test
    fun `a self mark under the id of the self mark already on its date aborts on the key and keeps the stored one`() = runBlocking {
        repository.insertSymptomMark(mark(DAY, notes = "esimene", id = 42))

        assertAborts("UNIQUE constraint failed: symptom_marks.id") { repository.insertSymptomMark(mark(DAY, notes = "teine", id = 42)) }

        assertEquals(listOf(mark(DAY, notes = "esimene", id = 42)), repository.getAllSelfSymptomMarks())
    }

    @Test
    fun `moving a linked person's mark onto a date they already marked aborts on the unique index and changes nothing`() = runBlocking {
        repository.insertSymptomMark(mark(DAY, targetUid = "child"))
        val moved = repository.insertSymptomMark(mark(OTHER_DAY, targetUid = "child"))

        assertAborts("UNIQUE constraint failed: symptom_marks.date, symptom_marks.target_uid") {
            repository.updateSymptomMark(mark(DAY, targetUid = "child", id = moved))
        }

        assertEquals(listOf(DAY, OTHER_DAY), repository.getSymptomMarksInRange(MONTH_START, MONTH_END, "child").map { it.date })
    }

    private companion object {
        const val DAY = "2026-06-15"
        const val OTHER_DAY = "2026-06-16"
        const val MONTH_START = "2026-06-01"
        const val MONTH_END = "2026-06-30"
    }
}
