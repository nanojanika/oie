package ee.nano.domain.usecase

import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.diaryEntriesDeleted
import ee.nano.testsupport.diaryEntriesUploaded
import ee.nano.testsupport.quickMarksCorrected
import ee.nano.testsupport.quickMarksDeleted
import ee.nano.testsupport.quickMarksUploaded
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.remoteWriteRouter
import ee.nano.testsupport.symptomMarksToggled
import ee.nano.testsupport.targetsOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DayWriteUseCasesTest {

    private val dayMarks = FakeDayMarkRepository()
    private val entries = FakeDiaryEntryRepository(dayMarks = dayMarks)
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val router = remoteWriteRouter(sync, FakeUserProfileRepository())
    private val locks = DayWriteLocks()
    private val clock = TestClock("2026-06-15T08:00:00Z")

    private fun assertAborts(block: suspend () -> Unit) = runBlocking {
        try {
            block()
            fail("the write's abort must reach the caller")
        } catch (e: IllegalStateException) {
            assertEquals("abort", e.message)
        }
    }

    @Test
    fun `a new quick mark is minted an id, stored for the person and uploaded under it`() {
        val stored = runBlocking { ChangeQuickMarkUseCase(dayMarks, router, clock).add(DAY, TimeSlot.HOURLY, 9, "🤧", targetUid = null, stationId = 4) }

        assertNotEquals(0L, stored.id)
        assertEquals(listOf(stored), dayMarks.quickMarks)
        assertEquals(QuickMark(id = stored.id, date = DAY, timeSlot = TimeSlot.HOURLY, hour = 9, icon = "🤧", stationId = 4, createdAt = clock.nowMillis()), stored)
        assertEquals(listOf(stored), sync.quickMarksUploaded)
        assertEquals(listOf("me"), sync.targetsOf("uploadQuickMark"))
    }

    @Test
    fun `a corrected quick mark is sent as a correction, and one deleted meanwhile is not sent`() {
        val mark = QuickMark(id = 7L, date = DAY, icon = "🤧")
        val marks = FakeDayMarkRepository(quickMarks = listOf(mark))
        val useCase = ChangeQuickMarkUseCase(marks, router, clock)

        val applied = runBlocking { useCase.correct(mark.copy(icon = "😷"), null) }
        val gone = runBlocking { useCase.correct(QuickMark(id = 8L, date = DAY, icon = "😷"), null) }

        assertTrue(applied)
        assertFalse(gone)
        assertEquals(listOf(mark.copy(icon = "😷")), marks.quickMarks)
        assertEquals(listOf(mark.copy(icon = "😷")), sync.quickMarksCorrected)
        assertTrue(sync.quickMarksUploaded.isEmpty())
    }

    @Test
    fun `a deleted quick mark leaves remotely, also when only its synced copy was known`() {
        val mark = QuickMark(id = 7L, date = DAY, icon = "🤧")
        val marks = FakeDayMarkRepository(quickMarks = listOf(mark))
        val useCase = ChangeQuickMarkUseCase(marks, router, clock)

        runBlocking {
            useCase.delete(mark, null)
            useCase.delete(QuickMark(id = 99L, date = DAY, icon = "😷"), null)
        }

        assertTrue(marks.quickMarks.isEmpty())
        assertEquals(listOf(7L, 99L), sync.quickMarksDeleted)
    }

    @Test
    fun `a quick mark insert that aborts uploads nothing`() {
        val failing = object : IDayMarkRepository by dayMarks {
            override suspend fun insertQuickMark(mark: QuickMark): Long = throw IllegalStateException("abort")
        }

        assertAborts { ChangeQuickMarkUseCase(failing, router, clock).add(DAY, TimeSlot.FULL_DAY, null, "🤧", null, 1) }

        assertTrue(sync.calls.isEmpty())
    }

    private fun editDayMark(diaryEntries: IDiaryEntryRepository = entries, marks: IDayMarkRepository = dayMarks) =
        EditDayMarkUseCase(diaryEntries, marks, router, locks)

    @Test
    fun `a plain mark's note and station are corrected and uploaded`() {
        val mark = runBlocking { SymptomMark(id = 5L, date = DAY, notes = "vana", stationId = 1).also { dayMarks.insertSymptomMark(it) } }

        val applied = runBlocking { editDayMark().updateNote(DAY, "uus", 3, recordId = 5L, fromDiaryEntry = false, targetUid = null) { fail(); emptySet() } }

        assertTrue(applied)
        assertEquals(listOf(mark.copy(notes = "uus", stationId = 3)), dayMarks.symptomMarks)
        assertEquals(listOf(mark.copy(notes = "uus", stationId = 3) to null), sync.symptomMarksToggled)
    }

    @Test
    fun `a diary entry day mark's note and station are corrected and uploaded with its rows`() {
        val entryId = runBlocking { entries.insertEntryWithRows(DiaryEntry(id = 11L, date = DAY, notes = "vana"), listOf(DiarySymptom(11L, 2L, null)), emptyList()) }

        val applied = runBlocking { editDayMark().updateNote(DAY, "uus", 3, recordId = null, fromDiaryEntry = null, targetUid = null) { setOf(2L) } }

        assertTrue(applied)
        val updated = entries.entries.single()
        assertEquals(entryId, updated.id)
        assertEquals("uus" to 3, updated.notes to updated.stationId)
        assertEquals(listOf(Triple(updated, listOf(DiarySymptom(11L, 2L, null)), emptyList<AllergenEntry>())), sync.diaryEntriesUploaded)
    }

    @Test
    fun `a note edit of a record gone meanwhile writes and sends nothing`() {
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 6L, date = DAY)) }

        val wrongId = runBlocking { editDayMark().updateNote(DAY, "uus", 3, recordId = 5L, fromDiaryEntry = false, targetUid = null) { emptySet() } }
        val noEntry = runBlocking { editDayMark().updateNote(DAY, "uus", 3, recordId = 5L, fromDiaryEntry = true, targetUid = null) { emptySet() } }

        assertFalse(wrongId)
        assertFalse(noEntry)
        assertEquals("", dayMarks.symptomMarks.single().notes)
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a note edit whose write aborts sends nothing`() {
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 5L, date = DAY)) }
        val failing = object : IDayMarkRepository by dayMarks {
            override suspend fun updateSymptomMark(mark: SymptomMark) = throw IllegalStateException("abort")
        }

        assertAborts { editDayMark(marks = failing).updateNote(DAY, "uus", 3, 5L, false, null) { emptySet() } }

        assertTrue(sync.calls.isEmpty())
        assertEquals(0, locks.heldDays)
    }

    @Test
    fun `the plain-mark delete removes only that mark, here and remotely`() {
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 5L, date = DAY)) }

        runBlocking {
            editDayMark().removePlainMark(DAY, markId = 6L, targetUid = null)
            assertEquals(1, dayMarks.symptomMarks.size)
            editDayMark().removePlainMark(DAY, markId = 5L, targetUid = null)
        }

        assertTrue(dayMarks.symptomMarks.isEmpty())
        assertEquals(listOf(null to 5L), sync.symptomMarksToggled)
    }

    @Test
    fun `the note edit and the plain-mark delete wait for the day's lock`() = runTest {
        dayMarks.insertSymptomMark(SymptomMark(id = 5L, date = DAY))
        val release = CompletableDeferred<Unit>()
        launch { locks.withDayLock(DAY, null) { release.await() } }
        runCurrent()

        val edit = launch { editDayMark().updateNote(DAY, "uus", 3, 5L, false, null) { emptySet() } }
        runCurrent()
        assertEquals("", dayMarks.symptomMarks.single().notes)

        release.complete(Unit)
        edit.join()
        assertEquals("uus", dayMarks.symptomMarks.single().notes)

        val releaseAgain = CompletableDeferred<Unit>()
        launch { locks.withDayLock(DAY, null) { releaseAgain.await() } }
        runCurrent()
        val delete = launch { editDayMark().removePlainMark(DAY, 5L, null) }
        runCurrent()
        assertEquals(1, dayMarks.symptomMarks.size)

        releaseAgain.complete(Unit)
        delete.join()
        assertTrue(dayMarks.symptomMarks.isEmpty())
        assertEquals(0, locks.heldDays)
    }

    @Test
    fun `a deleted diary entry goes with its rows and leaves remotely`() {
        val entry = DiaryEntry(id = 11L, date = DAY)
        runBlocking { entries.insertEntryWithRows(entry, listOf(DiarySymptom(11L, 2L, null)), emptyList()) }

        runBlocking { DeleteDiaryEntryUseCase(entries, router)(entry, targetUid = null) }

        assertTrue(entries.entries.isEmpty())
        assertTrue(runBlocking { entries.getDiarySymptomsForEntry(11L) }.isEmpty())
        assertEquals(listOf(11L), sync.diaryEntriesDeleted)
    }

    @Test
    fun `a diary entry delete that aborts deletes nothing remotely`() {
        val failing = object : IDiaryEntryRepository by entries {
            override suspend fun deleteEntry(entry: DiaryEntry) = throw IllegalStateException("abort")
        }

        assertAborts { DeleteDiaryEntryUseCase(failing, router)(DiaryEntry(id = 11L, date = DAY), null) }

        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `the catalog edits write the catalog`() {
        val catalog = FakeSymptomCatalogRepository()
        val useCase = EditSymptomCatalogUseCase(catalog)

        runBlocking {
            useCase.addCustomSymptom("Köha", "😷")
            useCase.addCustomIcon("🌼")
        }
        val added = catalog.symptoms.single()
        assertEquals(SymptomRecord(id = added.id, nameEt = "Köha", icon = "😷", isCustom = true), added)
        assertEquals(listOf("🌼"), catalog.icons.map { it.icon })

        runBlocking { useCase.update(added.copy(nameEt = "Kuiv köha")) }
        assertEquals("Kuiv köha", catalog.symptoms.single().nameEt)

        runBlocking { useCase.delete(catalog.symptoms.single()) }
        assertTrue(catalog.symptoms.isEmpty())
    }

    private companion object {
        const val DAY = "2026-06-10"
    }
}
