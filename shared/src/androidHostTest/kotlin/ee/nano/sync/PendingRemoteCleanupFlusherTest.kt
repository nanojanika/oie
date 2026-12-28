package ee.nano.sync

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.SymptomMark
import ee.nano.testsupport.FakeFirestore
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.closedRestoreCheck
import ee.nano.testsupport.openRestoreCheck
import ee.nano.domain.sync.SyncedCollection
import java.nio.file.Files
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart.UNDISPATCHED
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class PendingRemoteCleanupFlusherTest {

    private val queue = FakePendingCleanupRepository()
    private val diaryEntries = FakeDiaryEntryRepository()
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val profile = FakeUserProfileRepository()
    private var restoreCheck = closedRestoreCheck()

    private var dayMarks = FakeDayMarkRepository()

    private fun TestScope.flusher(pending: IPendingCleanupRepository = queue, scope: CoroutineScope = this) = PendingRemoteCleanupFlusher(
        scope,
        pending,
        diaryEntries,
        FakeSymptomCatalogRepository(),
        dayMarks,
        sync,
        sync,
        sync,
        profile,
        sync,
        sync,
        sync,
        sync,
        restoreCheck,
        clock = { NOW },
        deletionGuard = guard
    )

    private var guard = AccountDeletionGuard()

    private fun TestScope.deletion(finish: Boolean = false, wipeFailed: Boolean = false): CompletableDeferred<Unit> {
        val release = CompletableDeferred<Unit>()
        backgroundScope.launch(start = UNDISPATCHED) {
            guard.runIfFree(Unit) {
                release.await()
                if (finish) guard.remoteFinished()
                if (wipeFailed) guard.localWipeFailed()
            }
        }
        return release
    }

    @Test
    fun `a flush while an account deletion runs sends nothing, and the end of a deletion that kept the account sends the rows`() = runTest {
        diaryEntries.insertEntry(DiaryEntry(id = 5L, date = "2026-05-04", notes = "merged"))
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L))
        val flusher = flusher()
        val release = deletion()

        flusher.flushPendingRemoteCleanups().join()
        assertEquals("the worker leaves the rows", DrainResult.LEFT, flusher.drain())
        assertTrue(sync.calls.isEmpty())
        assertEquals(1, queue.cleanups.size)

        release.complete(Unit)
        runCurrent()
        assertEquals(listOf("uploadDiaryEntryFullAwait", "deleteDiaryEntryRemoteAwait"), sync.calls.map { it.name })
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a deletion that starts during a run stops the rows the run had not sent yet`() = runTest {
        queue.insertPendingRemoteCleanup(statusChange(1L, MedicationStatus.ACTIVE, 10L))
        queue.insertPendingRemoteCleanup(statusChange(2L, MedicationStatus.ACTIVE, 20L))
        val flusher = flusher()
        var release: CompletableDeferred<Unit>? = null
        sync.duringAwait = { if (release == null) release = deletion() }

        flusher.drain()
        assertEquals("the first status went before the deletion started", listOf(1L), sync.calls.map { it.args[1] })
        assertEquals(listOf(2L), queue.cleanups.map { it.loserId })

        release!!.complete(Unit)
        runCurrent()
        assertEquals(listOf(1L, 2L), sync.calls.map { it.args[1] })
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `after a deletion whose local wipe failed no cleanup goes to the next account in this process`() = runTest {
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L))
        deletion(finish = true, wipeFailed = true).complete(Unit)
        runCurrent()
        sync.currentUid.value = "new-anonymous"
        val flusher = flusher()

        flusher.flushPendingRemoteCleanups().join()
        assertEquals(DrainResult.LEFT, flusher.drain())
        runCurrent()
        assertTrue(sync.calls.isEmpty())
        assertEquals(1, queue.cleanups.size)
    }

    @Test
    fun `after a restart the deleted account's cleanups wait for the interrupted wipe and never go to the next account`() = runTest {
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L))
        val marker = AccountDeletionMarker(Files.createTempDirectory("marker").toFile().resolve(AccountDeletionMarker.FILE_NAME).path)
        marker.write(AccountDeletionMarker.Phase.LOCAL, "me")
        guard = AccountDeletionGuard(marker)
        val wipe = CompletableDeferred<Boolean>()
        assertTrue(guard.finishInterrupted(backgroundScope, {}) { if (!wipe.await()) guard.localWipeFailed() })
        sync.currentUid.value = "new-anonymous"
        val flusher = flusher()

        flusher.flushPendingRemoteCleanups().join()
        assertEquals("held from the start", DrainResult.LEFT, flusher.drain())
        wipe.complete(false)
        runCurrent()
        flusher.flushPendingRemoteCleanups().join()
        assertEquals(DrainResult.LEFT, flusher.drain())
        runCurrent()
        assertTrue(sync.calls.isEmpty())
        assertEquals(1, queue.cleanups.size)
    }

    @Test
    fun `two concurrent flushes never run the cleanup body at the same time`() = runTest {
        val release = CompletableDeferred<Unit>()
        var running = 0
        var maxRunning = 0
        var reads = 0
        val slowQueue = object : IPendingCleanupRepository by queue {
            override suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup> {
                reads++
                running++
                maxRunning = maxOf(maxRunning, running)
                release.await()
                running--
                return emptyList()
            }
        }
        val flusher = flusher(slowQueue)

        val first = flusher.flushPendingRemoteCleanups()
        runCurrent()
        val second = flusher.flushPendingRemoteCleanups()
        runCurrent()
        release.complete(Unit)
        first.join()
        second.join()

        assertEquals(1, maxRunning)
        assertEquals("the flush that found one running made it read the queue once more, after its own read", 2, reads)

        flusher.flushPendingRemoteCleanups().join()
        assertEquals("the lock is free again afterwards", 3, reads)
    }

    @Test
    fun `a flushed diary-entry cleanup uploads the survivor, deletes the loser and leaves the queue`() = runTest {
        diaryEntries.insertEntry(DiaryEntry(id = 5L, date = "2026-05-04", notes = "merged"))
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L))

        flusher().flushPendingRemoteCleanups().join()

        assertEquals(listOf("uploadDiaryEntryFullAwait", "deleteDiaryEntryRemoteAwait"), sync.calls.map { it.name })
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a cleanup for a person this device cannot write for stays queued`() = runTest {
        queue.insertPendingRemoteCleanup(
            PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L, targetUid = "unknown")
        )

        flusher().flushPendingRemoteCleanups().join()

        assertTrue(sync.calls.isEmpty())
        assertEquals(1, queue.cleanups.size)
    }

    private fun statusChange(courseId: Long, status: MedicationStatus, stamp: Long, person: String? = null) =
        PendingRemoteCleanup.statusChange(courseId, status, stamp, person)!!

    @Test
    fun `a queued status change goes to the owner, a listed dependent and an open linked child, with its stamp`() = runTest {
        sync.dependents.value = listOf(DependentPerson(id = "dep", nickname = "Vanaisa", avatar = "👴", colorIndex = 0))
        sync.linkedChildren.value = listOf(LinkedChild(uid = "kid", nickname = "Mia", avatar = "🦊", colorIndex = 0))
        val queued = flusher().remoteDeletes
        queued.queueStatusChange(1L, MedicationStatus.ACTIVE, 10L, null)
        queued.queueStatusChange(2L, MedicationStatus.COMPLETED, 20L, "dep")
        queued.queueStatusChange(3L, MedicationStatus.COMPLETED, 30L, "kid")
        runCurrent()

        assertEquals(
            listOf(
                listOf("me", 1L, MedicationStatus.ACTIVE, 10L),
                listOf("dep", 2L, MedicationStatus.COMPLETED, 20L),
                listOf("kid", 3L, MedicationStatus.COMPLETED, 30L)
            ),
            sync.calls.filter { it.name == "uploadMedicationStatusAwait" }.map { it.args }
        )
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a status change waits for sign-in, an unconfirmed or closed child, and is sent once they allow`() = runTest {
        sync.currentUid.value = null
        sync.linkedChildren.value = listOf(LinkedChild(uid = "kid", nickname = "Mia", avatar = "🦊", colorIndex = 0, isInactive = true))
        val flusher = flusher()
        flusher.remoteDeletes.queueStatusChange(1L, MedicationStatus.COMPLETED, 10L, null)
        flusher.remoteDeletes.queueStatusChange(3L, MedicationStatus.COMPLETED, 30L, "kid")
        flusher.remoteDeletes.queueStatusChange(4L, MedicationStatus.COMPLETED, 40L, "unlisted")
        runCurrent()
        assertTrue(sync.calls.none { it.name == "uploadMedicationStatusAwait" })

        sync.currentUid.value = "me"
        assertEquals(DrainResult.LEFT, flusher.drain())
        assertEquals(listOf(listOf("me", 1L, MedicationStatus.COMPLETED, 10L)), sync.calls.filter { it.name == "uploadMedicationStatusAwait" }.map { it.args })
        assertEquals(listOf(3L, 4L), queue.cleanups.map { it.loserId })
    }

    @Test
    fun `a newer status change of a course replaces the queued one`() = runTest {
        sync.currentUid.value = null
        val flusher = flusher()
        flusher.remoteDeletes.queueStatusChange(1L, MedicationStatus.ACTIVE, 10L, null)
        flusher.remoteDeletes.queueStatusChange(1L, MedicationStatus.COMPLETED, 10L, null)
        flusher.remoteDeletes.queueStatusChange(1L, MedicationStatus.COMPLETED, 10L, "dep")

        assertEquals(
            listOf(PendingRemoteCleanup.KIND_MEDICATION_STATUS_COMPLETED to null, PendingRemoteCleanup.KIND_MEDICATION_STATUS_COMPLETED to "dep"),
            queue.cleanups.map { it.kind to it.targetUid }
        )
    }

    @Test
    fun `a status change the rules refuse as stale, or whose course is gone, is dropped without the card`() = runTest {
        for (error in listOf(FakeFirestore.permissionDenied(), FakeFirestore.firestoreError("NOT_FOUND"))) {
            sync.awaitFailure = error
            queue.insertPendingRemoteCleanup(statusChange(1L, MedicationStatus.COMPLETED, 10L))

            assertEquals(DrainResult.CLEAR, flusher().drain())

            assertTrue(queue.cleanups.isEmpty())
            assertTrue(sync.calls.none { it.name == "reportWriteRejected" })
            assertFalse(sync.writeRejected.value)
        }
    }

    @Test
    fun `a status change that fails offline stays queued and is sent by the retry`() = runTest {
        sync.awaitFailure = RuntimeException("offline")
        queue.insertPendingRemoteCleanup(statusChange(1L, MedicationStatus.COMPLETED, 10L))
        val flusher = flusher()

        flusher.flushPendingRemoteCleanups().join()
        assertEquals(1, queue.cleanups.size)

        sync.awaitFailure = null
        advanceTimeBy(31.seconds)
        runCurrent()

        assertEquals(2, sync.calls.count { it.name == "uploadMedicationStatusAwait" })
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a status change for a dependent being deleted is left, not sent`() = runTest {
        sync.dependents.value = listOf(DependentPerson(id = "dep", nickname = "Vanaisa", avatar = "👴", colorIndex = 0))
        sync.awaitFailure = SyncService.DependentBeingDeletedException()
        queue.insertPendingRemoteCleanup(statusChange(2L, MedicationStatus.COMPLETED, 20L, "dep"))

        assertEquals(DrainResult.LEFT, flusher().drain())

        assertEquals(1, queue.cleanups.size)
        assertTrue(sync.calls.none { it.name == "reportWriteRejected" })
    }

    @Test
    fun `a cleanup of a child unlinked meanwhile is left quietly, with no card`() = runTest {
        sync.linkedChildren.value = listOf(LinkedChild(uid = "kid", nickname = "Mia", avatar = "🦊", colorIndex = 0))
        sync.awaitFailure = SyncService.ChildUnlinkedException()
        queue.insertPendingRemoteCleanup(statusChange(2L, MedicationStatus.COMPLETED, 20L, "kid"))

        assertEquals(DrainResult.LEFT, flusher().drain())

        assertEquals(1, queue.cleanups.size)
        assertTrue(sync.calls.none { it.name == "reportWriteRejected" })
    }

    private val deleteMark = PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK

    @Test
    fun `a delete sent at once leaves no tombstone`() = runTest {
        flusher().remoteDeletes.queueRemoteDelete(deleteMark, 9L, null, sendTo = "me")
        runCurrent()

        assertEquals(listOf(FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 9L))), sync.calls)
        assertEquals(listOf("insertPendingRemoteCleanup", "deletePendingRemoteCleanup"), queue.calls.map { it.name })
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `rows deleted with their tombstones are sent at once, and a refused send keeps its tombstone`() = runTest {
        sync.awaitFailure = IllegalStateException("offline")
        val queued = flusher().remoteDeletes
        queued.deleteRowsAndQueue(deleteMark, null, { "me" }) { listOf(9L) }
        runCurrent()
        assertEquals(listOf(9L), queue.cleanups.map { it.loserId })

        sync.awaitFailure = null
        queued.deleteRowsAndQueue(deleteMark, null, { "me" }) { listOf(10L, 11L) }
        runCurrent()

        assertEquals(listOf(9L, 10L, 11L), sync.calls.filter { it.name == "deleteSymptomMarkRemoteAwait" }.map { it.args[1] })
        assertEquals(listOf(9L), queue.cleanups.map { it.loserId })
    }

    @Test
    fun `a delete that fails or finds no rows queues and sends nothing`() = runTest {
        val queued = flusher().remoteDeletes
        var asked = false
        queued.deleteRowsAndQueue(deleteMark, null, {
            asked = true
            "me"
        }) { emptyList() }
        val failure = runCatching { queued.deleteRowsAndQueue(deleteMark, null, { "me" }) { error("the row could not be deleted") } }.exceptionOrNull()
        runCurrent()

        assertFalse("nobody is asked where to send nothing", asked)
        assertTrue(failure is IllegalStateException)
        assertTrue(sync.calls.isEmpty())
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a delete made while signed out is sent on the next sign-in`() = runTest {
        sync.currentUid.value = null
        val flusher = flusher(scope = backgroundScope).also { it.start() }

        flusher.remoteDeletes.queueRemoteDelete(deleteMark, 9L, null, sendTo = null)
        runCurrent()

        assertTrue(sync.calls.isEmpty())
        assertEquals(listOf(PendingRemoteCleanup(id = 1, kind = deleteMark, loserId = 9L, survivorId = NOW)), queue.cleanups)

        sync.currentUid.value = "me"
        runCurrent()

        assertEquals(listOf(FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 9L))), sync.calls)
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a failed delete keeps its tombstone and is retried after a pause`() = runTest {
        sync.awaitFailure = IllegalStateException("offline")
        val flusher = flusher(scope = backgroundScope)

        flusher.remoteDeletes.queueRemoteDelete(PendingRemoteCleanup.KIND_DELETE_MEDICATION_TAKEN_LOG, 61L, "dep", sendTo = "dep")
        runCurrent()

        assertEquals(1, queue.cleanups.size)
        assertEquals(listOf("deleteMedicationTakenLogRemoteAwait"), sync.calls.map { it.name })

        sync.awaitFailure = null
        sync.dependents.value = listOf(DependentPerson(id = "dep", nickname = "Mari", avatar = "👤", colorIndex = 0))
        advanceTimeBy(30_001.milliseconds)
        runCurrent()

        assertEquals(listOf("deleteMedicationTakenLogRemoteAwait", "deleteMedicationTakenLogRemoteAwait"), sync.calls.map { it.name })
        assertEquals(listOf("dep", 61L), sync.calls.last().args)
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a record written again under a tombstoned id cancels the delete`() = runTest {
        sync.currentUid.value = null
        val flusher = flusher(scope = backgroundScope).also { it.start() }
        flusher.remoteDeletes.queueRemoteDelete(deleteMark, 9L, null, sendTo = null)
        flusher.remoteDeletes.queueRemoteDelete(deleteMark, 9L, "dep", sendTo = null)
        flusher.remoteDeletes.forgetRemoteDelete(deleteMark, 9L, null)
        runCurrent()

        assertEquals(listOf("dep"), queue.cleanups.map { it.targetUid })

        sync.currentUid.value = "me"
        runCurrent()

        assertTrue("the owner's mark is not deleted; the dependent's waits for its list", sync.calls.isEmpty())
    }

    @Test
    fun `a tombstone dropped after the flush read the queue is not sent`() = runTest {
        val id = queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, null, NOW))
        val racing = object : IPendingCleanupRepository by queue {
            override suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup> =
                queue.getPendingRemoteCleanups().also { queue.deletePendingRemoteCleanup(id) }
        }

        flusher(racing).flushPendingRemoteCleanups().join()

        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a delete reaches Firestore before an upload of the same id made while its tombstone was being written`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val slowQueue = object : IPendingCleanupRepository by queue {
            override suspend fun insertPendingRemoteCleanup(cleanup: PendingRemoteCleanup): Long {
                gate.await()
                return queue.insertPendingRemoteCleanup(cleanup)
            }
        }
        val deletes = flusher(slowQueue).remoteDeletes

        deletes.queueRemoteDelete(deleteMark, 9L, null, sendTo = "me")
        deletes.forgetRemoteDelete(deleteMark, 9L, null) { sync.calls += FakeSyncRoles.Call("upload") }
        runCurrent()

        assertTrue("the upload waits for the delete hand-off", sync.calls.isEmpty())

        gate.complete(Unit)
        runCurrent()

        assertEquals(listOf("deleteSymptomMarkRemoteAwait", "upload"), sync.calls.map { it.name })
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a rules rejection raises the card once and waits for the next trigger instead of a timer`() = runTest {
        sync.awaitFailure = FakeFirestore.permissionDenied()
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 8L, null, NOW))
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, null, NOW))
        val flusher = flusher(scope = backgroundScope)

        flusher.flushPendingRemoteCleanups()
        runCurrent()
        advanceTimeBy(60.minutes)
        runCurrent()

        assertEquals(mapOf("deleteSymptomMarkRemoteAwait" to 2, "reportWriteRejected" to 1), sync.calls.groupingBy { it.name }.eachCount())
        assertEquals(2, queue.cleanups.size)
    }

    @Test
    fun `a delete for a child waits for the child list and goes out when it arrives`() = runTest {
        flusher(scope = backgroundScope).also { it.start() }.remoteDeletes.queueRemoteDelete(deleteMark, 9L, "kid", sendTo = null)
        runCurrent()

        assertTrue(sync.calls.isEmpty())

        sync.linkedChildren.value = listOf(LinkedChild("kid", "Mia", "🐱", 0))
        runCurrent()

        assertEquals(listOf(FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("kid", 9L))), sync.calls)
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `nothing is flushed while the own account is closed`() = runTest {
        profile.save(profile.get().copy(isInactive = true))
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, null, NOW))

        flusher(scope = backgroundScope).start()
        runCurrent()

        assertTrue(sync.calls.isEmpty())
        assertEquals(1, queue.cleanups.size)
    }

    @Test
    fun `a synced copy written after the delete cancels it, an older one is deleted`() = runTest {
        sync.remoteOwnSymptomMarks.value = listOf(
            SymptomMark(id = 8L, date = "2026-05-04", notes = "🌧", updatedAt = NOW + 1),
            SymptomMark(id = 9L, date = "2026-05-04", notes = "🌞", updatedAt = NOW - 1)
        )
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 8L, null, NOW))
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, null, NOW))

        flusher().flushPendingRemoteCleanups().join()

        assertEquals(listOf(FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 9L))), sync.calls)
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a drain sends the queue, clears it and reports it sent`() = runTest {
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, null, NOW))

        assertEquals(DrainResult.CLEAR, flusher(scope = backgroundScope).drain())

        assertEquals(listOf(FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 9L))), sync.calls)
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a drain whose send fails asks for a retry, a rules rejection does not`() = runTest {
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, null, NOW))
        val flusher = flusher(scope = backgroundScope)

        sync.awaitFailure = IllegalStateException("offline")
        assertEquals(DrainResult.RETRY, flusher.drain())
        sync.awaitFailure = FakeFirestore.permissionDenied()
        assertEquals(DrainResult.LEFT, flusher.drain())
        assertEquals(1, queue.cleanups.size)
    }

    @Test
    fun `a drain waits for a running flush instead of skipping, then reads the queue itself`() = runTest {
        val release = CompletableDeferred<Unit>()
        var reads = 0
        val slowQueue = object : IPendingCleanupRepository by queue {
            override suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup> {
                if (reads++ == 0) release.await()
                return queue.getPendingRemoteCleanups()
            }
        }
        val flusher = flusher(slowQueue, scope = backgroundScope)
        flusher.flushPendingRemoteCleanups()
        runCurrent()

        val drained = async { flusher.drain() }
        runCurrent()
        assertFalse(drained.isCompleted)
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, null, NOW))
        release.complete(Unit)

        assertEquals(DrainResult.CLEAR, drained.await())
        assertEquals(listOf(FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 9L))), sync.calls)
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a drain while signed out or for a person not writable yet leaves the queue without a retry`() = runTest {
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, "kid", NOW))
        assertEquals(DrainResult.LEFT, flusher(scope = backgroundScope).drain())
        sync.currentUid.value = null
        assertEquals(DrainResult.LEFT, flusher(scope = backgroundScope).drain())
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a drain awaits a tombstone's live delete instead of sending it again`() = runTest {
        val release = CompletableDeferred<Unit>()
        sync.duringAwait = { release.await() }
        val flusher = flusher(scope = backgroundScope)
        flusher.remoteDeletes.queueRemoteDelete(deleteMark, 9L, null, sendTo = "me")
        runCurrent()

        val drained = async { flusher.drain() }
        runCurrent()
        assertFalse(drained.isCompleted)
        release.complete(Unit)

        assertEquals(DrainResult.CLEAR, drained.await())
        runCurrent()
        assertEquals(listOf(FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 9L))), sync.calls)
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a rerun asked for during a cancelled drain is still flushed`() = runTest {
        val release = CompletableDeferred<Unit>()
        var reads = 0
        val slowQueue = object : IPendingCleanupRepository by queue {
            override suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup> {
                if (reads++ == 0) release.await()
                return queue.getPendingRemoteCleanups()
            }
        }
        val flusher = flusher(slowQueue, scope = backgroundScope)
        val drained = async { flusher.drain() }
        runCurrent()
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, null, NOW))
        flusher.flushPendingRemoteCleanups()
        runCurrent()

        drained.cancel()
        runCurrent()

        assertEquals(listOf(FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 9L))), sync.calls)
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a restored tombstone whose record the server holds a newer copy of is dropped, an older one is deleted`() = runTest {
        restoreCheck = openRestoreCheck(installedAt = NOW + 1)
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 8L, null, NOW))
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, null, NOW))
        sync.serverStamps = mapOf(
            Triple("me", SyncedCollection.SYMPTOM_MARKS, 8L) to NOW + 1,
            Triple("me", SyncedCollection.SYMPTOM_MARKS, 9L) to NOW - 1
        )

        flusher().flushPendingRemoteCleanups().join()

        assertEquals(
            listOf(
                FakeSyncRoles.Call("serverUpdatedAt", listOf("me", SyncedCollection.SYMPTOM_MARKS, 8L)),
                FakeSyncRoles.Call("serverUpdatedAt", listOf("me", SyncedCollection.SYMPTOM_MARKS, 9L)),
                FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 9L))
            ),
            sync.calls
        )
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a restored tombstone stays when the server cannot be read, and is checked again`() = runTest {
        restoreCheck = openRestoreCheck(installedAt = NOW + 1)
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, null, NOW))
        sync.serverStampFailure = IllegalStateException("offline")

        assertEquals(DrainResult.RETRY, flusher(scope = backgroundScope).drain())
        assertEquals(listOf("serverUpdatedAt"), sync.calls.map { it.name })
        assertEquals(1, queue.cleanups.size)

        sync.serverStampFailure = null
        sync.calls.clear()
        assertEquals(DrainResult.CLEAR, flusher(scope = backgroundScope).drain())
        assertEquals(listOf("serverUpdatedAt", "deleteSymptomMarkRemoteAwait"), sync.calls.map { it.name })
    }

    @Test
    fun `a restored tombstone whose person's namespace is not known yet stays for a retry`() = runTest {
        restoreCheck = openRestoreCheck(installedAt = NOW + 1)
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, null, NOW))
        sync.serverStampFailure = DependentTargetResolver.DependentsNotLoadedException()

        assertEquals(DrainResult.RETRY, flusher(scope = backgroundScope).drain())
        assertEquals(listOf("serverUpdatedAt"), sync.calls.map { it.name })
        assertEquals(1, queue.cleanups.size)
    }

    @Test
    fun `a delete made on this install is not checked, and the check closes once no restored tombstone is left`() = runTest {
        val dir = Files.createTempDirectory("no_backup").toFile()
        restoreCheck = openRestoreCheck(installedAt = NOW, dir = dir)
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(deleteMark, 9L, null, NOW))

        flusher().flushPendingRemoteCleanups().join()
        assertEquals(listOf(FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 9L))), sync.calls)
        flusher().flushPendingRemoteCleanups().join()
        assertTrue("the queue without a restored tombstone wrote the marker", File(dir, "checked").exists())
    }

    @Test
    fun `a day merge that lost to a newer edit of the survivor is done and still deletes the loser`() = runTest {
        diaryEntries.insertEntry(DiaryEntry(id = 5L, date = "2026-05-04", notes = "merged", updatedAt = NOW))
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L))
        sync.serverStamps = mapOf(Triple("me", SyncedCollection.DIARY_ENTRIES, 5L) to Long.MAX_VALUE)
        sync.duringAwait = { call -> if (call.name == "uploadDiaryEntryFullAwait") throw FakeFirestore.permissionDenied() }

        flusher().flushPendingRemoteCleanups().join()

        assertEquals("deleteDiaryEntryRemoteAwait", sync.calls.last().name)
        assertTrue(queue.cleanups.isEmpty())
        assertFalse(sync.writeRejected.value)
    }

    @Test
    fun `a self-mark reconcile merges into the server's newer edit, not into this device's older note`() = runTest {
        dayMarks = FakeDayMarkRepository(symptomMarks = listOf(SymptomMark(id = 1L, date = "2026-05-04", notes = "old", createdAt = 1L, updatedAt = NOW)))
        sync.fetchedSymptomMarks = mapOf(
            "me" to listOf(
                SymptomMark(id = 1L, date = "2026-05-04", notes = "edited later", createdAt = 1L, updatedAt = NOW + 5),
                SymptomMark(id = 2L, date = "2026-05-04", notes = "copy", createdAt = 2L, updatedAt = NOW - 5)
            )
        )
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_RECONCILE_SELF_MARKS, loserId = 0L, survivorId = 0L))

        flusher().flushPendingRemoteCleanups().join()

        val uploaded = sync.calls.single { it.name == "uploadSymptomMarkAwait" }.args[1] as SymptomMark
        assertEquals("edited later\ncopy", uploaded.notes)
        assertTrue("the merged mark is not older than the server's", uploaded.updatedAt >= NOW + 5)
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a restored day merge keeps a newer server survivor and a loser written after the merge`() = runTest {
        restoreCheck = openRestoreCheck(installedAt = NOW + 1)
        diaryEntries.insertEntry(DiaryEntry(id = 5L, date = "2026-05-04", notes = "merged", updatedAt = NOW))
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L))
        sync.serverStamps = mapOf(
            Triple("me", SyncedCollection.DIARY_ENTRIES, 5L) to NOW + 1,
            Triple("me", SyncedCollection.DIARY_ENTRIES, 77L) to NOW + 1
        )

        flusher().flushPendingRemoteCleanups().join()

        assertEquals(listOf("serverUpdatedAt", "serverUpdatedAt"), sync.calls.map { it.name })
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `a restored day merge with older server copies uploads the survivor and deletes the loser`() = runTest {
        restoreCheck = openRestoreCheck(installedAt = NOW + 1)
        diaryEntries.insertEntry(DiaryEntry(id = 5L, date = "2026-05-04", notes = "merged", updatedAt = NOW))
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L))
        sync.serverStamps = mapOf(Triple("me", SyncedCollection.DIARY_ENTRIES, 5L) to NOW - 1)

        flusher().flushPendingRemoteCleanups().join()

        assertEquals(
            listOf("serverUpdatedAt", "uploadDiaryEntryFullAwait", "serverUpdatedAt", "deleteDiaryEntryRemoteAwait"),
            sync.calls.map { it.name }
        )
    }

    @Test
    fun `a restored self-mark reconcile leaves a mark the server holds newer and still deletes the other copies`() = runTest {
        restoreCheck = openRestoreCheck(installedAt = NOW + 1)
        dayMarks = FakeDayMarkRepository(symptomMarks = listOf(SymptomMark(id = 1L, date = "2026-05-04", notes = "old", updatedAt = NOW)))
        sync.fetchedSymptomMarks = mapOf(
            "me" to listOf(
                SymptomMark(id = 1L, date = "2026-05-04", notes = "edited later", updatedAt = NOW + 5),
                SymptomMark(id = 2L, date = "2026-05-04", notes = "copy", updatedAt = NOW - 5)
            )
        )
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_RECONCILE_SELF_MARKS, loserId = 0L, survivorId = 0L))

        flusher().flushPendingRemoteCleanups().join()

        assertEquals(listOf("fetchSymptomMarks", "deleteSymptomMarkRemoteAwait"), sync.calls.map { it.name })
        assertEquals("old", dayMarks.getSymptomMarkById(1L)?.notes)
        assertTrue(queue.cleanups.isEmpty())
    }

    private companion object {
        const val NOW = 1_000_000L
    }
}
