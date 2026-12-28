package ee.nano.sync

import ee.nano.domain.model.MedicationEntry
import ee.nano.util.DefaultClock
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.domain.model.SweptTargetCourse
import ee.nano.domain.model.SyncState
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationReminderScheduler.Call
import ee.nano.testsupport.FakeMedicationRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PersonCourseDeletionsTest {

    @get:Rule
    val appLog = AppLogRule()

    private val scope = TestScope(StandardTestDispatcher())
    private val fake = FakeFirestore()
    private val listeners = FirestoreListenerManager()
    private val medications = FakeMedicationRepository()
    private val fakeWipe = FakeLocalDataWipe(medications = medications)
    private val fakeReminders = FakeMedicationReminderScheduler()
    private var beforeDelete: (OwnCourseIdentity) -> Unit = {}
    private var failNextCancel = false
    private val wipe = object : ILocalDataWipe by fakeWipe {
        override suspend fun deleteSyncedTargetCourses(targetUid: String, gone: List<OwnCourseIdentity>): List<SweptTargetCourse> {
            gone.forEach(beforeDelete)
            return fakeWipe.deleteSyncedTargetCourses(targetUid, gone)
        }
    }
    private val reminders = object : IMedicationReminderScheduler by fakeReminders {
        override fun cancelDeletedReminder(entry: MedicationEntry) {
            if (failNextCancel) {
                failNextCancel = false
                error("alarm service gone")
            }
            fakeReminders.cancelDeletedReminder(entry)
        }
    }
    private val accountDeletion = AccountDeletionDocuments()
    private val deletions = PersonCourseDeletions(scope, wipe, medications, reminders, Mutex(), accountDeletion)
    private var onPublish: () -> Unit = {}

    private fun listen() = deletions.listen(
        listeners,
        fake.db,
        UID,
        SyncTarget.Child(KID),
        PersonCourseSource(KID, DiarySyncManager(scope), MedicationSyncManager(scope, DefaultClock())) { onPublish() }
    )

    @Test
    fun `a course gone from a server list goes from Room with its alarm, a cache or unsent-write list proves nothing`() {
        val row = roomCopy(C)
        serverHas(C)
        listen()
        fake.emit(PATH)
        sync()

        fake.remove("$PATH/$C")
        fake.emit(PATH, fromCache = true)
        sync()
        fake.seed("$PATH/$OTHER", course())
        fake.emit(PATH, pendingWrites = true)
        sync()
        assertEquals("a cache list and one with this device's unsent writes delete nothing", listOf(row.id), medications.entries.map { it.id })

        fake.seed("$PATH/$LATER", course())
        fake.emit(PATH)
        sync()
        assertTrue(medications.entries.isEmpty())
        assertTrue(Call.CancelDeletedEntry(row) in fakeReminders.calls)
    }

    @Test
    fun `a registration's first server list removes this phone's SYNCED copies it lacks, never an unsent one or one without a remote id`() {
        val gone = roomCopy(C)
        val listed = roomCopy(OTHER)
        val unsent = roomCopy(LATER, state = SyncState.PENDING)
        val own = roomCopy(remoteId = null)
        serverHas(OTHER)
        listen()
        fake.emit(PATH, fromCache = true)
        sync()
        assertEquals(4, medications.entries.size)

        fake.seed("$PATH/12", course())
        fake.emit(PATH)
        sync()

        assertEquals(listOf(listed.id, unsent.id, own.id).sorted(), medications.entries.map { it.id }.sorted())
        assertTrue(Call.CancelDeletedEntry(gone) in fakeReminders.calls)
    }

    @Test
    fun `a course back before its delete, by the latest list or by data just delivered, stays`() {
        roomCopy(C)
        roomCopy(OTHER)
        serverHas(C, OTHER)
        listen()
        fake.emit(PATH)
        sync()

        fake.remove("$PATH/$C")
        fake.remove("$PATH/$OTHER")
        fake.emit(PATH)
        beforeDelete = {
            if (it.docId == C) {
                fake.seed("$PATH/$OTHER", course())
                fake.emit(PATH)
            }
        }
        sync()
        assertEquals(listOf(OTHER), medications.entries.map { it.remoteId })

        beforeDelete = {}
        roomCopy(LATER)
        fake.seed("$PATH/$LATER", course())
        fake.emit(PATH)
        sync()
        fake.remove("$PATH/$LATER")
        fake.emit(PATH)
        onPublish = { runBlocking { deletions.sweep() } }
        fake.seed("$PATH/$LATER", course())
        fake.emit(PATH)
        onPublish = {}
        sync()
        assertEquals(listOf(OTHER, LATER), medications.entries.mapNotNull { it.remoteId }.sorted())
    }

    @Test
    fun `a course back between the last check and its delete gets its row back at once`() {
        val row = roomCopy(C, reminder = false)
        serverHas(C)
        listen()
        fake.emit(PATH)
        sync()
        fake.remove("$PATH/$C")
        fake.emit(PATH)
        beforeDelete = {
            fake.seed("$PATH/$C", course())
            fake.emit(PATH)
        }

        sync()

        assertEquals(1, fakeWipe.targetCourseDeletions.size)
        assertEquals(listOf(row), medications.entries)
    }

    @Test
    fun `a sign-out during a sweep stops it before its next delete`() {
        roomCopy(C)
        roomCopy(OTHER)
        serverHas(C, OTHER)
        listen()
        fake.emit(PATH)
        sync()
        fake.remove("$PATH/$C")
        fake.remove("$PATH/$OTHER")
        fake.emit(PATH)
        beforeDelete = { deletions.clear() }

        sync()

        assertEquals(1, fakeWipe.targetCourseDeletions.size)
        assertEquals(1, appLog.count("PersonCourseDeletions", "No person's courses are listened to any more"))
    }

    @Test
    fun `a failed delete stays queued through a listen error and a new registration, and goes once a server list confirms it`() {
        roomCopy(C)
        serverHas(C)
        listen()
        fake.emit(PATH)
        sync()
        fakeWipe.nextTargetCourseFailure = IllegalStateException("database locked")
        fake.remove("$PATH/$C")
        fake.emit(PATH)
        sync()
        assertEquals(1, medications.entries.size)

        fake.emitError(PATH, FakeFirestore.permissionDenied())
        assertEquals(1, appLog.count("PersonCourseDeletions") { it.startsWith("A person's courses listener failed") })
        deletions.retry()
        sync()
        assertEquals("no server list while the listener is down", 1, medications.entries.size)

        listen()
        fake.emit(PATH, fromCache = true)
        sync()
        assertEquals(1, medications.entries.size)
        fake.seed("$PATH/$OTHER", course())
        fake.emit(PATH)
        sync()
        assertTrue(medications.entries.isEmpty())
    }

    @Test
    fun `a retry carries out a failed delete, and a failed alarm cancel is redone by the course's id`() {
        roomCopy(C)
        serverHas(C)
        listen()
        fake.emit(PATH)
        sync()
        fakeWipe.nextTargetCourseFailure = IllegalStateException("database locked")
        fake.remove("$PATH/$C")
        fake.emit(PATH)
        sync()
        failNextCancel = true

        deletions.retry()
        sync()
        assertTrue("the row went, its alarm cancel threw", medications.entries.isEmpty())
        assertFalse(Call.CancelDeletedId(C, KID) in fakeReminders.calls)

        deletions.retry()
        sync()
        assertTrue(Call.CancelDeletedId(C, KID) in fakeReminders.calls)
    }

    @Test
    fun `a course with no copy here still loses its alarm, and a forgotten person's deletions are dropped`() {
        serverHas(C, OTHER)
        listen()
        fake.emit(PATH)
        sync()
        fake.remove("$PATH/$C")
        fake.emit(PATH)
        sync()
        assertTrue(Call.CancelDeletedId(C, KID) in fakeReminders.calls)

        roomCopy(OTHER)
        fakeWipe.nextTargetCourseFailure = IllegalStateException("database locked")
        fake.remove("$PATH/$OTHER")
        fake.emit(PATH)
        sync()
        deletions.forget(KID)
        deletions.retry()
        sync()
        assertEquals(listOf(OTHER), medications.entries.map { it.remoteId })
        assertFalse(KID in deletions.courses.value)
        assertEquals(1, appLog.count("PersonCourseDeletions") { it.startsWith("A person's courses are no longer listened to") })
    }

    @Test
    fun `a swept course comes back when its document does with the same identity, not with another`() {
        val row = roomCopy(C, reminder = false)
        serverHas(C)
        listen()
        fake.emit(PATH)
        sync()
        fake.remove("$PATH/$C")
        fake.emit(PATH)
        sync()
        assertTrue(medications.entries.isEmpty())

        fake.seed("$PATH/$C", course(createdAt = 999L))
        fake.emit(PATH)
        sync()
        assertTrue("another course under the id", medications.entries.isEmpty())

        fake.remove("$PATH/$C")
        fake.emit(PATH)
        fake.seed("$PATH/$C", course())
        fake.emit(PATH)
        sync()
        assertEquals(listOf(row.copy(syncState = SyncState.SYNCED)), medications.entries)
    }

    @Test
    fun `a snapshot delivered before its registration is recorded counts`() {
        val registration = Any()
        deletions.note(KID, registration, fromServer = true, docs = mapOf(C to null))
        assertEquals(setOf(C), deletions.courses.value[KID]?.ids)
    }

    @Test
    fun `a course the account deletion deleted stays in Room with its alarm, another one gone meanwhile goes`() {
        val deletedByAccount = roomCopy(C)
        val goneElsewhere = roomCopy(OTHER)
        serverHas(C, OTHER)
        listen()
        fake.emit(PATH)
        sync()

        accountDeletion.deleting(listOf("marks/$UID/dependents/$KID/medicationEntries/$C"))
        fake.remove("$PATH/$C")
        fake.remove("$PATH/$OTHER")
        fake.emit(PATH)
        sync()

        assertEquals(listOf(deletedByAccount.id), medications.entries.map { it.id })
        assertTrue(Call.CancelDeletedEntry(goneElsewhere) in fakeReminders.calls)
        assertTrue(
            "the kept course keeps its alarm",
            fakeReminders.calls.none {
                it == Call.CancelDeletedEntry(deletedByAccount) || it == Call.CancelDeletedId(C, KID)
            }
        )

        fake.seed("$PATH/$LATER", course())
        fake.emit(PATH)
        deletions.retry()
        sync()
        assertEquals(listOf(deletedByAccount.id), medications.entries.map { it.id })
    }

    @Test
    fun `a registration's first server list keeps the copy of a course the account deletion deleted`() {
        val deletedByAccount = roomCopy(C)
        roomCopy(OTHER)
        accountDeletion.deleting(listOf("marks/$UID/dependents/$KID/medicationEntries/$C"))
        serverHas(LATER)
        listen()
        fake.emit(PATH)
        sync()

        assertEquals("only the copy of the course the account deletion deleted is left", listOf(deletedByAccount.id), medications.entries.map { it.id })
    }

    private fun sync() = scope.testScheduler.runCurrent()

    private fun serverHas(vararg ids: Long) = ids.forEach { fake.seed("$PATH/$it", course()) }

    private fun course(createdAt: Long = CREATED) = mapOf("medicationId" to RECORD, "startDate" to START, "createdAt" to createdAt)

    private fun roomCopy(remoteId: Long?, state: SyncState = SyncState.SYNCED, reminder: Boolean = true): MedicationEntry = runBlocking {
        if (medications.getMedicationRecord(RECORD) == null) medications.insertMedicationWithFreshId(MedicationRecord(id = RECORD, name = "Aerius"))
        medications.insertMedicationEntryWithFreshId(
            MedicationEntry(
                medicationId = RECORD,
                startDate = START,
                createdAt = CREATED,
                remoteId = remoteId,
                targetUid = KID,
                reminderEnabled = reminder,
                syncState = state
            )
        )
    }

    private companion object {
        const val UID = "parent"
        const val KID = "kid"
        const val PATH = "marks/$KID/medicationEntries"
        const val C = 9L
        const val OTHER = 10L
        const val LATER = 11L
        const val RECORD = 5L
        const val CREATED = 100L
        const val START = "2026-10-01"
    }
}
