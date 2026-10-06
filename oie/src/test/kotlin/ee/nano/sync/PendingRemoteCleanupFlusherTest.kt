package ee.nano.sync

import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PendingRemoteCleanupFlusherTest {

    private val queue = FakePendingCleanupRepository()
    private val diaryEntries = FakeDiaryEntryRepository()
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }

    private fun TestScope.flusher(pending: IPendingCleanupRepository = queue) = PendingRemoteCleanupFlusher(
        this, pending, diaryEntries, FakeSymptomCatalogRepository(), FakeDayMarkRepository(), sync, sync,
        FakeUserProfileRepository(), sync, sync
    )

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
        queue.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L, targetUid = "unknown"))

        flusher().flushPendingRemoteCleanups().join()

        assertTrue(sync.calls.isEmpty())
        assertEquals(1, queue.cleanups.size)
    }
}
