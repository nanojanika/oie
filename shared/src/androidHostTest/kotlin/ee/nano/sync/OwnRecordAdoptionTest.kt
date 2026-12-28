package ee.nano.sync

import android.util.Log
import com.google.firebase.firestore.FieldValue
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.OwnAdoption
import ee.nano.domain.model.OwnMarkIdentity
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.TestClock
import ee.nano.util.DefaultClock
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart.UNDISPATCHED
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OwnRecordAdoptionTest {

    @get:Rule
    val appLog = AppLogRule()

    private val scope = TestScope(UnconfinedTestDispatcher())
    private val fake = FakeFirestore()
    private val hasParents = MutableStateFlow(true)
    private val install = object : InstallRecord {
        override val installId = "this-phone"
        private var registered: String? = null
        override fun registeredOn() = registered
        override fun markRegistered(value: String) { registered = value }
    }
    private val listeners = FirestoreListenerManager()
    private val mirror = OwnMirror(DiarySyncManager(scope, {}) {}, MedicationSyncManager(scope, DefaultClock(), {}) {})
    private val own = OwnRecordsListeners(
        scope,
        listeners,
        { fake.db },
        mirror,
        OwnInstall(install, TestClock("${TODAY}T09:00:00Z")),
        OwnRecordsListeners.linkedParents(MutableStateFlow(true), hasParents)
    )
    private val cleanups = FakePendingCleanupRepository()
    private val wipe = FakeLocalDataWipe()

    @Before
    fun setup() {
        mockkStatic(FieldValue::class)
        every { FieldValue.serverTimestamp() } returns mockk()
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
    }

    @After
    fun tearDown() = unmockkStatic(Log::class, FieldValue::class)

    private fun adoption(wipe: ILocalDataWipe = this.wipe, guard: AccountDeletionGuard = AccountDeletionGuard()) =
        OwnRecordAdoption(scope, own, mirror, cleanups, wipe, Mutex(), guard)

    private fun marks() = wipe.adopted.filterIsInstance<SymptomMark>().map { it.id to it.updatedAt }

    @Test
    fun `a parent's day marks reach Room from the cache list too - each once per stamp`() {
        adoption()
        own.start(UID, TODAY)
        fake.seed("$MARKS/1", mapOf("date" to "2026-10-17", "createdAt" to 1L, "updatedAt" to 10L))

        fake.emit(MARKS, fromCache = true)
        fake.emit(MARKS)
        assertEquals(listOf(1L to 10L), marks())

        fake.seed("$MARKS/3", mapOf("date" to "2026-10-18", "createdAt" to 3L, "updatedAt" to 30L))
        fake.emit(MARKS)
        fake.seed("$MARKS/1", mapOf("date" to "2026-10-17", "createdAt" to 1L, "updatedAt" to 11L))
        fake.emit(MARKS)
        assertEquals(listOf(1L to 10L, 3L to 30L, 1L to 11L), marks())
    }

    @Test
    fun `nothing is adopted while an account deletion runs - all of it once the guard is released`() {
        val guard = AccountDeletionGuard()
        adoption(guard = guard)
        val release = CompletableDeferred<Unit>()
        val deletion = scope.launch {
            guard.runIfFree(false) {
                release.await()
                false
            }
        }
        own.start(UID, TODAY)
        fake.seed("$MARKS/1", mapOf("date" to "2026-10-17", "createdAt" to 1L, "updatedAt" to 10L))

        fake.emit(MARKS)
        assertTrue("a row adopted now would be neither re-queued nor kept by the deletion", wipe.adopted.isEmpty())

        release.complete(Unit)
        scope.testScheduler.runCurrent()
        assertTrue(deletion.isCompleted)
        assertEquals("adopted once the guard is released", listOf(1L to 10L), marks())
    }

    @Test
    fun `an adoption pass a deletion overtakes stops before its next write`() {
        val guard = AccountDeletionGuard()
        val release = CompletableDeferred<Unit>()
        var deletion: Job? = null
        wipe.adoption = {
            if (deletion == null) {
                deletion = scope.launch(start = UNDISPATCHED) {
                    guard.runIfFree(false) {
                        release.await()
                        false
                    }
                }
            }
            OwnAdoption.WROTE
        }
        adoption(guard = guard)
        own.start(UID, TODAY)
        fake.seed("$MARKS/1", mapOf("date" to "2026-10-17", "createdAt" to 1L, "updatedAt" to 10L))
        fake.seed("$MARKS/2", mapOf("date" to "2026-10-18", "createdAt" to 2L, "updatedAt" to 20L))

        fake.emit(MARKS)
        assertEquals(listOf(1L to 10L), marks())

        release.complete(Unit)
        scope.testScheduler.runCurrent()
        assertEquals(listOf(1L to 10L, 2L to 20L), marks())
    }

    @Test
    fun `a pass stopped by a deletion that already ended runs again`() {
        val guard = AccountDeletionGuard()
        var deleted = false
        wipe.adoption = {
            if (!deleted) {
                deleted = true
                scope.launch(start = UNDISPATCHED) { guard.runIfFree(false) { false } }
            }
            OwnAdoption.WROTE
        }
        adoption(guard = guard)
        own.start(UID, TODAY)
        fake.seed("$MARKS/1", mapOf("date" to "2026-10-17", "createdAt" to 1L, "updatedAt" to 10L))
        fake.seed("$MARKS/2", mapOf("date" to "2026-10-18", "createdAt" to 2L, "updatedAt" to 20L))

        fake.emit(MARKS)
        scope.testScheduler.runCurrent()

        assertEquals(listOf(1L to 10L, 2L to 20L), marks())
    }

    @Test
    fun `a record deleted here and still queued is not brought back - a skipped one is tried again`() {
        adoption()
        runBlocking { cleanups.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK, 1L, null, 50L)) }
        wipe.adoption = { if ((it as SymptomMark).id == 2L) OwnAdoption.SKIPPED else OwnAdoption.WROTE }
        own.start(UID, TODAY)
        fake.seed("$MARKS/1", mapOf("date" to "2026-10-17", "createdAt" to 1L, "updatedAt" to 10L))
        fake.seed("$MARKS/2", mapOf("date" to "2026-10-18", "createdAt" to 2L, "updatedAt" to 20L))

        fake.emit(MARKS)
        assertEquals(listOf(2L to 20L), marks())

        wipe.adoption = { OwnAdoption.WROTE }
        fake.seed("$MARKS/3", mapOf("date" to "2026-10-19", "createdAt" to 3L, "updatedAt" to 30L))
        fake.emit(MARKS)
        assertEquals(listOf(2L to 20L, 2L to 20L, 3L to 30L), marks())
    }

    @Test
    fun `nothing is adopted once the listening has ended - and a failed write is tried at the next list`() {
        var fail = true
        val failing = object : ILocalDataWipe by wipe {
            override suspend fun adoptOwnSymptomMark(server: SymptomMark): OwnAdoption =
                if (fail) {
                    fail = false
                    error("database locked")
                } else {
                    wipe.adoptOwnSymptomMark(server)
                }
        }
        adoption(failing)
        own.start(UID, TODAY)
        fake.seed("$MARKS/1", mapOf("date" to "2026-10-17", "createdAt" to 1L, "updatedAt" to 10L))
        fake.emit(MARKS)
        assertTrue(wipe.adopted.isEmpty())
        fake.seed("$MARKS/2", mapOf("date" to "2026-10-18", "createdAt" to 2L, "updatedAt" to 20L))
        fake.emit(MARKS)
        assertEquals(listOf(1L to 10L, 2L to 20L), marks())

        hasParents.value = false
        fake.emit("users/$UID/devices")
        assertEquals(false, own.listened.value)
        runBlocking { OwnRecordAdoption(scope, own, mirror, cleanups, wipe, Mutex()).adopt() }
        assertEquals("no listening: nothing more", listOf(1L to 10L, 2L to 20L), marks())
    }

    @Test
    fun `a parent's course without a reminder and its taken dose reach Room - the dose once its course is listed - 6_11`() {
        adoption()
        own.start(UID, TODAY)
        fake.seed("$LOGS/77", mapOf("medicationEntryId" to 9L, "date" to "2026-10-20", "updatedAt" to 90L))
        fake.emit(LOGS)
        assertTrue("its course not delivered yet", wipe.adopted.isEmpty())

        fake.seed("$COURSES/9", mapOf("medicationId" to 5L, "startDate" to "2026-10-01", "createdAt" to 9L, "updatedAt" to 9L))
        fake.emit(COURSES)

        assertEquals(
            listOf("course 9", "dose 77 of 9 on 2026-10-20"),
            wipe.adopted.map {
                when (it) {
                    is MedicationEntry -> "course ${it.id}"
                    is MedicationTakenLog -> "dose ${it.id} of ${it.medicationEntryId} on ${it.date}"
                    else -> it.toString()
                }
            }
        )
    }

    @Test
    fun `records kept from a parent stay after a failed account deletion deleted their documents - another install's deletion still goes`() {
        val accountDeletion = AccountDeletionDocuments()
        val lock = Mutex()
        OwnRecordAdoption(scope, own, mirror, cleanups, wipe, lock)
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), lock, OwnSweepHolds(accountDeletion) { false })
        own.start(UID, TODAY)
        fake.seed("$MARKS/1", mapOf("date" to "2026-10-17", "createdAt" to 1L, "updatedAt" to 10L))
        fake.seed("$MARKS/2", mapOf("date" to "2026-10-18", "createdAt" to 2L, "updatedAt" to 20L))
        fake.seed("$COURSES/9", mapOf("medicationId" to 5L, "startDate" to "2026-10-01", "createdAt" to 9L, "updatedAt" to 9L))
        fake.seed("$LOGS/77", mapOf("medicationEntryId" to 9L, "date" to "2026-10-20", "updatedAt" to 90L))
        fake.emit(MARKS)
        fake.emit(COURSES)
        fake.emit(LOGS)
        val kept = wipe.adopted.toList()
        assertEquals("the parent's marks, course and dose are in Room", 4, kept.size)

        accountDeletion.deleting(listOf("$MARKS/1", "$COURSES/9", "$LOGS/77"))
        listOf("$MARKS/1", "$MARKS/2", "$COURSES/9", "$LOGS/77").forEach(fake::remove)
        fake.emit(MARKS)
        fake.emit(COURSES)
        fake.emit(LOGS)

        assertEquals("only the other install's deletion is swept", listOf(listOf(OwnMarkIdentity(2L, "2026-10-18", 2L))), wipe.ownDeletions)
        assertEquals("nothing adopted again", kept, wipe.adopted)
    }

    private companion object {
        const val UID = "u1"
        const val TODAY = "2026-10-24"
        const val MARKS = "marks/$UID/symptomMarks"
        const val COURSES = "marks/$UID/medicationEntries"
        const val LOGS = "marks/$UID/medicationTakenLogs"
    }
}
