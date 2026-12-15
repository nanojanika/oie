package ee.nano.domain.usecase

import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.usecase.ToggleDayMarkUseCase.Change
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.remoteWriteRouter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi

@OptIn(ExperimentalCoroutinesApi::class)
class ToggleDayMarkUseCaseTest {

    private val dayMarks = FakeDayMarkRepository()

    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val router = remoteWriteRouter(sync, FakeUserProfileRepository())
    private val stationId = { STATION }

    private val events: List<String>
        get() = sync.calls.map { call ->
            when (call.name) {
                "uploadSymptomMark" -> "mark ${(call.args[1] as SymptomMark).id} null"
                "deleteSymptomMarkRemoteAwait" -> "mark null ${call.args[1]}"
                else -> call.name
            }
        }
    private val targets: List<Any?> get() = sync.calls.map { it.args.firstOrNull() }
    private val clock = TestClock("2026-06-15T08:00:00Z")

    private fun change(
        change: Change,
        note: String = "",
        targetUid: String? = null,
        marks: IDayMarkRepository = dayMarks,
    ) = runBlocking { ToggleDayMarkUseCase(marks, router, DayWriteLocks(), clock)(change, DAY, note, targetUid, stationId) }

    @Test
    fun `a toggle waits for another writer holding the same day's lock`() = runTest {
        val locks = DayWriteLocks()
        val release = CompletableDeferred<Unit>()
        launch { locks.withDayLock(DAY, null) { release.await() } }
        runCurrent()

        val toggle = launch { ToggleDayMarkUseCase(dayMarks, router, locks, clock)(Change.Toggle, DAY, "", null, stationId) }
        runCurrent()
        assertTrue("held back", toggle.isActive && dayMarks.getSymptomMarkForDate(DAY, null) == null)

        release.complete(Unit)
        runCurrent()
        assertTrue(toggle.isCompleted)
        assertTrue(dayMarks.getSymptomMarkForDate(DAY, null) != null)
    }

    @Test
    fun `a toggle marks the day and a second toggle keeps its note on a note-only record`() {
        change(Change.Toggle, note = "itchy")

        val mark = dayMarks.symptomMarks.single()
        assertEquals(DAY to "itchy", mark.date to mark.notes)
        assertEquals(STATION, mark.stationId)
        assertEquals(clock.nowMillis(), mark.createdAt)

        change(Change.Toggle)

        assertEquals(listOf(mark.copy(marked = false)), dayMarks.symptomMarks)
        assertEquals(listOf("mark ${mark.id} null", "mark ${mark.id} null"), events)
    }

    @Test
    fun `a toggle removes a mark without a note and its record`() {
        change(Change.Toggle)
        val mark = dayMarks.symptomMarks.single()

        change(Change.Toggle)

        assertTrue(dayMarks.symptomMarks.isEmpty())
        assertEquals(listOf("mark ${mark.id} null", "mark null ${mark.id}"), events)
    }

    @Test
    fun `a toggle on a note-only day marks it again with its note`() {
        val noteOnly = SymptomMark(id = 3L, date = DAY, notes = "old", marked = false)
        runBlocking { dayMarks.insertSymptomMark(noteOnly) }

        change(Change.Toggle)

        assertEquals(listOf(noteOnly.copy(marked = true)), dayMarks.symptomMarks)
        assertEquals(listOf("mark 3 null"), events)
    }

    @Test
    fun `mark on a note-only day marks it again and folds the new note in`() {
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 3L, date = DAY, notes = "old", marked = false)) }

        change(Change.Mark, note = "new")

        assertEquals(true to "old\nnew", dayMarks.symptomMarks.single().let { it.marked to it.notes })
    }

    @Test
    fun `each write goes to the person the change was made for`() {
        change(Change.Toggle, targetUid = "child")
        change(Change.Mark, note = "n", targetUid = "child")

        assertEquals(listOf<Any?>("child", "child"), targets)
    }

    @Test
    fun `a target person's mark is stored and looked up under their uid`() {
        change(Change.Toggle, targetUid = "child")

        assertEquals("child", dayMarks.symptomMarks.single().targetUid)
        runBlocking { assertNull(dayMarks.getSymptomMarkForDate(DAY, null)) }
    }

    @Test
    fun `mark never removes and folds the note into a mark that exists`() {
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 3L, date = DAY, notes = "old")) }

        change(Change.Mark, note = "new")
        change(Change.Mark)

        assertEquals("old\nnew", dayMarks.symptomMarks.single().notes)
        assertEquals(listOf("mark 3 null"), events)
    }

    @Test
    fun `mark on an unmarked day creates the mark`() {
        change(Change.Mark, note = "n")
        assertEquals("n", dayMarks.symptomMarks.single().notes)
    }

    @Test
    fun `when the one-mark guard aborts the insert, the day stays marked by the other write and nothing is reported`() {
        val racing = object : IDayMarkRepository by dayMarks {
            override suspend fun insertSymptomMark(mark: SymptomMark): Long = throw abort("abort: ${DayRecordConstraints.ONE_SELF_MARK_PER_DATE}")
        }

        change(Change.Toggle, marks = racing)

        assertTrue(events.isEmpty())
    }

    @Test
    fun `any other insert failure propagates`() {
        val failure = abort("FOREIGN KEY constraint failed")
        val failingMarks = object : IDayMarkRepository by dayMarks {
            override suspend fun insertSymptomMark(mark: SymptomMark): Long = throw failure
        }

        assertSame(failure, failureOf { change(Change.Toggle, marks = failingMarks) })
    }

    private fun failureOf(block: () -> Unit): Throwable? =
        try {
            block()
            fail("expected the change to throw")
            null
        } catch (e: RuntimeException) {
            e
        }

    private fun abort(message: String) = RuntimeException(message)

    private companion object {
        const val DAY = "2026-05-04"
        const val STATION = 42
    }
}
