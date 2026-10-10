package ee.nano.sync

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.repository.DayMarkRepositoryImpl
import ee.nano.data.repository.DiaryEntryRepositoryImpl
import ee.nano.data.repository.MedicationRepositoryImpl
import ee.nano.data.repository.MonotonicRowStamp
import ee.nano.data.repository.OutboxRepositoryImpl
import ee.nano.data.repository.SymptomCatalogRepositoryImpl
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.OutboxRow
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.sync.SyncedCollection
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.closedRestoreCheck
import ee.nano.testsupport.openRestoreCheck
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class OutboxFlusherTest {

    private lateinit var db: DiaryDatabase
    private var clock = 1_000L
    private val stamp = MonotonicRowStamp { clock }
    private val sync = FakeSyncRoles()
    private val profile = FakeUserProfileRepository()

    private val dao get() = db.diaryDao()
    private val diaryEntries by lazy { DiaryEntryRepositoryImpl(dao, stamp) }
    private val dayMarks by lazy { DayMarkRepositoryImpl(dao, stamp) }
    private val medications by lazy { MedicationRepositoryImpl(dao, stamp) }
    private val outbox by lazy { OutboxRepositoryImpl(dao) }

    @After
    fun tearDown() = db.close()

    private fun outboxTest(body: suspend TestScope.() -> Unit) = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryCoroutineContext(StandardTestDispatcher(testScheduler))
            .build()
        body()
    }

    private fun TestScope.flusher(queue: IOutboxRepository = outbox, restoreCheck: RestoredQueueCheck = closedRestoreCheck()) = OutboxFlusher(
        backgroundScope, queue, diaryEntries, SymptomCatalogRepositoryImpl(dao), medications,
        sync, sync, sync, profile, sync, sync, sync, restoreCheck
    )

    private suspend fun pending() = outbox.getPendingRows().map { it.javaClass.simpleName to it.id }

    private fun sent(name: String) = sync.calls.filter { it.name == name }

    @Test
    fun `a write made while signed out waits, and the sign-in sends it and marks it synced`() = outboxTest {
        val flusher = flusher()
        flusher.start()
        val id = dayMarks.insertQuickMark(QuickMark(id = 11, date = DAY, icon = "🤧", createdAt = 500))
        runCurrent()

        assertEquals(emptyList<FakeSyncRoles.Call>(), sync.calls)
        assertEquals(listOf("Quick" to id), pending())

        sync.currentUid.value = ME
        runCurrent()

        val stored = dao.getQuickMarksForDate(DAY, null).single()
        assertEquals(listOf(FakeSyncRoles.Call("uploadQuickMarkAwait", listOf(ME, stored.copy(syncState = SyncState.PENDING)))), sync.calls)
        assertEquals(SyncState.SYNCED, stored.syncState)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
    }

    @Test
    fun `every table's pending row goes out in the shape its writer sends`() = outboxTest {
        sync.currentUid.value = ME
        dao.insertSymptom(SymptomRecord(id = 3, nameEt = "Nohu", icon = "🤧"))
        val record = medications.insertMedicationWithFreshId(MedicationRecord(id = 40, name = "Oma", isCustom = true))
        val course = medications.insertMedicationEntryWithFreshId(MedicationEntry(id = 50, medicationId = 40, startDate = DAY, remoteId = 77))
        medications.insertMedicationTakenLog(MedicationTakenLog(medicationEntryId = 50, date = DAY, takenAt = 900, takenByUid = "someone"))
        val entryId = diaryEntries.insertEntry(DiaryEntry(id = 60, date = DAY, notes = "kevad"))
        diaryEntries.insertDiarySymptom(DiarySymptom(entryId, 3, severity = 2))
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))

        flusher().flushOutbox().join()
        runCurrent()

        assertEquals(listOf(ME to record.copy(syncState = SyncState.PENDING)), sent("uploadMedicationRecordAwait").map { it.args[0] to it.args[1] })
        val courseSend = sent("uploadMedicationEntryAwait").single().args
        assertEquals(listOf(ME, course), courseSend.take(2))
        assertEquals("the course takes its record along", record.id, (courseSend[2] as MedicationRecord).id)
        val fact = sent("uploadMedicationTakenLogAwait").single().args[1] as MedicationTakenLog
        assertEquals(medicationTakenFactId(77, DAY), fact.id)
        assertEquals(77L, fact.medicationEntryId)
        assertEquals("the fact is this account's, as the Calendar sends it", ME, fact.takenByUid)
        assertEquals(900L, fact.takenAt)
        val diary = sent("uploadDiaryEntryFullAwait").single().args
        assertEquals(listOf(DiarySymptom(entryId, 3, severity = 2)), diary[2])
        assertEquals(listOf(3L), (diary[4] as List<*>).map { (it as SymptomRecord).id })
        assertEquals(1, sent("uploadSymptomMarkAwait").size)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
    }

    @Test
    fun `a failed send leaves the row pending for the next flush`() = outboxTest {
        sync.currentUid.value = ME
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))
        sync.awaitFailure = IllegalStateException("offline")

        flusher().flushOutbox().join()
        runCurrent()
        assertEquals(listOf("Symptom" to 70L), pending())

        sync.awaitFailure = null
        flusher().flushOutbox().join()
        runCurrent()
        assertEquals(2, sent("uploadSymptomMarkAwait").size)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
    }

    @Test
    fun `a row written again during its send stays pending and is sent once more`() = outboxTest {
        sync.currentUid.value = ME
        val id = dayMarks.insertQuickMark(QuickMark(id = 11, date = DAY, icon = "🤧", createdAt = 500))
        var edited = false
        sync.duringAwait = {
            if (!edited) {
                edited = true
                dayMarks.updateQuickMark(dao.getQuickMarksForDate(DAY, null).single().copy(icon = "🌈"))
            }
        }

        flusher().flushOutbox().join()
        runCurrent()

        assertEquals(listOf("🤧", "🌈"), sent("uploadQuickMarkAwait").map { (it.args[1] as QuickMark).icon })
        assertEquals(SyncState.SYNCED, dao.getQuickMarksForDate(DAY, null).single { it.id == id }.syncState)
    }

    @Test
    fun `a row in flight is not sent beside itself by a second flush`() = outboxTest {
        sync.currentUid.value = ME
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))
        val release = CompletableDeferred<Unit>()
        sync.duringAwait = { release.await() }
        val flusher = flusher()

        flusher.flushOutbox()
        runCurrent()
        flusher.flushOutbox()
        runCurrent()
        release.complete(Unit)
        runCurrent()

        assertEquals(1, sent("uploadSymptomMarkAwait").size)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
    }

    @Test
    fun `a row waits for its person to be writable, and goes out when the lists confirm them`() = outboxTest {
        sync.currentUid.value = ME
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY, targetUid = CHILD))
        dayMarks.insertSymptomMark(SymptomMark(id = 71, date = DAY, targetUid = DEP))
        dayMarks.insertSymptomMark(SymptomMark(id = 72, date = DAY, targetUid = "closed"))
        sync.linkedChildren.value = listOf(LinkedChild("closed", "Suletud", "🦊", 0, isInactive = true))
        flusher().start()
        runCurrent()

        assertEquals(emptyList<FakeSyncRoles.Call>(), sync.calls)

        sync.linkedChildren.value = sync.linkedChildren.value + LinkedChild(CHILD, "Laps", "🦊", 1)
        sync.dependents.value = listOf(DependentPerson(DEP, "Isa", "👴", 0))
        runCurrent()

        assertEquals(setOf(CHILD, DEP), sent("uploadSymptomMarkAwait").mapTo(HashSet()) { it.args[0] })
        assertEquals("a closed child's row stays", listOf("Symptom" to 72L), pending())
    }

    @Test
    fun `nothing is sent for a closed own account`() = outboxTest {
        sync.currentUid.value = ME
        profile.save(profile.get().copy(isInactive = true))
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))

        flusher().flushOutbox().join()
        runCurrent()

        assertTrue(sync.calls.isEmpty())
        assertEquals(listOf("Symptom" to 70L), pending())
    }

    @Test
    fun `an accepted live upload confirms its row, so the next flush has nothing to send`() = outboxTest {
        val id = dayMarks.insertQuickMark(QuickMark(id = 11, date = DAY, icon = "🤧", createdAt = 500))
        flusher().start()
        runCurrent()

        sync.uploaded.emit(SentRecord.Quick(dao.getQuickMarkById(id)!!.copy(updatedAt = 123_456)))
        runCurrent()
        assertEquals(emptyList<Pair<String, Long>>(), pending())

        sync.currentUid.value = ME
        runCurrent()
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a row deleted after the queue was read is not sent and so not brought back`() = outboxTest {
        sync.currentUid.value = ME
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))
        val deletingFirst = object : IOutboxRepository by outbox {
            override suspend fun isUnchanged(row: OutboxRow): Boolean {
                dao.getSymptomMarkById(row.id)?.let { dayMarks.deleteSymptomMark(it) }
                return outbox.isUnchanged(row)
            }
        }

        flusher(deletingFirst).flushOutbox().join()
        runCurrent()

        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a send the rules refuse raises the write-rejected card and keeps the row`() = outboxTest {
        sync.currentUid.value = ME
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))
        sync.awaitFailure = FakeFirestore.permissionDenied()

        flusher().flushOutbox().join()
        runCurrent()

        assertTrue(sync.writeRejected.value)
        assertEquals(listOf("Symptom" to 70L), pending())
    }

    @Test
    fun `a failed send is tried again after a pause, without a new trigger`() = outboxTest {
        sync.currentUid.value = ME
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))
        sync.awaitFailure = IllegalStateException("offline")
        flusher().flushOutbox()
        runCurrent()
        sync.awaitFailure = null

        advanceTimeBy(31_000)
        runCurrent()

        assertEquals(2, sent("uploadSymptomMarkAwait").size)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
    }

    @Test
    fun `a drain sends every pending row, also one written during it, and reports the backlog clear`() = outboxTest {
        sync.currentUid.value = ME
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))
        var wroteMore = false
        sync.duringAwait = {
            if (!wroteMore) {
                wroteMore = true
                dayMarks.insertQuickMark(QuickMark(id = 11, date = DAY, icon = "🤧", createdAt = 500))
            }
        }

        assertEquals(DrainResult.CLEAR, flusher().drain())

        assertEquals(1, sent("uploadSymptomMarkAwait").size)
        assertEquals(1, sent("uploadQuickMarkAwait").size)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
        assertEquals(0, outbox.observePendingCount().first())
    }

    @Test
    fun `a drain whose send fails asks for a retry and keeps the row`() = outboxTest {
        sync.currentUid.value = ME
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))
        sync.awaitFailure = IllegalStateException("offline")

        assertEquals(DrainResult.RETRY, flusher().drain())
        assertEquals(listOf("Symptom" to 70L), pending())
        assertEquals(1, outbox.observePendingCount().first())
    }

    @Test
    fun `a drain leaves a rules rejection and a person not writable yet after one try each, without a timer retry`() = outboxTest {
        sync.currentUid.value = ME
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))
        dayMarks.insertSymptomMark(SymptomMark(id = 71, date = DAY, targetUid = CHILD))
        dayMarks.insertQuickMark(QuickMark(id = 11, date = DAY, icon = "🤧", createdAt = 500))
        sync.duringAwait = { call -> if ((call.args[1] as? SymptomMark)?.id == 70L) throw FakeFirestore.permissionDenied() }

        assertEquals(DrainResult.LEFT, flusher().drain())
        advanceTimeBy(60 * 60_000L)
        runCurrent()

        assertTrue(sync.writeRejected.value)
        assertEquals("the refused row is not sent again by a later pass or a timer", 1, sent("uploadSymptomMarkAwait").size)
        assertEquals(listOf("Symptom" to 70L, "Symptom" to 71L), pending())
    }

    @Test
    fun `a drain while signed out sends nothing and leaves the backlog`() = outboxTest {
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))

        assertEquals(DrainResult.LEFT, flusher().drain())
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a drain waits for a row another flush is sending instead of sending it again`() = outboxTest {
        sync.currentUid.value = ME
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))
        val release = CompletableDeferred<Unit>()
        sync.duringAwait = { release.await() }
        val flusher = flusher()
        flusher.flushOutbox()
        runCurrent()

        val drained = async { flusher.drain() }
        runCurrent()
        assertFalse(drained.isCompleted)
        release.complete(Unit)

        assertEquals(DrainResult.CLEAR, drained.await())
        assertEquals(1, sent("uploadSymptomMarkAwait").size)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
    }

    @Test
    fun `a drain counts the failure of a row another flush was sending`() = outboxTest {
        sync.currentUid.value = ME
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))
        val release = CompletableDeferred<Unit>()
        sync.duringAwait = { release.await() }
        sync.awaitFailure = IllegalStateException("offline")
        val flusher = flusher()
        flusher.flushOutbox()
        runCurrent()

        val drained = async { flusher.drain() }
        runCurrent()
        release.complete(Unit)

        assertEquals(DrainResult.RETRY, drained.await())
        assertEquals(1, sent("uploadSymptomMarkAwait").size)
    }

    @Test
    fun `a restored row whose server copy is newer is not written but marked synced, so the newer copy wins`() = outboxTest {
        val id = dayMarks.insertQuickMark(QuickMark(id = 11, date = DAY, icon = "🤧", createdAt = 500))
        val stamp = dao.getQuickMarksForDate(DAY, null).single().updatedAt
        sync.serverStamps = mapOf(Triple(ME, SyncedCollection.QUICK_MARKS, id) to stamp + 1)
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(INSTALLED)).drain())

        assertEquals(listOf(FakeSyncRoles.Call("serverUpdatedAt", listOf(ME, SyncedCollection.QUICK_MARKS, id))), sync.calls)
        assertEquals(SyncState.SYNCED, dao.getQuickMarksForDate(DAY, null).single().syncState)
    }

    @Test
    fun `a restored row whose server copy is older, unstamped or missing is sent, read under its remote id`() = outboxTest {
        dao.insertSymptom(SymptomRecord(id = 3, nameEt = "Nohu", icon = "🤧"))
        val record = medications.insertMedicationWithFreshId(MedicationRecord(id = 40, name = "Oma", isCustom = true))
        medications.insertMedicationEntryWithFreshId(MedicationEntry(id = 50, medicationId = 40, startDate = DAY, remoteId = 77))
        medications.insertMedicationTakenLog(MedicationTakenLog(medicationEntryId = 50, date = DAY, takenAt = 900, takenByUid = ME))
        sync.serverStamps = mapOf(
            Triple(ME, SyncedCollection.MEDICATION_RECORDS, record.id) to 1L,
            Triple(ME, SyncedCollection.MEDICATION_ENTRIES, 77L) to 0L
        )
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(INSTALLED)).drain())

        assertEquals(
            setOf(
                listOf(ME, SyncedCollection.MEDICATION_RECORDS, record.id),
                listOf(ME, SyncedCollection.MEDICATION_ENTRIES, 77L),
                listOf(ME, SyncedCollection.MEDICATION_TAKEN_LOGS, medicationTakenFactId(77, DAY))
            ),
            sent("serverUpdatedAt").map { it.args }.toSet()
        )
        assertEquals(1, sent("uploadMedicationRecordAwait").size)
        assertEquals(1, sent("uploadMedicationEntryAwait").size)
        assertEquals(1, sent("uploadMedicationTakenLogAwait").size)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
    }

    @Test
    fun `a restored row is not sent while the server cannot be read`() = outboxTest {
        val id = dayMarks.insertQuickMark(QuickMark(id = 11, date = DAY, icon = "🤧", createdAt = 500))
        sync.serverStampFailure = IllegalStateException("offline")
        sync.currentUid.value = ME

        assertEquals(DrainResult.RETRY, flusher(restoreCheck = openRestoreCheck(INSTALLED)).drain())

        assertEquals(listOf("serverUpdatedAt"), sync.callNames())
        assertEquals(listOf("Quick" to id), pending())
    }

    @Test
    fun `a row written on this install is sent unchecked, also a restored row edited here, though its server copy is newer`() = outboxTest {
        val restored = dayMarks.insertQuickMark(QuickMark(id = 11, date = DAY, icon = "🤧", createdAt = 500))
        clock = INSTALLED + 1
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))
        dayMarks.updateQuickMark(dao.getQuickMarksForDate(DAY, null).single().copy(icon = "🌧"))
        sync.serverStamps = mapOf(Triple(ME, SyncedCollection.QUICK_MARKS, restored) to INSTALLED + 1_000)
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(INSTALLED)).drain())

        assertEquals(listOf("uploadQuickMarkAwait", "uploadSymptomMarkAwait"), sync.callNames().sorted())
    }

    @Test
    fun `the check closes once no restored row is left, and a later start reads nothing`() = outboxTest {
        val dir = Files.createTempDirectory("no_backup").toFile()
        dayMarks.insertQuickMark(QuickMark(id = 11, date = DAY, icon = "🤧", createdAt = 500))
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(INSTALLED, dir)).drain())
        assertTrue("the emptied queue wrote the marker", File(dir, "checked").exists())
        sync.calls.clear()
        dayMarks.insertQuickMark(QuickMark(id = 12, date = "2026-06-16", icon = "🤧", createdAt = 600))
        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(Long.MAX_VALUE, dir)).drain())

        assertEquals("a marked install reads nothing, whatever the stamps", listOf("uploadQuickMarkAwait"), sync.callNames())
    }

    private companion object {
        const val ME = "me"
        const val CHILD = "kid"
        const val DEP = "dep1"
        const val DAY = "2026-06-15"
        const val INSTALLED = 10_000L
    }
}
