package ee.nano.domain.usecase

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithRows
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.usecase.ToggleDayMarkUseCase.Change
import ee.nano.domain.usecase.ToggleDayMarkUseCase.Stored
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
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

class ToggleDayMarkUseCaseTest {

    private val dayMarks = FakeDayMarkRepository()
    private val entries = FakeDiaryEntryRepository(dayMarks = dayMarks)

    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val router = remoteWriteRouter(sync, FakeUserProfileRepository())
    private val stationId = { STATION }

    private val events: List<String>
        get() = sync.calls.map { call ->
            when (call.name) {
                "uploadDiaryEntryFull" -> "saved ${(call.args[1] as DiaryEntry).id} ${(call.args[2] as List<*>).map { (it as DiarySymptom).symptomId }} ${(call.args[3] as List<*>).size}"
                "deleteDiaryEntryRemoteAwait" -> "deleted ${call.args[1]}"
                "uploadSymptomMark" -> "mark ${(call.args[1] as SymptomMark).id} null"
                "deleteSymptomMarkRemoteAwait" -> "mark null ${call.args[1]}"
                else -> call.name
            }
        }
    private val targets: List<Any?> get() = sync.calls.map { it.args.firstOrNull() }
    private val clock = TestClock("2026-06-15T08:00:00Z")

    private fun change(
        change: Change,
        monitored: Set<Long>,
        note: String = "",
        targetUid: String? = null,
        diaryEntries: IDiaryEntryRepository = entries,
        marks: IDayMarkRepository = dayMarks,
    ): Stored = runBlocking { ToggleDayMarkUseCase(diaryEntries, marks, router, DayWriteLocks(), clock)(change, DAY, note, targetUid, { monitored }, stationId) }

    @Test
    fun `a toggle waits for another writer holding the same day's lock`() = runTest {
        val locks = DayWriteLocks()
        val release = CompletableDeferred<Unit>()
        launch { locks.withDayLock(DAY, null) { release.await() } }
        runCurrent()

        val toggle = launch { ToggleDayMarkUseCase(entries, dayMarks, router, locks, clock)(Change.Toggle, DAY, "", null, { emptySet() }, stationId) }
        runCurrent()
        assertTrue("held back", toggle.isActive && dayMarks.getSymptomMarkForDate(DAY, null) == null)

        release.complete(Unit)
        runCurrent()
        assertTrue(toggle.isCompleted)
        assertTrue(dayMarks.getSymptomMarkForDate(DAY, null) != null)
    }

    @Test
    fun `only a specific symptom is a primary monitored symptom, any mark is not`() {
        assertNull(ToggleDayMarkUseCase.primaryMonitoredSymptomId(emptySet()))
        assertNull(ToggleDayMarkUseCase.primaryMonitoredSymptomId(setOf(ANY_MARK)))
        assertEquals(8L, ToggleDayMarkUseCase.primaryMonitoredSymptomId(setOf(ANY_MARK, 8L)))
    }

    @Test
    fun `under any-mark monitoring a toggle marks and un-marks the day with a plain day mark`() {
        assertEquals(Stored.SYMPTOM_MARK, change(Change.Toggle, setOf(ANY_MARK), note = "itchy"))

        val mark = dayMarks.symptomMarks.single()
        assertEquals(DAY to "itchy", mark.date to mark.notes)
        assertEquals(STATION, mark.stationId)
        assertTrue(entries.entries.isEmpty())

        assertEquals(Stored.SYMPTOM_MARK, change(Change.Toggle, setOf(ANY_MARK)))

        assertTrue(dayMarks.symptomMarks.isEmpty())
        assertEquals(listOf("mark ${mark.id} null", "mark null ${mark.id}"), events)
    }

    @Test
    fun `each write goes to the person the change was made for`() {
        change(Change.Toggle, setOf(ANY_MARK), targetUid = "child")
        change(Change.Toggle, setOf(8L), targetUid = "child")

        assertEquals(listOf<Any?>("child", "child"), targets)
    }

    @Test
    fun `with a monitored symptom a toggle creates the day's entry with that symptom, then removes the empty entry`() {
        assertEquals(Stored.DIARY_ENTRY, change(Change.Toggle, setOf(8L)))

        val entry = entries.entries.single()
        assertEquals(DiaryEntry(id = entry.id, date = DAY, overallSeverity = 7, stationId = STATION, createdAt = clock.nowMillis()), entry)
        runBlocking { assertEquals(listOf(DiarySymptom(entry.id, 8L, null)), entries.getDiarySymptomsForEntry(entry.id)) }
        assertTrue(dayMarks.symptomMarks.isEmpty())

        assertEquals(Stored.DIARY_ENTRY, change(Change.Toggle, setOf(8L)))

        assertTrue(entries.entries.isEmpty())
        assertEquals(listOf("saved ${entry.id} [8] 0", "deleted ${entry.id}"), events)
    }

    @Test
    fun `toggling the monitored symptom off keeps an entry that still holds other content`() {
        runBlocking {
            entries.insertEntry(DiaryEntry(id = 5L, date = DAY))
            entries.insertDiarySymptom(DiarySymptom(5L, 8L))
            entries.insertAllergen(AllergenEntry(diaryEntryId = 5L, name = "Kass", category = AllergenCategory.ANIMAL))
        }

        change(Change.Toggle, setOf(8L))

        assertEquals(listOf(5L), entries.entries.map { it.id })
        assertEquals(listOf("saved 5 [] 1"), events)
    }

    @Test
    fun `toggling on adds the monitored symptom to an existing entry`() {
        runBlocking {
            entries.insertEntry(DiaryEntry(id = 5L, date = DAY))
            entries.insertDiarySymptom(DiarySymptom(5L, 2L, 3))
        }

        change(Change.Toggle, setOf(8L))

        runBlocking { assertEquals(setOf(DiarySymptom(5L, 2L, 3), DiarySymptom(5L, 8L, null)), entries.getDiarySymptomsForEntry(5L).toSet()) }
        assertEquals(listOf("saved 5 [2, 8] 0"), events)
    }

    @Test
    fun `a target person's mark is stored and looked up under their uid`() {
        change(Change.Toggle, setOf(8L), targetUid = "child")
        change(Change.Toggle, emptySet(), targetUid = "child")

        assertEquals("child", entries.entries.single().targetUid)
        assertEquals("child", dayMarks.symptomMarks.single().targetUid)
        runBlocking {
            assertTrue(entries.getEntriesForDate(DAY, null).isEmpty())
            assertNull(dayMarks.getSymptomMarkForDate(DAY, null))
        }
    }

    @Test
    fun `mark never removes and folds the note into a mark or entry that exists`() {
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 3L, date = DAY, notes = "old")) }

        assertEquals(Stored.SYMPTOM_MARK, change(Change.Mark, emptySet(), note = "new"))
        assertEquals(Stored.SYMPTOM_MARK, change(Change.Mark, emptySet()))

        assertEquals("old\nnew", dayMarks.symptomMarks.single().notes)

        runBlocking {
            entries.insertEntry(DiaryEntry(id = 5L, date = DAY, notes = "seen"))
            entries.insertDiarySymptom(DiarySymptom(5L, 8L))
        }
        assertEquals(Stored.DIARY_ENTRY, change(Change.Mark, setOf(8L), note = "again"))
        assertEquals(Stored.DIARY_ENTRY, change(Change.Mark, setOf(8L)))

        assertEquals("seen\nagain", entries.entries.single().notes)
        runBlocking { assertEquals(listOf(DiarySymptom(5L, 8L)), entries.getDiarySymptomsForEntry(5L)) }
        assertEquals(listOf("mark 3 null", "saved 5 [8] 0"), events)
    }

    @Test
    fun `mark on an unmarked day creates the mark or the entry`() {
        change(Change.Mark, emptySet(), note = "n")
        assertEquals("n", dayMarks.symptomMarks.single().notes)

        change(Change.Mark, setOf(8L))
        runBlocking { assertEquals(listOf(8L), entries.getDiarySymptomsForEntry(entries.entries.single().id).map { it.symptomId }) }
    }

    @Test
    fun `removing a day mark from an entry drops only the monitored symptoms and reads monitoring after the lookup`() {
        runBlocking {
            entries.insertEntry(DiaryEntry(id = 5L, date = DAY))
            entries.insertDiarySymptom(DiarySymptom(5L, 8L))
            entries.insertDiarySymptom(DiarySymptom(5L, 9L))
            entries.insertDiarySymptom(DiarySymptom(5L, 2L))
        }
        val reads = mutableListOf<String>()
        val lookups = object : IDiaryEntryRepository by entries {
            override suspend fun getEntryWithRowsForDate(date: String, targetUid: String?): DiaryEntryWithRows? =
                entries.getEntryWithRowsForDate(date, targetUid).also { reads += "entry lookup" }
        }

        val stored = runBlocking {
            ToggleDayMarkUseCase(lookups, dayMarks, router, DayWriteLocks(), clock)(Change.RemoveFromEntry(5L), DAY, "", null, { reads += "monitoring"; setOf(ANY_MARK, 8L, 9L) }, stationId)
        }

        assertEquals(Stored.DIARY_ENTRY, stored)
        assertEquals(listOf("entry lookup", "monitoring"), reads)
        runBlocking { assertEquals(listOf(DiarySymptom(5L, 2L)), entries.getDiarySymptomsForEntry(5L)) }
        assertEquals(listOf("saved 5 [9, 2] 0", "saved 5 [2] 0"), events)
    }

    @Test
    fun `removing from an entry that is gone changes nothing`() {
        assertEquals(Stored.DIARY_ENTRY, change(Change.RemoveFromEntry(5L), setOf(8L)))
        assertTrue(events.isEmpty())
    }

    @Test
    fun `when the one-mark guard aborts the insert, the day stays marked by the other write and nothing is reported`() {
        val racing = object : IDayMarkRepository by dayMarks {
            override suspend fun insertSymptomMark(mark: SymptomMark): Long = throw abort("abort: ${DayRecordConstraints.ONE_SELF_MARK_PER_DATE}")
        }

        assertEquals(Stored.SYMPTOM_MARK, change(Change.Toggle, emptySet(), marks = racing))

        assertTrue(events.isEmpty())
    }

    @Test
    fun `when the one-entry guard aborts the insert, the entry written meanwhile takes the symptom`() {
        var lookups = 0
        val racing = object : IDiaryEntryRepository by entries {
            override suspend fun getEntryWithRowsForDate(date: String, targetUid: String?): DiaryEntryWithRows? =
                if (lookups++ == 0) null else entries.getEntryWithRowsForDate(date, targetUid)

            override suspend fun insertEntryWithRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>): Long {
                entries.insertEntry(DiaryEntry(id = 5L, date = DAY, notes = "other"))
                throw abort(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)
            }
        }

        change(Change.Toggle, setOf(8L), diaryEntries = racing)

        runBlocking { assertEquals(listOf(DiarySymptom(5L, 8L)), entries.getDiarySymptomsForEntry(5L)) }
        assertEquals(listOf("saved 5 [8] 0"), events)
    }

    @Test
    fun `when the one-entry guard aborts a mark's insert, the entry written meanwhile takes the symptom and the note`() {
        var lookups = 0
        val racing = object : IDiaryEntryRepository by entries {
            override suspend fun getEntryWithRowsForDate(date: String, targetUid: String?): DiaryEntryWithRows? =
                if (lookups++ == 0) null else entries.getEntryWithRowsForDate(date, targetUid)

            override suspend fun insertEntryWithRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>): Long {
                entries.insertEntry(DiaryEntry(id = 5L, date = DAY, notes = "other"))
                throw abort(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)
            }
        }

        change(Change.Mark, setOf(8L), note = "mine", diaryEntries = racing)

        runBlocking {
            assertEquals(listOf(DiarySymptom(5L, 8L)), entries.getDiarySymptomsForEntry(5L))
            assertEquals("other\nmine", entries.getEntryById(5L)?.notes)
        }
        assertEquals(listOf("saved 5 [8] 0"), events)
    }

    @Test
    fun `any other insert failure propagates`() {
        val failure = abort("FOREIGN KEY constraint failed")
        val failingMarks = object : IDayMarkRepository by dayMarks {
            override suspend fun insertSymptomMark(mark: SymptomMark): Long = throw failure
        }
        val failingEntries = object : IDiaryEntryRepository by entries {
            override suspend fun insertEntryWithRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>): Long = throw failure
        }

        assertSame(failure, failureOf { change(Change.Toggle, emptySet(), marks = failingMarks) })
        assertSame(failure, failureOf { change(Change.Toggle, setOf(8L), diaryEntries = failingEntries) })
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
        const val ANY_MARK = -1L
    }
}
