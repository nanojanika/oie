package ee.nano.sync

import ee.nano.domain.model.statusOn
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.testsupport.today
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.enum.MedicationStatus
import android.app.Application
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.repository.DayMarkRepositoryImpl
import ee.nano.data.repository.DiaryEntryRepositoryImpl
import ee.nano.data.repository.LocalDataWipeImpl
import ee.nano.data.repository.MedicationRepositoryImpl
import ee.nano.data.repository.MonotonicRowStamp
import ee.nano.data.repository.OutboxRepositoryImpl
import ee.nano.data.repository.SymptomCatalogRepositoryImpl
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.OutboxRow
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.sync.SyncedCollection
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.closedRestoreCheck
import ee.nano.testsupport.openRestoreCheck
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart.UNDISPATCHED
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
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
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class OutboxFlusherTest {

    private lateinit var db: DiaryDatabase
    private var clock = 1_000L
    private val stamp = MonotonicRowStamp { clock }
    private val sync = FakeSyncRoles()
    private val profile = FakeUserProfileRepository()
    private val reminders = FakeMedicationReminderScheduler()

    private val dao get() = db.diaryDao()
    private val diaryEntries by lazy { DiaryEntryRepositoryImpl(dao, stamp) }
    private val dayMarks by lazy { DayMarkRepositoryImpl(dao, stamp) }
    private val medications by lazy { MedicationRepositoryImpl(dao, stamp) }
    private val outbox by lazy { OutboxRepositoryImpl(dao) }

    @After
    fun tearDown() = db.close()

    private fun outboxTest(body: suspend TestScope.() -> Unit) = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .allowMainThreadQueries()
            .setQueryCoroutineContext(StandardTestDispatcher(testScheduler))
            .build()
        body()
    }

    private fun TestScope.flusher(queue: IOutboxRepository = outbox, restoreCheck: RestoredQueueCheck = closedRestoreCheck()) = OutboxFlusher(
        backgroundScope,
        queue,
        diaryEntries,
        SymptomCatalogRepositoryImpl(dao),
        medications,
        sync,
        sync,
        sync,
        profile,
        sync,
        sync,
        sync,
        restoreCheck,
        reminders,
        io.mockk.mockk(relaxed = true),
        DefaultClock(),
        guard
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

    private suspend fun pending() = outbox.getPendingRows().map { it.javaClass.simpleName to it.id }

    private fun sent(name: String) = sync.calls.filter { it.name == name }

    @Test
    fun `a write made while signed out waits, and the sign-in sends it and marks it synced`() = outboxTest {
        val flusher = flusher()
        flusher.start()
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        runCurrent()

        assertEquals(emptyList<FakeSyncRoles.Call>(), sync.calls)
        assertEquals(listOf("Symptom" to id), pending())

        sync.currentUid.value = ME
        runCurrent()

        val stored = dao.getSymptomMarkForDate(DAY, null)!!
        assertEquals(listOf(FakeSyncRoles.Call("uploadSymptomMarkAwait", listOf(ME, stored.copy(syncState = SyncState.PENDING)))), sync.calls)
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
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        var edited = false
        sync.duringAwait = {
            if (!edited) {
                edited = true
                dayMarks.updateSymptomMark(dao.getSymptomMarkForDate(DAY, null)!!.copy(notes = "🌈"))
            }
        }

        flusher().flushOutbox().join()
        runCurrent()

        assertEquals(listOf("🤧", "🌈"), sent("uploadSymptomMarkAwait").map { (it.args[1] as SymptomMark).notes })
        assertEquals(SyncState.SYNCED, dao.getSymptomMarkById(id)!!.syncState)
    }

    @Test
    fun `a one-day course completed while its upload was on the way queues that status, derived from the copy just written`() = outboxTest {
        sync.currentUid.value = ME
        val today = DateUtils.today()
        medications.insertMedicationWithFreshId(MedicationRecord(id = 40, name = "Oma", isCustom = true))
        val course =
            medications.insertMedicationEntryWithFreshId(MedicationEntry(id = 50, medicationId = 40, startDate = today, endDate = today, remoteId = 77))
        sync.duringAwait = { call ->
            if (call.name == "uploadMedicationEntryAwait") medications.updateMedicationStatus(course.id, MedicationStatus.COMPLETED)
        }
        val statusQueue = io.mockk.mockk<RemoteDeleteQueue>(relaxed = true)
        val flusher = OutboxFlusher(
            backgroundScope,
            outbox,
            diaryEntries,
            SymptomCatalogRepositoryImpl(dao),
            medications,
            sync,
            sync,
            sync,
            profile,
            sync,
            sync,
            sync,
            closedRestoreCheck(),
            reminders,
            statusQueue,
            DefaultClock(),
            guard
        )

        flusher.flushOutbox().join()
        runCurrent()

        assertEquals(MedicationStatus.ACTIVE, (sent("uploadMedicationEntryAwait").single().args[1] as MedicationEntry).statusOn(today))
        val stored = dao.getMedicationEntry(course.id)!!
        assertEquals(SyncState.SYNCED to MedicationStatus.COMPLETED, stored.syncState to stored.status)
        io.mockk.coVerify(exactly = 1) { statusQueue.queueStatusChange(77L, MedicationStatus.COMPLETED, stored.updatedAt, null) }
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
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        flusher().start()
        runCurrent()

        sync.uploaded.emit(SentRecord.Symptom(dao.getSymptomMarkById(id)!!.copy(updatedAt = 123_456)))
        runCurrent()
        assertEquals(emptyList<Pair<String, Long>>(), pending())

        sync.currentUid.value = ME
        runCurrent()
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a live course upload accepted while the outbox sends the same row leaves the row under the outbox's stamp`() = outboxTest {
        medications.insertMedicationWithFreshId(MedicationRecord(id = 40, name = "Oma", isCustom = true))
        val course = medications.insertMedicationEntryWithFreshId(MedicationEntry(id = 50, medicationId = 40, startDate = DAY))
        val rowStamp = dao.getMedicationEntry(course.id)!!.updatedAt
        sync.duringAwait = { call ->
            if (call.name == "uploadMedicationEntryAwait") {
                sync.uploaded.emit(SentRecord.Course(dao.getMedicationEntry(course.id)!!.copy(updatedAt = rowStamp + 9_999)))
                kotlinx.coroutines.delay(1.seconds)
            }
        }
        val flusher = flusher()
        flusher.start()
        sync.currentUid.value = ME
        runCurrent()
        advanceTimeBy(2.seconds)
        runCurrent()

        val stored = dao.getMedicationEntry(course.id)!!
        assertEquals(
            "the outbox's write is the one the server keeps",
            rowStamp,
            (sent("uploadMedicationEntryAwait").single().args[1] as MedicationEntry).updatedAt
        )
        assertEquals(SyncState.SYNCED to rowStamp, stored.syncState to stored.updatedAt)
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
    fun `a row of a child unlinked meanwhile is skipped quietly, with no card and no retry`() = outboxTest {
        sync.currentUid.value = ME
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY))
        sync.awaitFailure = SyncService.ChildUnlinkedException()

        flusher().flushOutbox().join()
        sync.awaitFailure = null
        advanceTimeBy(10.minutes)
        runCurrent()

        assertFalse(sync.writeRejected.value)
        assertEquals("no retry after a pause", 1, sent("uploadSymptomMarkAwait").size)
        assertEquals(listOf("Symptom" to 70L), pending())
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

        advanceTimeBy(31.seconds)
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
                dayMarks.insertSymptomMark(SymptomMark(id = 11, date = OTHER_DAY, notes = "🤧", createdAt = 500))
            }
        }

        assertEquals(DrainResult.CLEAR, flusher().drain())

        assertEquals(2, sent("uploadSymptomMarkAwait").size)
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
        dayMarks.insertSymptomMark(SymptomMark(id = 11, date = OTHER_DAY, notes = "🤧", createdAt = 500))
        sync.duringAwait = { call -> if ((call.args[1] as? SymptomMark)?.id == 70L) throw FakeFirestore.permissionDenied() }

        assertEquals(DrainResult.LEFT, flusher().drain())
        advanceTimeBy(60.minutes)
        runCurrent()

        assertTrue(sync.writeRejected.value)
        assertEquals(
            "the refused row is not sent again by a later pass or a timer",
            listOf(11L, 70L),
            sent("uploadSymptomMarkAwait").map {
                (it.args[1] as SymptomMark).id
            }.sorted()
        )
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
    fun `an edit refused because the server holds a newer one takes that one without the write-rejected card`() = outboxTest {
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY, notes = "kell 10.00", createdAt = 600))
        sync.awaitFailure = FakeFirestore.permissionDenied()
        sync.serverCopies = mapOf(
            Triple(ME, SyncedCollection.SYMPTOM_MARKS, 70L) to
                ServerCopy.Symptom(SymptomMark(id = 70, date = DAY, notes = "kell 10.05", createdAt = 600, updatedAt = 9_000))
        )
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher().drain())

        val stored = dao.getSymptomMarkById(70)!!
        assertEquals(listOf("kell 10.05", 9_000L, SyncState.SYNCED), listOf(stored.notes, stored.updatedAt, stored.syncState))
        assertFalse(sync.writeRejected.value)
        assertEquals(1, sync.rowsReplacedReports)
    }

    @Test
    fun `a live write that lost to a newer edit makes the queue send its row and take the server's copy`() = outboxTest {
        sync.currentUid.value = ME
        flusher().start()
        runCurrent()
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY, notes = "vana", createdAt = 600))
        sync.awaitFailure = FakeFirestore.permissionDenied()
        sync.serverCopies = mapOf(
            Triple(ME, SyncedCollection.SYMPTOM_MARKS, 70L) to
                ServerCopy.Symptom(SymptomMark(id = 70, date = DAY, notes = "uus", createdAt = 600, updatedAt = 9_000))
        )

        sync.superseded.tryEmit(Unit)
        runCurrent()

        assertEquals("uus", dao.getSymptomMarkById(70)!!.notes)
    }

    @Test
    fun `a restored row whose newer server copy cannot be read is not written but marked synced, so the newer copy wins`() = outboxTest {
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        val stamp = dao.getSymptomMarkForDate(DAY, null)!!.updatedAt
        sync.serverStamps = mapOf(Triple(ME, SyncedCollection.SYMPTOM_MARKS, id) to stamp + 1)
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(INSTALLED)).drain())

        assertEquals(listOf(FakeSyncRoles.Call("serverCopy", listOf(ME, SyncedCollection.SYMPTOM_MARKS, id))), sync.calls)
        assertEquals(SyncState.SYNCED, dao.getSymptomMarkForDate(DAY, null)!!.syncState)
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
            sent("serverCopy").map { it.args }.toSet()
        )
        assertEquals(1, sent("uploadMedicationRecordAwait").size)
        assertEquals(1, sent("uploadMedicationEntryAwait").size)
        assertEquals(1, sent("uploadMedicationTakenLogAwait").size)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
    }

    @Test
    fun `a restored row is not sent while the server cannot be read`() = outboxTest {
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        sync.serverStampFailure = IllegalStateException("offline")
        sync.currentUid.value = ME

        assertEquals(DrainResult.RETRY, flusher(restoreCheck = openRestoreCheck(INSTALLED)).drain())

        assertEquals(listOf("serverCopy"), sync.callNames())
        assertEquals(listOf("Symptom" to id), pending())
    }

    @Test
    fun `a restored row whose person's namespace is not known yet is retried, not marked synced`() = outboxTest {
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        sync.serverStampFailure = DependentTargetResolver.DependentsNotLoadedException()
        sync.currentUid.value = ME

        assertEquals(DrainResult.RETRY, flusher(restoreCheck = openRestoreCheck(INSTALLED)).drain())

        assertEquals(listOf("serverCopy"), sync.callNames())
        assertEquals(listOf("Symptom" to id), pending())
    }

    @Test
    fun `a row written on this install is sent unchecked, also a restored row edited here, though its server copy is newer`() = outboxTest {
        val restored = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        clock = INSTALLED + 1
        dayMarks.insertSymptomMark(SymptomMark(id = 70, date = OTHER_DAY))
        dayMarks.updateSymptomMark(dao.getSymptomMarkForDate(DAY, null)!!.copy(notes = "🌧"))
        sync.serverStamps = mapOf(Triple(ME, SyncedCollection.SYMPTOM_MARKS, restored) to INSTALLED + 1_000)
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(INSTALLED)).drain())

        assertEquals(listOf("uploadSymptomMarkAwait", "uploadSymptomMarkAwait"), sync.callNames().sorted())
    }

    @Test
    fun `the check closes once no restored row is left, and a later start reads nothing`() = outboxTest {
        val dir = Files.createTempDirectory("no_backup").toFile()
        dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(INSTALLED, dir)).drain())
        assertTrue("the emptied queue wrote the marker", File(dir, "checked").exists())
        sync.calls.clear()
        dayMarks.insertSymptomMark(SymptomMark(id = 12, date = "2026-06-16", notes = "🤧", createdAt = 600))
        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(Long.MAX_VALUE, dir)).drain())

        assertEquals("a marked install reads nothing, whatever the stamps", listOf("uploadSymptomMarkAwait"), sync.callNames())
    }

    @Test
    fun `two superseded restored day marks take the server's copy in Room under their own identity`() = outboxTest {
        val otherId = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = OTHER_DAY, notes = "🤧", createdAt = 500))
        val markId = dayMarks.insertSymptomMark(SymptomMark(id = 70, date = DAY, notes = "vana", createdAt = 600))
        sync.serverCopies = mapOf(
            Triple(ME, SyncedCollection.SYMPTOM_MARKS, otherId) to
                ServerCopy.Symptom(
                    SymptomMark(
                        id = otherId,
                        date = "2026-01-01",
                        notes = "🌧",
                        createdAt = 9_999,
                        stationId = 2,
                        targetUid = "server",
                        updatedAt = SERVER_STAMP
                    )
                ),
            Triple(ME, SyncedCollection.SYMPTOM_MARKS, markId) to
                ServerCopy.Symptom(SymptomMark(id = markId, date = "2026-01-01", notes = "uus", createdAt = 9_999, updatedAt = SERVER_STAMP))
        )
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(INSTALLED)).drain())

        assertEquals("nothing is written remotely", listOf("serverCopy", "serverCopy"), sync.callNames())
        assertEquals(
            SymptomMark(id = otherId, date = OTHER_DAY, notes = "🌧", createdAt = 500, stationId = 2, syncState = SyncState.SYNCED, updatedAt = SERVER_STAMP),
            dao.getSymptomMarkById(otherId)
        )
        assertEquals(
            SymptomMark(id = markId, date = DAY, notes = "uus", createdAt = 600, syncState = SyncState.SYNCED, updatedAt = SERVER_STAMP),
            dao.getSymptomMarkById(markId)
        )
        assertEquals(0, outbox.observePendingCount().first())
    }

    @Test
    fun `a superseded restored diary entry takes the server's symptoms and allergens under this phone's symptom records`() = outboxTest {
        dao.insertSymptom(SymptomRecord(id = 3, nameEt = "Nohu", icon = "🤧"))
        dao.insertSymptom(SymptomRecord(id = 901, nameEt = "Siin tehtud", icon = "🌀", isCustom = true))
        dao.insertSymptom(SymptomRecord(id = 950, nameEt = "Sama nimi", icon = "🌀", isCustom = true))
        val entryId = diaryEntries.insertEntry(DiaryEntry(id = 60, date = DAY, notes = "kevad", createdAt = 500))
        diaryEntries.insertDiarySymptom(DiarySymptom(entryId, 3, severity = 2))
        val server = DiaryEntryWithDetails(
            entry = DiaryEntry(id = entryId, date = DAY, notes = "suvi", overallSeverity = 2, createdAt = 9_999, updatedAt = SERVER_STAMP),
            symptoms = listOf(
                DiarySymptom(entryId, 3, severity = 4),
                DiarySymptom(entryId, 900),
                DiarySymptom(entryId, 901, severity = 1),
                DiarySymptom(entryId, 902)
            ),
            allergens = listOf(AllergenEntry(id = 5, diaryEntryId = entryId, name = "Kask", category = AllergenCategory.OTHER, severity = 4)),
            symptomRecords = listOf(
                SymptomRecord(id = 3, nameEt = "Nohu (server)", icon = "🤧"),
                SymptomRecord(id = 900, nameEt = "Oma", icon = "⭐", isCustom = true),
                SymptomRecord(id = 901, nameEt = "Vanas tehtud", icon = "⭐", isCustom = true),
                SymptomRecord(id = 902, nameEt = " Sama nimi ", icon = "⭐", isCustom = true)
            )
        )
        sync.serverCopies = mapOf(Triple(ME, SyncedCollection.DIARY_ENTRIES, entryId) to ServerCopy.Diary(server))
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(INSTALLED)).drain())

        assertEquals(listOf("serverCopy"), sync.callNames())
        assertEquals(
            DiaryEntry(id = entryId, date = DAY, notes = "suvi", overallSeverity = 2, createdAt = 500, syncState = SyncState.SYNCED, updatedAt = SERVER_STAMP),
            dao.getEntryById(entryId)
        )
        val records = dao.getAllSymptomsOnce()
        val minted = records.single { it.nameEt == "Vanas tehtud" }
        assertTrue("a custom id taken here by another symptom is minted afresh", minted.id !in setOf(900L, 901L, 902L, 950L))
        assertEquals(
            "a built-in by id, a missing record under its own id, a clash re-minted, a same-named record reused",
            listOf(3L to 4, 900L to null, minted.id to 1, 950L to null).sortedBy { it.first },
            dao.getDiarySymptomsForEntry(entryId).map { it.symptomId to it.severity }.sortedBy { it.first }
        )
        assertEquals(listOf("Kask" to 4), dao.getAllergensForEntryOnce(entryId).map { it.name to it.severity })
        assertEquals("a record this phone has is kept", "Nohu", records.single { it.id == 3L }.nameEt)
        assertEquals(SymptomRecord(id = 900, nameEt = "Oma", icon = "⭐", isCustom = true), records.single { it.id == 900L })
        assertEquals("Siin tehtud", records.single { it.id == 901L }.nameEt)
        assertEquals(0, outbox.observePendingCount().first())
    }

    @Test
    fun `a superseded restored diary entry naming a symptom with no record anywhere is only marked synced`() = outboxTest {
        dao.insertSymptom(SymptomRecord(id = 3, nameEt = "Nohu", icon = "🤧"))
        val entryId = diaryEntries.insertEntry(DiaryEntry(id = 60, date = DAY, notes = "kevad", createdAt = 500))
        diaryEntries.insertDiarySymptom(DiarySymptom(entryId, 3, severity = 2))
        val restored = dao.getEntryById(entryId)!!
        val server = DiaryEntryWithDetails(
            entry = DiaryEntry(id = entryId, date = DAY, notes = "suvi", updatedAt = SERVER_STAMP),
            symptoms = listOf(DiarySymptom(entryId, 3, severity = 4), DiarySymptom(entryId, 777)),
            allergens = emptyList()
        )
        sync.serverCopies = mapOf(Triple(ME, SyncedCollection.DIARY_ENTRIES, entryId) to ServerCopy.Diary(server))
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(INSTALLED)).drain())

        assertEquals(listOf("serverCopy"), sync.callNames())
        assertEquals(restored.copy(syncState = SyncState.SYNCED), dao.getEntryById(entryId))
        assertEquals(listOf(3L to 2), dao.getDiarySymptomsForEntry(entryId).map { it.symptomId to it.severity })
    }

    @Test
    fun `superseded restored medication rows take the server's copy and keep their medication, remote id and course`() = outboxTest {
        val record = medications.insertMedicationWithFreshId(MedicationRecord(id = 40, name = "Oma", isCustom = true, createdAt = 500))
        medications.insertMedicationEntryWithFreshId(MedicationEntry(id = 50, medicationId = 40, startDate = DAY, remoteId = 77, createdAt = 500))
        medications.insertMedicationTakenLog(MedicationTakenLog(medicationEntryId = 50, date = DAY, takenAt = 900, takenByUid = ME))
        val log = dao.getMedicationTakenLogForDate(50, DAY, null)!!
        val restoredCourse = dao.getMedicationEntry(50)!!
        val factId = medicationTakenFactId(77, DAY)
        sync.serverCopies = mapOf(
            Triple(ME, SyncedCollection.MEDICATION_RECORDS, record.id) to ServerCopy.Record(
                MedicationRecord(
                    id = record.id,
                    name = "Oma 2",
                    dosage = "5 mg",
                    isCustom = false,
                    targetUid = "server",
                    createdAt = 9_999,
                    updatedAt = SERVER_STAMP
                )
            ),
            Triple(ME, SyncedCollection.MEDICATION_ENTRIES, 77L) to ServerCopy.Course(
                MedicationEntry(
                    id = 77,
                    medicationId = 4_000,
                    startDate = DAY,
                    notes = "uus",
                    reminderEnabled = true,
                    reminderTime = "08:30",
                    remoteId = 77,
                    createdAt = 9_999,
                    updatedAt = SERVER_STAMP
                )
            ),
            Triple(ME, SyncedCollection.MEDICATION_TAKEN_LOGS, factId) to ServerCopy.Taken(
                MedicationTakenLog(id = factId, medicationEntryId = 77, date = DAY, takenAt = 1_500, takenByUid = "other", updatedAt = SERVER_STAMP)
            )
        )
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher(restoreCheck = openRestoreCheck(INSTALLED)).drain())

        assertEquals(listOf("serverCopy", "serverCopy", "serverCopy"), sync.callNames())
        assertEquals(
            MedicationRecord(
                id = record.id,
                name = "Oma 2",
                dosage = "5 mg",
                isCustom = true,
                createdAt = 500,
                syncState = SyncState.SYNCED,
                updatedAt = SERVER_STAMP
            ),
            dao.getMedicationRecord(record.id)
        )
        assertEquals(
            MedicationEntry(
                id = 50,
                medicationId = 40,
                startDate = DAY,
                notes = "uus",
                reminderEnabled = true,
                reminderTime = "08:30",
                remoteId = 77,
                createdAt = 500,
                syncState = SyncState.SYNCED,
                updatedAt = SERVER_STAMP
            ),
            dao.getMedicationEntry(50)
        )
        assertEquals(
            log.copy(takenAt = 1_500, takenByUid = "other", syncState = SyncState.SYNCED, updatedAt = SERVER_STAMP),
            dao.getMedicationTakenLogById(log.id)
        )
        assertEquals(0, outbox.observePendingCount().first())
        assertEquals(
            "the restored course's alarm is replaced by the adopted one's",
            listOf(
                FakeMedicationReminderScheduler.Call.CancelEntry(restoredCourse),
                FakeMedicationReminderScheduler.Call.Schedule(dao.getMedicationEntry(50)!!, "Oma 2", "", isCustom = true)
            ),
            reminders.calls
        )
    }

    @Test
    fun `a flush that supersedes the last restored row reads the queue again and closes the check`() = outboxTest {
        val dir = Files.createTempDirectory("no_backup").toFile()
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        sync.serverCopies = mapOf(
            Triple(ME, SyncedCollection.SYMPTOM_MARKS, id) to ServerCopy.Symptom(SymptomMark(id = id, date = DAY, notes = "🌧", updatedAt = SERVER_STAMP))
        )
        sync.currentUid.value = ME

        flusher(restoreCheck = openRestoreCheck(INSTALLED, dir)).flushOutbox().join()
        assertEquals("🌧", dao.getSymptomMarkById(id)!!.notes)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
        advanceUntilIdle()

        assertTrue("the read after the supersede wrote the marker", File(dir, "checked").exists())
        assertEquals("nothing was written remotely", listOf("serverCopy"), sync.callNames())
    }

    @Test
    fun `a restored row written again while its server copy was read keeps the new write and sends it`() = outboxTest {
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        sync.serverCopies = mapOf(
            Triple(ME, SyncedCollection.SYMPTOM_MARKS, id) to ServerCopy.Symptom(SymptomMark(id = id, date = DAY, notes = "🌧", updatedAt = SERVER_STAMP))
        )
        val editingFirst = object : IOutboxRepository by outbox {
            override suspend fun adoptServerCopy(row: OutboxRow, copy: ServerCopy): Boolean {
                clock = INSTALLED + 1
                dayMarks.updateSymptomMark(dao.getSymptomMarkById(id)!!.copy(notes = "🌸"))
                return outbox.adoptServerCopy(row, copy)
            }
        }
        sync.currentUid.value = ME

        assertEquals(DrainResult.CLEAR, flusher(editingFirst, openRestoreCheck(INSTALLED)).drain())

        assertEquals(listOf("serverCopy", "uploadSymptomMarkAwait"), sync.callNames())
        val stored = dao.getSymptomMarkById(id)!!
        assertEquals("🌸" to SyncState.SYNCED, stored.notes to stored.syncState)
    }

    @Test
    fun `a pass while an account deletion runs writes nothing, and the end of a deletion that kept the account sends the rows`() = outboxTest {
        sync.currentUid.value = ME
        val flusher = flusher()
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        val release = deletion()

        flusher.flushOutbox().join()
        assertEquals("the worker leaves the rows", DrainResult.LEFT, flusher.drain())
        runCurrent()
        assertEquals(emptyList<FakeSyncRoles.Call>(), sync.calls)
        assertEquals(listOf("Symptom" to id), pending())

        release.complete(Unit)
        runCurrent()
        assertEquals(1, sent("uploadSymptomMarkAwait").size)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
    }

    @Test
    fun `a deletion that starts after the pass read the queue stops the write the pass had not made yet`() = outboxTest {
        sync.currentUid.value = ME
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        var release: CompletableDeferred<Unit>? = null
        val deletionStartsBeforeTheWrite = object : IOutboxRepository by outbox {
            override suspend fun isUnchanged(row: OutboxRow): Boolean {
                if (release == null) release = deletion()
                return outbox.isUnchanged(row)
            }
        }
        val flusher = flusher(deletionStartsBeforeTheWrite)

        assertEquals("the worker leaves the row", DrainResult.LEFT, flusher.drain())
        runCurrent()
        assertTrue(sync.calls.isEmpty())
        assertEquals(listOf("Symptom" to id), pending())

        release!!.complete(Unit)
        runCurrent()
        assertEquals("sent once the deletion ended with the account kept", 1, sent("uploadSymptomMarkAwait").size)
    }

    @Test
    fun `a deletion waits for a send in flight, and its row is marked before the deletion reads`() = outboxTest {
        sync.currentUid.value = ME
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        val server = CompletableDeferred<Unit>()
        sync.duringAwait = { server.await() }
        val flush = flusher().flushOutbox()
        runCurrent()
        assertEquals(1, sent("uploadSymptomMarkAwait").size)

        var syncStateAtRead: SyncState? = null
        val deletion = backgroundScope.async {
            guard.runIfFree(false) {
                guard.awaitWritesBeforeReading {}
                syncStateAtRead = dao.getSymptomMarkById(id)!!.syncState
                true
            }
        }
        advanceTimeBy(5.seconds)
        assertEquals("still waiting for the send", null, syncStateAtRead)
        server.complete(Unit)
        flush.join()
        assertTrue(deletion.await())
        assertEquals(SyncState.SYNCED, syncStateAtRead)
    }

    @Test
    fun `after a deletion whose local wipe failed no row goes to the next account in this process`() = outboxTest {
        dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        deletion(finish = true, wipeFailed = true).complete(Unit)
        runCurrent()
        sync.currentUid.value = "new-anonymous"
        val flusher = flusher()
        flusher.start()
        runCurrent()

        flusher.flushOutbox().join()
        assertEquals(DrainResult.LEFT, flusher.drain())
        runCurrent()
        assertEquals(emptyList<FakeSyncRoles.Call>(), sync.calls)
        assertEquals(1, pending().size)
    }

    @Test
    fun `the rows a failed account deletion queued again go out once it releases the guard`() = outboxTest {
        sync.currentUid.value = ME
        val flusher = flusher()
        flusher.start()
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        runCurrent()
        assertEquals(emptyList<Pair<String, Long>>(), pending())
        sync.calls.clear()
        val release = deletion()
        runCurrent()

        assertEquals(setOf(id), outbox.requeueSyncedRecords(null, SyncedCollection.SYMPTOM_MARKS, setOf(id)))
        runCurrent()
        assertEquals("nothing is sent while the deletion runs", emptyList<FakeSyncRoles.Call>(), sync.calls)

        release.complete(Unit)
        runCurrent()
        assertEquals(1, sent("uploadSymptomMarkAwait").size)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
    }

    @Test
    fun `an upload acknowledged while an account deletion runs leaves its row pending`() = outboxTest {
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        flusher().start()
        runCurrent()
        val release = deletion()

        sync.uploaded.emit(SentRecord.Symptom(dao.getSymptomMarkById(id)!!))
        runCurrent()

        assertEquals("the deletion may have queued it again before deleting its document", listOf("Symptom" to id), pending())
        release.complete(Unit)
    }

    @Test
    fun `a row sent again after a failed deletion is no longer taken for that deletion's delete`() = outboxTest {
        sync.currentUid.value = ME
        sync.dependents.value = listOf(DependentPerson(DEP, "Isa", "👴", 0))
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        dayMarks.insertSymptomMark(SymptomMark(id = 12, date = "2026-06-16", notes = "🤧", createdAt = 600, targetUid = DEP))
        guard.deletedDocuments.deleting(
            listOf("marks/$ME/symptomMarks/$id", "marks/$ME/dependents/$DEP/symptomMarks/12", "marks/$ME/diaryEntries/$id")
        )

        assertEquals(DrainResult.CLEAR, flusher().drain())

        assertFalse("its document is on the server again", guard.deletedDocuments.has(ME, "symptomMarks", id))
        assertFalse("a dependent's row by the dependent's id", guard.deletedDocuments.has(DEP, "symptomMarks", 12L))
        assertTrue("another collection's document under the same id stays recorded", guard.deletedDocuments.has(ME, "diaryEntries", id))
    }

    @Test
    fun `a confirmed live upload forgets no record - an ack processed late may be of a write the deletion deleted`() = outboxTest {
        sync.currentUid.value = ME
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        flusher().start()
        runCurrent()
        assertEquals("sent and synced", emptyList<Pair<String, Long>>(), pending())
        guard.deletedDocuments.deleting(listOf("marks/$ME/symptomMarks/$id"))
        val release = deletion()
        runCurrent()
        sync.uploaded.emit(SentRecord.Symptom(dao.getSymptomMarkById(id)!!))
        runCurrent()
        assertTrue("while a deletion runs the upload may be of a document it deletes", guard.deletedDocuments.has(ME, "symptomMarks", id))
        release.complete(Unit)
        runCurrent()

        sync.uploaded.emit(SentRecord.Symptom(dao.getSymptomMarkById(id)!!))
        runCurrent()

        assertTrue("only the outbox's own send forgets it", guard.deletedDocuments.has(ME, "symptomMarks", id))
    }

    @Test
    fun `a row left PENDING while a deletion ran, by a live write the guard refused, goes when a deletion that kept the account ends`() = outboxTest {
        sync.currentUid.value = ME
        val flusher = flusher()
        flusher.start()
        runCurrent()
        val release = deletion()
        val id = dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        runCurrent()
        assertTrue(sync.calls.isEmpty())

        release.complete(Unit)
        runCurrent()
        assertEquals(1, sent("uploadSymptomMarkAwait").size)
        assertEquals(emptyList<Pair<String, Long>>(), pending())
        assertEquals(id, dao.getSymptomMarkById(id)!!.id)
    }

    @Test
    fun `after a deletion whose wipe succeeded the next account's rows go as usual`() = outboxTest {
        deletion(finish = true).complete(Unit)
        runCurrent()
        sync.currentUid.value = "new-anonymous"
        dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))

        assertEquals(DrainResult.CLEAR, flusher().drain())
        assertEquals(1, sent("uploadSymptomMarkAwait").size)
    }

    private fun TestScope.restartAfterDeletion(phase: AccountDeletionMarker.Phase, finish: suspend () -> Unit) {
        val marker = AccountDeletionMarker(Files.createTempDirectory("marker").toFile().resolve(AccountDeletionMarker.FILE_NAME).path)
        marker.write(phase, ME)
        guard = AccountDeletionGuard(marker)
        assertTrue(guard.finishInterrupted(backgroundScope, {}) { finish() })
    }

    @Test
    fun `after a restart the deleted account's pending rows are wiped before the queue sends, and the next account's rows go`() = outboxTest {
        dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        val wipe = CompletableDeferred<Unit>()
        restartAfterDeletion(AccountDeletionMarker.Phase.LOCAL) {
            wipe.await()
            LocalDataWipeImpl(dao).clearAllUserData()
            guard.localWiped(ME)
            guard.markers.finished()
        }
        sync.currentUid.value = "new-anonymous"
        val flusher = flusher()
        flusher.start()
        runCurrent()
        flusher.flushOutbox().join()
        assertEquals(DrainResult.LEFT, flusher.drain())
        runCurrent()
        assertEquals("nothing while the start finishes the deletion", emptyList<FakeSyncRoles.Call>(), sync.calls)

        wipe.complete(Unit)
        advanceUntilIdle()
        assertEquals(emptyList<FakeSyncRoles.Call>(), sync.calls)
        assertEquals(emptyList<Pair<String, Long>>(), pending())

        val next = dayMarks.insertSymptomMark(SymptomMark(id = 12, date = DAY, notes = "🌸", createdAt = 600))
        assertEquals(DrainResult.CLEAR, flusher.drain())
        assertEquals(listOf(next), sent("uploadSymptomMarkAwait").map { (it.args.last() as SymptomMark).id })
    }

    @Test
    fun `after a restart whose wipe fails again no row of the deleted account goes to the next one`() = outboxTest {
        dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY, notes = "🤧", createdAt = 500))
        restartAfterDeletion(AccountDeletionMarker.Phase.LOCAL) { guard.localWipeFailed() }
        runCurrent()
        assertFalse(guard.running.value)
        sync.currentUid.value = "new-anonymous"
        val flusher = flusher()
        flusher.start()
        runCurrent()

        flusher.flushOutbox().join()
        assertEquals(DrainResult.LEFT, flusher.drain())
        advanceUntilIdle()
        assertEquals(emptyList<FakeSyncRoles.Call>(), sync.calls)
        assertEquals(1, pending().size)
    }

    private companion object {
        const val ME = "me"
        const val CHILD = "kid"
        const val DEP = "dep1"
        const val DAY = "2026-06-15"
        const val OTHER_DAY = "2026-06-17"
        const val INSTALLED = 10_000L
        const val SERVER_STAMP = 5_000L
    }
}
