package ee.nano.sync

import android.util.Log
import ee.nano.util.DefaultClock
import com.google.firebase.firestore.FieldValue
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.TestClock
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SweptOwnRecord
import ee.nano.domain.model.OwnMarkIdentity
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.domain.model.SyncState
import ee.nano.domain.repository.ILocalDataWipe
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import ee.nano.testsupport.FakeMedicationReminderScheduler
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class OwnRecordsListenersTest {

    @get:Rule
    val appLog = AppLogRule()

    private val scope = TestScope(UnconfinedTestDispatcher())
    private val fake = FakeFirestore()
    private val parentsSettled = MutableStateFlow(true)
    private val hasParents = MutableStateFlow(true)
    private val install = object : InstallRecord {
        override val installId = "this-phone"
        private var registered: String? = null
        override fun registeredOn() = registered
        override fun markRegistered(value: String) { registered = value }
    }
    private val listeners = FirestoreListenerManager()
    private val clock = TestClock("${TODAY}T09:00:00Z")
    private val own = OwnRecordsListeners(
        scope,
        listeners,
        { fake.db },
        OwnMirror(DiarySyncManager(scope, {}) {}, MedicationSyncManager(scope, DefaultClock(), {}) {}),
        OwnInstall(install, clock),
        OwnRecordsListeners.linkedParents(parentsSettled, hasParents)
    )

    @Before
    fun setup() {
        mockkStatic(FieldValue::class)
        every { FieldValue.serverTimestamp() } returns mockk()
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
    }

    @After
    fun tearDown() = unmockkStatic(Log::class, FieldValue::class)

    @Test
    fun `a reason known before sign-in registers nothing until the session starts`() {
        own.reattach(UID)
        assertTrue(fake.activeListenerPaths.isEmpty())
        assertEquals("not known for a session yet", null, own.listened.value)

        own.start(UID, TODAY)

        assertEquals(true, own.listened.value)
        assertEquals((MARK_COLLECTIONS.map { "marks/$UID/$it" } + "users/$UID/devices").toSet(), fake.activeListenerPaths.toSet())
        assertEquals("registered for the day once the server took it", "$UID@$TODAY", install.registeredOn())
    }

    @Test
    fun `an ended session's waiting retries are cancelled and register nothing`() {
        own.start(UID, TODAY)
        fake.emitError("marks/$UID/symptomMarks", FakeFirestore.permissionDenied())
        own.reset()
        listeners.resetAll()
        own.retry(givenUpOnly = false)
        scope.testScheduler.advanceTimeBy(ListenerRetry.MAX_DELAY_MS)
        scope.testScheduler.runCurrent()

        assertTrue(fake.activeListenerPaths.isEmpty())
        assertEquals(null, own.listened.value)
    }

    @Test
    fun `each own collection is published as one value, its ids with their source, and gone on an error`() {
        own.start(UID, TODAY)
        fake.seed("marks/$UID/medicationEntries/1", mapOf("medicationId" to 1L, "startDate" to "2026-10-01"))
        fake.emit("marks/$UID/medicationEntries", fromCache = true)
        assertEquals(setOf(1L) to false, own.collections.value["medicationEntries"]?.let { it.ids to it.fromServer })
        fake.seed("marks/$UID/medicationEntries/2", mapOf("medicationId" to 1L, "startDate" to "2026-10-02"))
        fake.emit("marks/$UID/medicationEntries")
        assertEquals(setOf(1L, 2L) to true, own.collections.value["medicationEntries"]?.let { it.ids to it.fromServer })
        assertEquals("each document with its identity", setOf(1L, 2L), own.collections.value["medicationEntries"]?.identities?.map { it.docId }?.toSet())

        fake.emitError("marks/$UID/medicationEntries", FakeFirestore.permissionDenied())
        assertEquals(null, own.collections.value["medicationEntries"])
    }

    @Test
    fun `a document seen and then missing from a server snapshot is deleted from Room, nothing else is`() {
        val wipe = FakeLocalDataWipe()
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds { false })
        own.start(UID, TODAY)
        fake.seed("marks/$UID/symptomMarks/1", mapOf("date" to "2026-10-01", "createdAt" to 1L))
        fake.seed("marks/$UID/symptomMarks/2", mapOf("date" to "2026-10-02", "createdAt" to 2L))

        fake.emit("marks/$UID/symptomMarks")
        assertTrue(wipe.ownDeletions.isEmpty())

        fake.remove("marks/$UID/symptomMarks/2")
        fake.emit("marks/$UID/symptomMarks", fromCache = true)
        assertTrue(wipe.ownDeletions.isEmpty())

        fake.seed("marks/$UID/symptomMarks/3", mapOf("date" to "2026-10-03", "createdAt" to 3L))
        fake.emit("marks/$UID/symptomMarks")
        assertEquals(listOf(listOf(OwnMarkIdentity(2L, "2026-10-02", 2L))), wipe.ownDeletions)

        fake.remove("marks/$UID/symptomMarks/3")
        fake.emit("marks/$UID/symptomMarks")
        assertEquals(listOf(listOf(OwnMarkIdentity(2L, "2026-10-02", 2L)), listOf(OwnMarkIdentity(3L, "2026-10-03", 3L))), wipe.ownDeletions)
    }

    @Test
    fun `a removal the account deletion made is not swept and stays dropped, another install's meanwhile is`() {
        val wipe = FakeLocalDataWipe()
        val accountDeletion = AccountDeletionDocuments()
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds(accountDeletion) { false })
        own.start(UID, TODAY)
        fake.seed("marks/$UID/symptomMarks/1", mapOf("date" to "2026-10-01", "createdAt" to 1L))
        fake.seed("marks/$UID/symptomMarks/2", mapOf("date" to "2026-10-02", "createdAt" to 2L))
        fake.emit("marks/$UID/symptomMarks")

        accountDeletion.deleting(listOf("marks/$UID/symptomMarks/1", "users/$UID/messages/1"))
        fake.remove("marks/$UID/symptomMarks/1")
        fake.remove("marks/$UID/symptomMarks/2")
        fake.emit("marks/$UID/symptomMarks")
        fake.seed("marks/$UID/symptomMarks/3", mapOf("date" to "2026-10-03", "createdAt" to 3L))
        fake.emit("marks/$UID/symptomMarks")

        assertEquals(listOf(listOf(OwnMarkIdentity(2L, "2026-10-02", 2L))), wipe.ownDeletions)
    }

    @Test
    fun `a removal of a document sent again after the failed deletion is swept as another install's`() {
        val wipe = FakeLocalDataWipe()
        val accountDeletion = AccountDeletionDocuments()
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds(accountDeletion) { false })
        own.start(UID, TODAY)
        accountDeletion.deleting(listOf("marks/$UID/symptomMarks/1"))
        fake.seed("marks/$UID/symptomMarks/1", mapOf("date" to "2026-10-01", "createdAt" to 1L))
        fake.emit("marks/$UID/symptomMarks")
        accountDeletion.sent(UID, "symptomMarks", 1L)
        fake.remove("marks/$UID/symptomMarks/1")
        fake.emit("marks/$UID/symptomMarks")

        assertEquals(listOf(listOf(OwnMarkIdentity(1L, "2026-10-01", 1L))), wipe.ownDeletions)
    }

    @Test
    fun `the Room check keeps an adopted course the account deletion deleted`() {
        val repo = FakeMedicationRepository()
        val accountDeletion = AccountDeletionDocuments()
        OwnDeletionSweep(
            scope,
            own,
            FakeLocalDataWipe(medications = repo),
            FakeMedicationReminderScheduler(),
            Mutex(),
            OwnSweepHolds(accountDeletion) { false }
        )
        val deletedByAccount = repo.course(id = 501, remoteId = 9)
        repo.course(id = 502, remoteId = 10)
        accountDeletion.deleting(listOf("$COURSES/9"))
        fake.seed("$COURSES/14", courseDoc(14))
        own.start(UID, TODAY)
        fake.emit(COURSES)

        assertEquals("only the course the account deletion deleted is left", listOf(deletedByAccount.id), repo.entries.map { it.id })
    }

    @Test
    fun `documents another account's deletion recorded never keep this account's rows`() {
        val wipe = FakeLocalDataWipe()
        val accountDeletion = AccountDeletionDocuments()
        accountDeletion.deleting(listOf("marks/deleted-uid/symptomMarks/1"))
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds(accountDeletion) { false })
        own.start(UID, TODAY)
        fake.seed("marks/$UID/symptomMarks/1", mapOf("date" to "2026-10-01", "createdAt" to 1L))
        fake.emit("marks/$UID/symptomMarks")
        fake.remove("marks/$UID/symptomMarks/1")
        fake.emit("marks/$UID/symptomMarks")

        assertEquals(listOf(listOf(OwnMarkIdentity(1L, "2026-10-01", 1L))), wipe.ownDeletions)
    }

    @Test
    fun `the sweep re-reads the list, so a document back by then or a session ended deletes nothing`() {
        val wipe = FakeLocalDataWipe()
        val sweepScope = TestScope(StandardTestDispatcher(scope.testScheduler))
        OwnDeletionSweep(sweepScope, own, wipe, FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds { false })
        own.start(UID, TODAY)
        fake.seed("marks/$UID/symptomMarks/7", mapOf("date" to "2026-10-01", "icon" to "x"))
        fake.emit("marks/$UID/symptomMarks", fromCache = true)
        fake.remove("marks/$UID/symptomMarks/7")
        fake.emit("marks/$UID/symptomMarks")
        fake.seed("marks/$UID/symptomMarks/7", mapOf("date" to "2026-10-01", "icon" to "x"))
        fake.emit("marks/$UID/symptomMarks")
        sweepScope.testScheduler.runCurrent()
        assertTrue("back before the sweep ran", wipe.ownDeletions.isEmpty())

        fake.remove("marks/$UID/symptomMarks/7")
        fake.emit("marks/$UID/symptomMarks")
        own.reset()
        sweepScope.testScheduler.runCurrent()
        assertTrue("the session ended", wipe.ownDeletions.isEmpty())
    }

    @Test
    fun `a link snapshot finding the listeners live keeps their comparison, so a later deletion still reaches the sweep`() {
        val wipe = FakeLocalDataWipe()
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds { false })
        own.start(UID, TODAY)
        fake.seed("marks/$UID/symptomMarks/4", mapOf("date" to "2026-10-04", "createdAt" to 4L))
        fake.emit("marks/$UID/symptomMarks", fromCache = true)

        own.reattach(UID)
        fake.remove("marks/$UID/symptomMarks/4")
        fake.emit("marks/$UID/symptomMarks")

        assertEquals(listOf(listOf(OwnMarkIdentity(4L, "2026-10-04", 4L))), wipe.ownDeletions)
    }

    @Test
    fun `a swept record comes back when its document does with the same identity, not with another`() {
        val wipe = FakeLocalDataWipe().apply { swept = { SweptOwnRecord(it, mark = SymptomMark(id = it.docId, date = "2026-10-05", createdAt = 5L)) } }
        val sweep = OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds { false })
        var rowsChanged = 0
        scope.launch { sweep.rowsChanged.collect { rowsChanged++ } }
        own.start(UID, TODAY)
        fake.seed("marks/$UID/symptomMarks/5", mapOf("date" to "2026-10-05", "createdAt" to 5L))
        fake.emit("marks/$UID/symptomMarks")
        fake.remove("marks/$UID/symptomMarks/5")
        fake.emit("marks/$UID/symptomMarks")
        assertEquals(1, wipe.ownDeletions.size)
        assertEquals(1, rowsChanged)

        fake.seed("marks/$UID/symptomMarks/5", mapOf("date" to "2026-10-05", "createdAt" to 6L))
        fake.emit("marks/$UID/symptomMarks")
        assertTrue(wipe.restored.isEmpty())

        fake.seed("marks/$UID/symptomMarks/5", mapOf("date" to "2026-10-05", "createdAt" to 5L))
        fake.emit("marks/$UID/symptomMarks")
        assertEquals(listOf(5L), wipe.restored.map { it.mark?.id })
        assertEquals(2, rowsChanged)
    }

    @Test
    fun `a cache list between two server lists hides no deletion`() {
        val wipe = FakeLocalDataWipe()
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds { false })
        own.start(UID, TODAY)
        fake.seed("marks/$UID/symptomMarks/5", mapOf("date" to "2026-10-05", "icon" to "x"))
        fake.emit("marks/$UID/symptomMarks")

        fake.remove("marks/$UID/symptomMarks/5")
        fake.emit("marks/$UID/symptomMarks", fromCache = true)
        assertTrue("a cache list proves nothing", wipe.ownDeletions.isEmpty())
        fake.seed("marks/$UID/symptomMarks/6", mapOf("date" to "2026-10-06", "icon" to "y"))
        fake.emit("marks/$UID/symptomMarks")

        assertEquals(listOf(5L), wipe.ownDeletions.flatten().map { it.docId })
    }

    @Test
    fun `a deletion whose collection has no server list when the sweep runs waits for one, and an unsent-write list proves none`() {
        val wipe = FakeLocalDataWipe()
        val sweepScope = TestScope(StandardTestDispatcher(scope.testScheduler))
        OwnDeletionSweep(sweepScope, own, wipe, FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds { false })
        own.start(UID, TODAY)
        fake.seed("marks/$UID/symptomMarks/7", mapOf("date" to "2026-10-07", "createdAt" to 7L))
        fake.seed("marks/$UID/symptomMarks/8", mapOf("date" to "2026-10-08", "createdAt" to 8L))
        fake.emit("marks/$UID/symptomMarks")

        fake.remove("marks/$UID/symptomMarks/8")
        fake.emit("marks/$UID/symptomMarks", pendingWrites = true)
        sweepScope.testScheduler.runCurrent()
        assertTrue(wipe.ownDeletions.isEmpty())

        fake.seed("marks/$UID/symptomMarks/8", mapOf("date" to "2026-10-08", "createdAt" to 8L))
        fake.emit("marks/$UID/symptomMarks")
        fake.remove("marks/$UID/symptomMarks/7")
        fake.emit("marks/$UID/symptomMarks")
        fake.seed("marks/$UID/symptomMarks/9", mapOf("date" to "2026-10-09", "createdAt" to 9L))
        fake.emit("marks/$UID/symptomMarks", fromCache = true)
        sweepScope.testScheduler.runCurrent()
        assertTrue(wipe.ownDeletions.isEmpty())

        fake.seed("marks/$UID/symptomMarks/10", mapOf("date" to "2026-10-10", "createdAt" to 10L))
        fake.emit("marks/$UID/symptomMarks")
        sweepScope.testScheduler.runCurrent()
        assertEquals(listOf(listOf(OwnMarkIdentity(7L, "2026-10-07", 7L))), wipe.ownDeletions)
    }

    @Test
    fun `a course adopted from the other phone and deleted there while this app was closed goes with its doses and alarm at the first server list`() {
        val repo = FakeMedicationRepository()
        val reminders = FakeMedicationReminderScheduler()
        OwnDeletionSweep(scope, own, FakeLocalDataWipe(medications = repo), reminders, Mutex(), OwnSweepHolds { false })
        val gone = repo.course(id = 501, remoteId = 9)
        repo.dose(501)
        val madeHere = repo.course(id = 600, remoteId = null)
        val unsentEdit = repo.course(id = 502, remoteId = 10, state = SyncState.PENDING)
        val unsentDose = repo.course(id = 503, remoteId = 11)
        repo.dose(503, SyncState.PENDING)
        val listed = repo.course(id = 504, remoteId = 12)
        fake.seed("$COURSES/12", courseDoc(504))
        own.start(UID, TODAY)

        fake.emit(COURSES, fromCache = true)
        fake.seed("$COURSES/13", courseDoc(13))
        fake.emit(COURSES, pendingWrites = true)
        assertEquals(5, repo.entries.size)

        fake.seed("$COURSES/14", courseDoc(14))
        fake.emit(COURSES)

        assertEquals(listOf(madeHere, unsentEdit, unsentDose, listed).map { it.id }.sorted(), repo.entries.map { it.id }.sorted())
        assertEquals("its dose went with it, the unsent one stayed", listOf(503L), repo.takenLogs.map { it.medicationEntryId })
        assertTrue(FakeMedicationReminderScheduler.Call.CancelEntry(gone) in reminders.calls)
        assertTrue("the kept courses keep their alarms", reminders.calls.none { it is FakeMedicationReminderScheduler.Call.CancelEntry && it.entry.id != 501L })
    }

    @Test
    fun `a course swept that way comes back with its id and doses when its document does, not for another course under the id`() {
        val repo = FakeMedicationRepository()
        OwnDeletionSweep(scope, own, FakeLocalDataWipe(medications = repo), FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds { false })
        val gone = repo.course(id = 501, remoteId = 9)
        repo.dose(501)
        own.start(UID, TODAY)
        fake.emit(COURSES)
        assertTrue(repo.entries.isEmpty())

        fake.seed("$COURSES/9", courseDoc(999L) + ("startDate" to "2026-09-01"))
        fake.emit(COURSES)
        assertTrue("another course under the id", repo.entries.isEmpty())

        fake.seed("marks/$UID/medicationRecords/$RECORD", mapOf("name" to "Aerius"))
        fake.emit("marks/$UID/medicationRecords")
        fake.seed("$COURSES/9", courseDoc(555L))
        fake.emit(COURSES)
        assertEquals(listOf(gone), repo.entries)
        assertEquals(listOf(501L), repo.takenLogs.map { it.medicationEntryId })
    }

    @Test
    fun `a course under a non-numeric document id, a failed Room read and a failed delete delete nothing until compared again`() {
        val repo = FakeMedicationRepository()
        val fakeWipe = FakeLocalDataWipe(medications = repo)
        var failRead = true
        var failDelete = true
        val wipe = object : ILocalDataWipe by fakeWipe {
            override suspend fun syncedAdoptedOwnCourses(): List<OwnCourseIdentity> =
                if (failRead) {
                    failRead = false
                    error("database locked")
                } else {
                    fakeWipe.syncedAdoptedOwnCourses()
                }
            override suspend fun deleteSyncedAdoptedOwnCourse(gone: OwnCourseIdentity): SweptOwnRecord? =
                if (failDelete) {
                    failDelete = false
                    error("database locked")
                } else {
                    fakeWipe.deleteSyncedAdoptedOwnCourse(gone)
                }
        }
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds { false })
        repo.course(id = 500, remoteId = 8)
        repo.course(id = 501, remoteId = 9)
        fake.seed("$COURSES/legacy-course", courseDoc(500) + ("id" to 8L))
        repo.course(id = 505, remoteId = 7, createdAt = 777)
        fake.seed("$COURSES/15", courseDoc(777) + ("startDate" to "2026-09-01"))
        own.start(UID, TODAY)

        fake.emit(COURSES)
        assertEquals("the Room read failed: compared at the next server list", 3, repo.entries.size)

        fake.seed("$COURSES/13", courseDoc(13))
        fake.emit(COURSES)
        assertEquals("the delete failed: compared at the next server list", 3, repo.entries.size)

        fake.seed("$COURSES/14", courseDoc(14))
        fake.emit(COURSES)
        assertEquals("the course under the non-numeric id and the re-matched row stay", listOf(500L, 505L), repo.entries.map { it.id }.sorted())
    }

    @Test
    fun `no reason left to listen during a sweep stops it before its next delete`() {
        val repo = FakeMedicationRepository()
        val fakeWipe = FakeLocalDataWipe(medications = repo)
        val wipe = object : ILocalDataWipe by fakeWipe {
            override suspend fun deleteSyncedAdoptedOwnCourse(gone: OwnCourseIdentity): SweptOwnRecord? {
                fake.remove("users/$UID/devices/other-phone")
                fake.emit("users/$UID/devices")
                return fakeWipe.deleteSyncedAdoptedOwnCourse(gone)
            }
        }
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds { false })
        repo.course(id = 501, remoteId = 9)
        repo.course(id = 502, remoteId = 10)
        hasParents.value = false
        fake.seed("users/$UID/devices/other-phone", mapOf(OwnRecordsListeners.LAST_SEEN to clock.nowMillis()))
        own.start(UID, TODAY)
        fake.emit("users/$UID/devices")
        assertEquals(true, own.listened.value)

        fake.emit(COURSES)

        assertEquals(false, own.listened.value)
        assertEquals(1, fakeWipe.adoptedOwnCourseDeletions.size)
        assertEquals(1, repo.entries.size)
    }

    @Test
    fun `the Room check waits for a pending identity switch, runs again for a new registration, and a session ended mid-sweep stops it`() {
        val repo = FakeMedicationRepository()
        val fakeWipe = FakeLocalDataWipe(medications = repo)
        var switchPending = true
        var beforeDelete: () -> Unit = {}
        val wipe = object : ILocalDataWipe by fakeWipe {
            override suspend fun deleteSyncedAdoptedOwnCourse(gone: OwnCourseIdentity): SweptOwnRecord? {
                beforeDelete()
                return fakeWipe.deleteSyncedAdoptedOwnCourse(gone)
            }
        }
        OwnDeletionSweep(scope, own, wipe, FakeMedicationReminderScheduler(), Mutex(), OwnSweepHolds { switchPending })
        repo.course(id = 501, remoteId = 9)
        own.start(UID, TODAY)
        fake.emit(COURSES)
        assertEquals("the switch's re-queue first", 1, repo.entries.size)

        switchPending = false
        fake.seed("$COURSES/20", courseDoc(20))
        fake.emit(COURSES)
        assertTrue(repo.entries.isEmpty())

        repo.course(id = 502, remoteId = 10)
        fake.seed("$COURSES/21", courseDoc(21))
        fake.emit(COURSES)
        assertEquals(1, repo.entries.size)
        relisten()
        fake.emit(COURSES)
        assertTrue(repo.entries.isEmpty())

        repo.course(id = 503, remoteId = 11)
        repo.course(id = 504, remoteId = 12)
        relisten()
        val deletionsBefore = fakeWipe.adoptedOwnCourseDeletions.size
        beforeDelete = { own.reset() }
        fake.emit(COURSES)
        assertEquals(deletionsBefore + 1, fakeWipe.adoptedOwnCourseDeletions.size)
        assertEquals(1, repo.entries.size)
    }

    @Test
    fun `another install counts for 60 days of the app clock`() {
        hasParents.value = false
        val day = 86_400_000L
        fake.seed("users/$UID/devices/other-phone", mapOf(OwnRecordsListeners.LAST_SEEN to clock.nowMillis() - 59 * day))
        own.start(UID, TODAY)
        fake.emit("users/$UID/devices")
        assertEquals("seen 59 days before the app clock's now", true, own.listened.value)

        clock.now += day.milliseconds
        fake.emit("users/$UID/devices")
        assertEquals("on the 60th day it still counts", true, own.listened.value)

        clock.now += 1.milliseconds
        fake.emit("users/$UID/devices")
        assertEquals("a moment later it no longer counts", false, own.listened.value)
    }

    @Test
    fun `a cached devices list without another install leaves the scope unknown until the server answers`() {
        hasParents.value = false
        own.start(UID, TODAY)
        fake.emit("users/$UID/devices", fromCache = true)
        assertEquals(null, own.listened.value)
        fake.emit("users/$UID/devices")
        assertEquals(false, own.listened.value)
    }

    @Test
    fun `a reset forgets the parents, and a forgotten registration registers again at the next start`() {
        own.start(UID, TODAY)
        own.reset()
        own.forgetRegistration()
        own.start(UID, TODAY)

        assertEquals("waits for the new session's parents list", null, own.listened.value)
        assertEquals(2, fake.writes.count { it.path == "users/$UID/devices/this-phone" })
    }

    private fun relisten() {
        fake.emitError(COURSES, FakeFirestore.permissionDenied())
        scope.testScheduler.advanceTimeBy(ListenerRetry.MAX_DELAY_MS)
        scope.testScheduler.runCurrent()
    }

    private fun courseDoc(createdAt: Long) = mapOf("medicationId" to RECORD, "startDate" to START, "createdAt" to createdAt)

    private fun FakeMedicationRepository.course(
        id: Long,
        remoteId: Long?,
        state: SyncState = SyncState.SYNCED,
        createdAt: Long = id
    ): MedicationEntry = runBlocking {
        if (getMedicationRecord(RECORD) == null) insertMedicationWithFreshId(MedicationRecord(id = RECORD, name = "Aerius"))
        insertMedicationEntryWithFreshId(
            MedicationEntry(
                id = id,
                medicationId = RECORD,
                startDate = START,
                createdAt = createdAt,
                remoteId = remoteId,
                reminderEnabled = true,
                syncState = state
            )
        )
    }

    private fun FakeMedicationRepository.dose(courseId: Long, state: SyncState = SyncState.SYNCED) = runBlocking {
        insertMedicationTakenLog(MedicationTakenLog(medicationEntryId = courseId, date = START, syncState = state))
    }

    private companion object {
        const val UID = "u1"
        const val TODAY = "2026-05-15"
        const val COURSES = "marks/$UID/medicationEntries"
        const val RECORD = 5L
        const val START = "2026-10-01"
    }
}
