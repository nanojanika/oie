package ee.nano.domain.usecase

import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SyncState
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.diaryEntriesDeleted
import ee.nano.testsupport.quickMarksCorrected
import ee.nano.testsupport.quickMarksDeleted
import ee.nano.testsupport.quickMarksUploaded
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.remoteCleanupFlusher
import ee.nano.testsupport.remoteWriteRouter
import ee.nano.testsupport.symptomMarksToggled
import ee.nano.testsupport.targetsOf
import ee.nano.testsupport.virtualTimeAppScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi

@OptIn(ExperimentalCoroutinesApi::class)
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

    private fun editDayMark(marks: IDayMarkRepository = dayMarks) = EditDayMarkUseCase(marks, router, locks, clock)

    @Test
    fun `a mark's note and station are corrected and uploaded`() {
        val mark = runBlocking { SymptomMark(id = 5L, date = DAY, notes = "vana", stationId = 1).also { dayMarks.insertSymptomMark(it) } }

        val applied = runBlocking { editDayMark().updateNote(DAY, "uus", 3, recordId = 5L, targetUid = null) }

        assertTrue(applied)
        assertEquals(listOf(mark.copy(notes = "uus", stationId = 3)), dayMarks.symptomMarks)
        assertEquals(listOf(mark.copy(notes = "uus", stationId = 3) to null), sync.symptomMarksToggled)
    }

    @Test
    fun `removing a mark from the note keeps the note as a note-only record`() {
        val mark = runBlocking { SymptomMark(id = 5L, date = DAY, notes = "köhib", stationId = 1).also { dayMarks.insertSymptomMark(it) } }

        val applied = runBlocking { editDayMark().updateNote(DAY, "köhib", 1, recordId = 5L, targetUid = null, marked = false) }

        assertTrue(applied)
        assertEquals(listOf(mark.copy(marked = false)), dayMarks.symptomMarks)
        assertEquals(listOf(mark.copy(marked = false) to null), sync.symptomMarksToggled)
    }

    @Test
    fun `a note edit without a marked value keeps the record's own`() {
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 5L, date = DAY, notes = "a", marked = false)) }

        runBlocking { editDayMark().updateNote(DAY, "b", 1, recordId = 5L, targetUid = null) }

        assertEquals(false to "b", dayMarks.symptomMarks.single().let { it.marked to it.notes })
    }

    @Test
    fun `a note-only record whose note is emptied is deleted here and remotely`() {
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 5L, date = DAY, notes = "a", marked = false)) }

        val applied = runBlocking { editDayMark().updateNote(DAY, " ", 1, recordId = 5L, targetUid = null) }

        assertTrue(applied)
        assertTrue(dayMarks.symptomMarks.isEmpty())
        assertEquals(listOf(null to 5L), sync.symptomMarksToggled)
    }

    @Test
    fun `a note edit of a record gone meanwhile writes and sends nothing`() {
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 6L, date = DAY)) }

        val wrongId = runBlocking { editDayMark().updateNote(DAY, "uus", 3, recordId = 5L, targetUid = null) }

        assertFalse(wrongId)
        assertEquals("", dayMarks.symptomMarks.single().notes)
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a note edit whose write aborts sends nothing`() {
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 5L, date = DAY)) }
        val failing = object : IDayMarkRepository by dayMarks {
            override suspend fun updateSymptomMark(mark: SymptomMark) = throw IllegalStateException("abort")
        }

        assertAborts { editDayMark(marks = failing).updateNote(DAY, "uus", 3, 5L, null) }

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

        val edit = launch { editDayMark().updateNote(DAY, "uus", 3, 5L, null) }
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

    private val cleanups = FakePendingCleanupRepository()
    private val profiles = FakeUserProfileRepository()
    private val tombstoningRouter = remoteWriteRouter(
        sync, profiles,
        remoteDeletes = remoteCleanupFlusher(sync, profiles, pendingCleanups = cleanups, scope = virtualTimeAppScope(), clock = clock::nowMillis).remoteDeletes
    )
    private val removedMark = SymptomMark(id = 5L, date = DAY, createdAt = 111L, stationId = 3)

    private fun restoring(marks: IDayMarkRepository = dayMarks) = EditDayMarkUseCase(marks, tombstoningRouter, locks, clock)

    private fun removeByTap(targetUid: String? = null): SymptomMark = runBlocking {
        dayMarks.insertSymptomMark(removedMark.copy(targetUid = targetUid))
        val removed = ToggleDayMarkUseCase(dayMarks, tombstoningRouter, locks, clock)(ToggleDayMarkUseCase.Change.Toggle, DAY, "", targetUid) { 1 }
        assertTrue(dayMarks.symptomMarks.isEmpty())
        clock.now = clock.now + 60.seconds
        requireNotNull(removed)
    }

    private fun removeByTapAndRestore(targetUid: String? = null): Boolean =
        removeByTap(targetUid).let { runBlocking { restoring().restoreMark(it, targetUid) } }

    @Test
    fun `a removed mark comes back with its id, city and time, as the same remote document, stamped now`() {
        assertTrue(removeByTapAndRestore())

        val restored = dayMarks.symptomMarks.single()
        assertEquals(Triple(5L, 3, 111L), Triple(restored.id, restored.stationId, restored.createdAt))
        assertEquals(removedMark.copy(syncState = restored.syncState, updatedAt = restored.updatedAt), restored)
        assertEquals("a new write", SyncState.PENDING to clock.nowMillis(), restored.syncState to restored.updatedAt)
        assertEquals(listOf(null to 5L, restored to null), sync.symptomMarksToggled)
    }

    @Test
    fun `the restored document is newer than the delete, so a re-queued tombstone of it does not win`() {
        sync.currentUid.value = null
        val removed = removeByTap()
        val deletedAt = cleanups.cleanups.single().survivorId
        sync.currentUid.value = "me"

        assertTrue(runBlocking { restoring().restoreMark(removed, null) })

        val uploaded = sync.symptomMarksToggled.single().first
        assertTrue("restored at ${uploaded?.updatedAt}, deleted at $deletedAt", requireNotNull(uploaded).updatedAt > deletedAt)
    }

    @Test
    fun `a restore while signed out drops the delete's tombstone, so the mark is not deleted later`() {
        sync.currentUid.value = null

        assertTrue(removeByTapAndRestore())

        assertEquals(1, dayMarks.symptomMarks.size)
        assertTrue("the queued delete is forgotten: ${cleanups.cleanups}", cleanups.cleanups.isEmpty())
        assertTrue("nothing goes out signed out", sync.calls.none { it.name == "deleteSymptomMarkRemoteAwait" })
    }

    @Test
    fun `the tombstone is gone before the row is written`() {
        sync.currentUid.value = null
        val removed = removeByTap()
        val tombstonesAtInsert = mutableListOf<Int>()
        val watching = object : IDayMarkRepository by dayMarks {
            override suspend fun insertSymptomMark(mark: SymptomMark): Long {
                tombstonesAtInsert += cleanups.cleanups.size
                return dayMarks.insertSymptomMark(mark)
            }
        }

        assertTrue(runBlocking { restoring(watching).restoreMark(removed, null) })

        assertEquals(listOf(0), tombstonesAtInsert)
    }

    @Test
    fun `a target person's local mark is restored for that person`() {
        assertTrue(removeByTapAndRestore(targetUid = "dep"))

        assertEquals("dep", dayMarks.symptomMarks.single().targetUid)
        assertEquals(listOf("dep"), sync.targetsOf("uploadSymptomMark"))
        assertTrue("the person's tombstone is forgotten", cleanups.cleanups.isEmpty())
    }

    @Test
    fun `a day marked again since the removal keeps its new mark and restores nothing`() {
        val newer = SymptomMark(id = 9L, date = DAY, notes = "uus")
        runBlocking { dayMarks.insertSymptomMark(newer) }

        val applied = runBlocking { restoring().restoreMark(removedMark, null) }

        assertFalse(applied)
        assertEquals(listOf(9L), dayMarks.symptomMarks.map { it.id })
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a restore that loses the one-mark race queues the delete again and uploads nothing`() {
        val racing = object : IDayMarkRepository by dayMarks {
            override suspend fun insertSymptomMark(mark: SymptomMark): Long =
                throw RuntimeException("abort: ${DayRecordConstraints.ONE_SELF_MARK_PER_DATE}")
        }

        assertFalse(runBlocking { restoring(racing).restoreMark(removedMark, null) })
        assertEquals(listOf(null to 5L), sync.symptomMarksToggled)
    }

    @Test
    fun `any other failure of the restored row queues the delete again and propagates`() {
        val failing = object : IDayMarkRepository by dayMarks {
            override suspend fun insertSymptomMark(mark: SymptomMark): Long = throw IllegalStateException("abort")
        }

        assertAborts { restoring(failing).restoreMark(removedMark, null) }
        assertEquals(listOf(null to 5L), sync.symptomMarksToggled)
        assertEquals(0, locks.heldDays)
    }

    private fun restoreRemote(home: RemoteWriteRouter.MarkHome, person: String?) =
        runBlocking { restoring().restoreRemoteMark(home, removedMark, person) }

    @Test
    fun `a child's and a dependent's removed mark go back as the same document, stamped now`() {
        sync.linkedChildren.value = listOf(LinkedChild(uid = "kid", nickname = "Jaan", avatar = "🦊", colorIndex = 0))

        assertTrue(restoreRemote(RemoteWriteRouter.MarkHome.CHILD, "kid"))
        assertTrue(restoreRemote(RemoteWriteRouter.MarkHome.DEPENDENT, "dep"))

        val stamped = removedMark.copy(updatedAt = clock.nowMillis())
        assertEquals(listOf(stamped to null), sync.symptomMarksToggled)
        assertEquals(listOf("kid"), sync.targetsOf("uploadSymptomMark"))
        assertEquals(stamped, sync.calls.single { it.name == "uploadDependentSymptomMark" }.args[2])
    }

    @Test
    fun `the undo of a removal after a tap added another mark restores nothing, leaving one mark`() {
        sync.linkedChildren.value = listOf(LinkedChild(uid = "kid", nickname = "Jaan", avatar = "🦊", colorIndex = 0))
        sync.childrenSymptomMarks.value = mapOf("kid" to listOf(removedMark))
        val removed = requireNotNull(tombstoningRouter.toggleChildSymptomMark("kid", DAY))
        sync.childrenSymptomMarks.value = emptyMap()
        assertEquals(null, tombstoningRouter.toggleChildSymptomMark("kid", DAY))

        assertFalse(runBlocking { restoring().restoreRemoteMark(RemoteWriteRouter.MarkHome.CHILD, removed, "kid") })

        assertEquals("only the tap's new mark went up", 1, sync.targetsOf("uploadSymptomMark").size)
        assertNotEquals(removed.id, (sync.calls.single { it.name == "uploadSymptomMark" }.args[1] as SymptomMark).id)
    }

    @Test
    fun `a tap on a child's mark with a note keeps the note and a second tap marks the day again`() {
        sync.linkedChildren.value = listOf(LinkedChild(uid = "kid", nickname = "Jaan", avatar = "🦊", colorIndex = 0))
        val noted = SymptomMark(id = 8L, date = DAY, notes = "köhib")
        sync.childrenSymptomMarks.value = mapOf("kid" to listOf(noted))

        assertEquals("nothing to undo", null, tombstoningRouter.toggleChildSymptomMark("kid", DAY))
        val kept = sync.calls.last { it.name == "uploadSymptomMark" }.args[1] as SymptomMark
        assertEquals(noted.copy(marked = false), kept)
        assertTrue(sync.calls.none { it.name == "deleteSymptomMarkRemoteAwait" })

        sync.childrenSymptomMarks.value = mapOf("kid" to listOf(kept))
        assertEquals(null, tombstoningRouter.toggleChildSymptomMark("kid", DAY))
        assertEquals(noted, sync.calls.last { it.name == "uploadSymptomMark" }.args[1] as SymptomMark)
    }

    @Test
    fun `a mark replaced elsewhere and then removed here is restored, not blocked by the mark added before`() {
        sync.linkedChildren.value = listOf(LinkedChild(uid = "kid", nickname = "Jaan", avatar = "🦊", colorIndex = 0))
        assertEquals("the parent adds A", null, tombstoningRouter.toggleChildSymptomMark("kid", DAY))
        val b = SymptomMark(id = 8L, date = DAY)
        sync.childrenSymptomMarks.value = mapOf("kid" to listOf(b))
        val removed = requireNotNull(tombstoningRouter.toggleChildSymptomMark("kid", DAY))
        sync.childrenSymptomMarks.value = emptyMap()

        assertTrue(runBlocking { restoring().restoreRemoteMark(RemoteWriteRouter.MarkHome.CHILD, removed, "kid") })
        assertEquals(b.id, (sync.calls.last { it.name == "uploadSymptomMark" }.args[1] as SymptomMark).id)
    }

    @Test
    fun `the undo of a removal after the day card created a mark the listener does not show yet restores nothing`() {
        sync.linkedChildren.value = listOf(LinkedChild(uid = "kid", nickname = "Jaan", avatar = "🦊", colorIndex = 0))
        sync.childrenSymptomMarks.value = mapOf("kid" to listOf(removedMark))
        val removed = requireNotNull(tombstoningRouter.toggleChildSymptomMark("kid", DAY))
        sync.childrenSymptomMarks.value = emptyMap()
        assertTrue(tombstoningRouter.updateChildSymptomMark("kid", SymptomMark(id = 9L, date = DAY, notes = "card")))

        assertFalse(runBlocking { restoring().restoreRemoteMark(RemoteWriteRouter.MarkHome.CHILD, removed, "kid") })
        assertEquals(listOf(9L), sync.calls.filter { it.name == "uploadSymptomMark" }.map { (it.args[1] as SymptomMark).id })
    }

    @Test
    fun `a restore cancelled once its row is written still uploads it and queues no delete`() = runTest {
        val written = CompletableDeferred<Unit>()
        val slowInsert = object : IDayMarkRepository by dayMarks {
            override suspend fun insertSymptomMark(mark: SymptomMark): Long {
                val id = dayMarks.insertSymptomMark(mark)
                written.await()
                return id
            }
        }
        val undo = launch { restoring(slowInsert).restoreMark(removedMark, null) }
        runCurrent()

        undo.cancel()
        written.complete(Unit)
        undo.join()

        assertEquals(listOf(5L), dayMarks.symptomMarks.map { it.id })
        assertEquals(listOf(5L), sync.symptomMarksToggled.map { requireNotNull(it.first).id })
        assertEquals(0, locks.heldDays)
    }

    @Test
    fun `a closed child's restore writes nothing and raises no write-rejected card of its own`() {
        sync.linkedChildren.value = listOf(LinkedChild(uid = "kid", nickname = "Jaan", avatar = "🦊", colorIndex = 0, isInactive = true))

        assertFalse(restoreRemote(RemoteWriteRouter.MarkHome.CHILD, "kid"))

        assertTrue(sync.calls.isEmpty())
        assertFalse(sync.writeRejected.value)
    }

    @Test
    fun `an own parent-written mark is restored signed in and not over a mark made here meanwhile`() {
        assertTrue(restoreRemote(RemoteWriteRouter.MarkHome.OWN, null))
        sync.currentUid.value = null
        assertFalse(restoreRemote(RemoteWriteRouter.MarkHome.OWN, null))
        sync.currentUid.value = "me"
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 9L, date = DAY)) }
        assertFalse(restoreRemote(RemoteWriteRouter.MarkHome.OWN, null))

        assertEquals(1, sync.symptomMarksToggled.size)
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
