package ee.nano.sync

import ee.nano.domain.sync.RelationCommandErrors
import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseNetworkException
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.testsupport.FakeFirebaseProvider
import ee.nano.testsupport.FakeFirestore
import io.mockk.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.syncService
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeOutboxRepository
import ee.nano.domain.sync.SyncedCollection
import ee.nano.domain.model.PendingRemoteCleanup
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class SyncServiceDeletionTest {

    @get:Rule
    val logs = AppLogRule()

    private val context = mockk<Context>(relaxed = true)
    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val medications = mockk<IMedicationRepository>(relaxed = true)
    private val reminders = mockk<IMedicationReminderScheduler>(relaxed = true)
    private val localDataWipe = mockk<ILocalDataWipe>(relaxed = true)
    private val testScope = TestScope(UnconfinedTestDispatcher())
    private val auth = mockk<FirebaseAuth>(relaxed = true)
    private val bootstrapFirestore = FakeFirestore()
    private val db = bootstrapFirestore.nativeDb
    private lateinit var store: FakeStore
    private val cleanups = FakePendingCleanupRepository()
    private lateinit var syncService: SyncService

    @Before
    fun setup() {
        mockkStatic(FieldValue::class)
        every { FieldValue.serverTimestamp() } returns mockk()
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { profileStore.get() } returns UserProfile()
        every { profileStore.dependentsToAdopt() } returns emptySet()

        syncService = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            medications = medications,
            localDataWipe = localDataWipe,
            reminders = reminders,
            firebase = FakeFirebaseProvider.online(auth, db),
            pendingCleanups = cleanups
        )
        store = FakeStore(db)
    }

    @After
    fun tearDown() {
        syncService.dispose()
        unmockkStatic(Log::class, FieldValue::class)
    }

    @Test
    fun `deleting a dependent removes every mark collection and the retired one, the doc, Room rows and flows`() = runTest {
        setCurrentUid(PARENT)
        (MARK_COLLECTIONS + RETIRED_MARK_COLLECTION).forEach { store.seed("marks/$PARENT/dependents/$DEP/$it", "x-$it") }
        seedDependentState()

        assertTrue(syncService.deleteDependent(PARENT, DEP))

        val expected = (MARK_COLLECTIONS + RETIRED_MARK_COLLECTION).map { "marks/$PARENT/dependents/$DEP/$it/x-$it" } + "users/$PARENT/dependents/$DEP"
        assertEquals(expected.toSet(), store.deleted.toSet())
        coVerify(exactly = 1) { localDataWipe.deleteAllForTarget(DEP) }
        assertTrue(syncService.dependents.value.isEmpty())
        assertEquals("users/$PARENT/dependents/$DEP", store.deleted.last())
        assertFalse(DEP in syncService.dependentSymptomMarks.value)
        assertFalse(DEP in syncService.dependentDiaryDetails.value)
        assertFalse(DEP in syncService.dependentMedicationEntries.value)
        assertNull(syncService.lastError.value)
    }

    @Test
    fun `a failed dependent batch keeps the dependent and its local data and reports the error`() = runTest {
        setCurrentUid(PARENT)
        MARK_COLLECTIONS.forEach { store.seed("marks/$PARENT/dependents/$DEP/$it", "x-$it") }
        seedDependentState()
        store.failCommit = true

        assertFalse(syncService.deleteDependent(PARENT, DEP))

        coVerify(exactly = 0) { localDataWipe.deleteAllForTarget(any()) }
        assertEquals(listOf(DEP), syncService.dependents.value.map { it.id })
        assertTrue(DEP in syncService.dependentSymptomMarks.value)
        assertTrue(DEP in syncService.dependentDiaryDetails.value)
        assertEquals("sync.error.dependent_delete_failed", syncService.lastError.value)
    }

    @Test
    fun `a failed dependent read commits nothing`() = runTest {
        setCurrentUid(PARENT)
        seedDependentState()
        store.failingReads += "marks/$PARENT/dependents/$DEP/medicationTakenLogs"

        assertFalse(syncService.deleteDependent(PARENT, DEP))

        assertEquals(0, store.commits)
        coVerify(exactly = 0) { localDataWipe.deleteAllForTarget(any()) }
        assertEquals(listOf(DEP), syncService.dependents.value.map { it.id })
    }

    @Test
    fun `a dependent commit that never completes times out and keeps everything`() = runTest {
        setCurrentUid(PARENT)
        MARK_COLLECTIONS.forEach { store.seed("marks/$PARENT/dependents/$DEP/$it", "x-$it") }
        seedDependentState()
        store.hangCommit = true

        assertFalse(syncService.deleteDependent(PARENT, DEP))

        coVerify(exactly = 0) { localDataWipe.deleteAllForTarget(any()) }
        assertEquals(listOf(DEP), syncService.dependents.value.map { it.id })
        assertEquals("sync.error.dependent_delete_failed", syncService.lastError.value)
    }

    @Test
    fun `dependent reminders are cancelled before the Room rows are deleted`() = runTest {
        setCurrentUid(PARENT)
        seedDependentState()
        coEvery { medications.getAllMedicationEntriesTarget(DEP) } returns
            listOf(MedicationEntry(id = 5L, medicationId = 1L, startDate = "2026-09-01", targetUid = DEP, remoteId = 50L))

        assertTrue(syncService.deleteDependent(PARENT, DEP))

        coVerifyOrder {
            reminders.cancelRemovedPersonReminders(DEP, match { it.containsAll(setOf(5L, 50L)) })
            localDataWipe.deleteAllForTarget(DEP)
        }
    }

    @Test
    fun `a local cleanup failure is reported but the deleted dependent still leaves the list`() = runTest {
        setCurrentUid(PARENT)
        seedDependentState()
        coEvery { localDataWipe.deleteAllForTarget(DEP) } throws IllegalStateException("disk full")

        assertTrue(syncService.deleteDependent(PARENT, DEP))

        assertTrue(syncService.dependents.value.isEmpty())
        assertFalse(DEP in syncService.dependentSymptomMarks.value)
        assertEquals("sync.error.dependent_local_delete_failed", syncService.lastError.value)
    }

    @Test
    fun `deleting the account removes own, dependent, link, request and message docs, then wipes locally`() = runTest {
        seedAccount()

        assertTrue(syncService.deleteAccount())

        val ownedCollections = MARK_COLLECTIONS + RETIRED_MARK_COLLECTION
        val expected = listOf(
            "users/$UID/profile/data",
            "users/$UID/linkedChildren/kid", "users/kid/linkedParents/$UID",
            "users/$UID/linkedParents/par", "users/par/linkedChildren/$UID",
            "roleChangeRequests/$UID", "accountDeletionRequests/$UID",
            "users/$UID/messages/m1",
            "users/par/messages/role_request_$UID", "users/par/messages/delete_request_$UID",
            "users/$UID/dependents/$DEP"
        ) + ownedCollections.map { "marks/$UID/$it/own-$it" } +
            ownedCollections.map { "marks/$UID/dependents/$DEP/$it/dep-$it" }
        assertEquals(expected.toSet(), store.deleted.toSet())
        val order = store.deleted
        val lastData = order.indexOf("accountDeletionRequests/$UID")
        assertTrue(expected.filter { it.startsWith("marks/") || "/messages/" in it }.all { order.indexOf(it) < lastData })
        assertTrue(order.indexOf("users/$UID/dependents/$DEP") > lastData)
        assertTrue(order.indexOf("users/$UID/linkedChildren/kid") > order.indexOf("users/$UID/dependents/$DEP"))
        assertEquals("users/$UID/profile/data", order.last())
        assertEquals(5, store.commits)
        coVerify(exactly = 1) { localDataWipe.clearAllUserData() }
        verify(exactly = 1) { profileStore.clearProfile() }
        verify { auth.signOut() }
        assertNull(syncService.currentUid.value)
    }

    @Test
    fun `account deletion removes the own live pairing code with the links`() = runTest {
        seedAccount()
        every { profileStore.get() } returns UserProfile(pairingCode = "ABCD1234")
        store.existing["pairingCodes/ABCD1234"] = UID

        assertTrue(syncService.deleteAccount())

        assertTrue("pairingCodes/ABCD1234" in store.deleted)
        assertTrue(store.deleted.indexOf("pairingCodes/ABCD1234") < store.deleted.indexOf("users/$UID/profile/data"))
    }

    @Test
    fun `a consumed pairing code is not deleted`() = runTest {
        seedAccount()
        every { profileStore.get() } returns UserProfile(pairingCode = "GONE0000")

        assertTrue(syncService.deleteAccount())

        assertFalse(store.deleted.any { it.startsWith("pairingCodes/") })
    }

    @Test
    fun `a foreign pairing code is not deleted`() = runTest {
        seedAccount()
        every { profileStore.get() } returns UserProfile(pairingCode = "FOREIGN1")
        store.existing["pairingCodes/FOREIGN1"] = "someone-else"

        assertTrue(syncService.deleteAccount())

        assertFalse(store.deleted.any { it.startsWith("pairingCodes/") })
    }

    @Test
    fun `a failure after the data phase leaves dependent docs, links and profile for a retry`() = runTest {
        seedAccount()
        store.failCommitAt = 2

        assertFalse(syncService.deleteAccount())

        assertTrue("marks/$UID/symptomMarks/own-symptomMarks" in store.deleted)
        assertFalse(store.deleted.any { it.startsWith("users/$UID/dependents/") || "/linked" in it || it.endsWith("profile/data") })
        assertLocalDataKept()
    }

    @Test
    fun `the deleted mark documents are recorded before the first batch and stay recorded when a later one fails`() = runTest {
        val guard = AccountDeletionGuard()
        syncService.dispose()
        val outbox = FakeOutboxRepository().apply {
            synced += listOf(
                FakeOutboxRepository.Record(null, SyncedCollection.SYMPTOM_MARKS, 11L),
                FakeOutboxRepository.Record(DEP, SyncedCollection.MEDICATION_ENTRIES, 21L),
            )
        }
        syncService = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            medications = medications,
            localDataWipe = localDataWipe,
            reminders = reminders,
            firebase = FakeFirebaseProvider.online(auth, db),
            pendingCleanups = cleanups,
            accountDeletionGuard = guard,
            outbox = outbox
        )
        seedAccount()
        store.seed("marks/$UID/symptomMarks", "11")
        store.seed("marks/$UID/dependents/$DEP/medicationEntries", "21")
        store.seed("users/$UID/messages", "31")
        var recordedAtFirstCommit: Boolean? = null
        store.beforeCommit = { if (recordedAtFirstCommit == null) recordedAtFirstCommit = guard.deletedDocuments.has(UID, "symptomMarks", 11L) }
        store.failCommitAt = 2

        assertFalse(syncService.deleteAccount())

        assertEquals(true, recordedAtFirstCommit)
        assertTrue(guard.deletedDocuments.has(DEP, "medicationEntries", 21L))
        assertFalse("only marks", guard.deletedDocuments.has(UID, "messages", 31L))
        assertFalse("per person", guard.deletedDocuments.has(DEP, "symptomMarks", 11L))
        assertLocalDataKept()
        assertTrue(getPrivateField(syncService.personCourses, "accountDeletion") === guard.deletedDocuments)
        assertTrue(getPrivateField(syncService.ownDeletionSweep, "accountDeletion") === guard.deletedDocuments)
    }

    @Test
    fun `a batch never sent is not recorded, one whose commit failed is`() = runTest {
        val guard = AccountDeletionGuard()
        syncService.dispose()
        syncService = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            medications = medications,
            localDataWipe = localDataWipe,
            reminders = reminders,
            firebase = FakeFirebaseProvider.online(auth, db),
            pendingCleanups = cleanups,
            accountDeletionGuard = guard
        )
        setCurrentUid(UID)
        store.seed("marks/$UID/symptomMarks", *Array(MAX_BATCH_WRITES + 1) { "${it + 1}" })
        store.failCommitAt = 1
        store.beforeCommit = { store.hangCommit = store.commits >= 1 }

        assertFalse(syncService.deleteAccount())

        assertTrue("a failed commit may still have landed", guard.deletedDocuments.has(UID, "symptomMarks", 1L))
        assertFalse("its batch was never sent", guard.deletedDocuments.has(UID, "symptomMarks", MAX_BATCH_WRITES + 1L))
    }

    private fun resendAccount(outbox: FakeOutboxRepository, guard: AccountDeletionGuard = AccountDeletionGuard()) {
        syncService.dispose()
        syncService = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            medications = medications,
            localDataWipe = localDataWipe,
            reminders = reminders,
            firebase = FakeFirebaseProvider.online(auth, db),
            pendingCleanups = cleanups,
            accountDeletionGuard = guard,
            outbox = outbox,
        )
        store = FakeStore(db)
        seedAccount()
        store.seed("marks/$UID/symptomMarks", "11")
        store.seed("marks/$UID/dependents/$DEP/medicationEntries", "21")
        outbox.synced += listOf(
            FakeOutboxRepository.Record(null, SyncedCollection.SYMPTOM_MARKS, 11L),
            FakeOutboxRepository.Record(DEP, SyncedCollection.MEDICATION_ENTRIES, 21L),
        )
    }

    @Test
    fun `a failure after any batch queues the deleted records' rows again before their commit and writes back the rest`() = runTest {
        for (failing in 1..5) {
            clearMocks(profileStore, answers = false)
            val outbox = FakeOutboxRepository()
            resendAccount(outbox)
            var queuedAtFirstCommit: Set<FakeOutboxRepository.Record>? = null
            store.beforeCommit = { if (queuedAtFirstCommit == null) queuedAtFirstCommit = outbox.pending.toSet() }
            store.failCommitAt = failing

            assertFalse(syncService.deleteAccount())

            val rows =
                setOf(
                    FakeOutboxRepository.Record(null, SyncedCollection.SYMPTOM_MARKS, 11L),
                    FakeOutboxRepository.Record(DEP, SyncedCollection.MEDICATION_ENTRIES, 21L)
                )
            assertEquals("failing at $failing: queued before the marks commit", rows, queuedAtFirstCommit)
            assertEquals(rows, outbox.pending)
            val writtenBack = MARK_COLLECTIONS.map { "marks/$UID/$it/own-$it" } + MARK_COLLECTIONS.map { "marks/$UID/dependents/$DEP/$it/dep-$it" }
            assertEquals("failing at $failing", writtenBack.toSet(), store.sets.filter { it.startsWith("marks/") }.toSet())
            assertEquals("written back as read", mapOf("doc" to "own-symptomMarks"), store.setData["marks/$UID/symptomMarks/own-symptomMarks"])
            verify(exactly = if (failing >= 2) 1 else 0) { profileStore.addDependentsToAdopt(setOf(DEP)) }
            assertLocalDataKept()
        }
    }

    @Test
    fun `a write-back that landed takes its documents out of the record - a refused one leaves them`() = runTest {
        for (refused in listOf(false, true)) {
            val guard = AccountDeletionGuard()
            resendAccount(FakeOutboxRepository(), guard)
            store.seed("marks/$UID/symptomMarks", "12")
            if (refused) store.beforeCommit = { if (store.commits >= 1) store.failCommit = true } else store.failCommitAt = 2

            assertFalse(syncService.deleteAccount())

            assertEquals("refused: $refused", refused, guard.deletedDocuments.has(UID, "symptomMarks", 12L))
            assertTrue("a row this phone re-sends stays recorded until the outbox sends it", guard.deletedDocuments.has(UID, "symptomMarks", 11L))
            assertFalse(guard.writeBacks.pending())
        }
    }

    @Test
    fun `a dependent flagged for deletion is neither listed again nor sent back, another gets its name cached`() = runTest {
        val outbox = FakeOutboxRepository()
        resendAccount(outbox)
        store.seed("users/$UID/dependents", "flagged")
        store.flaggedDependents += "flagged"
        store.seed("marks/$UID/dependents/flagged/symptomMarks", "41", "own-of-flagged")
        outbox.synced += FakeOutboxRepository.Record("flagged", SyncedCollection.SYMPTOM_MARKS, 41L)
        every { profileStore.getPersonName(DEP) } returns null
        store.failCommitAt = 3

        assertFalse(syncService.deleteAccount())

        verify { profileStore.addDependentsToAdopt(setOf(DEP)) }
        verify { profileStore.savePersonName(DEP, "nickname-$DEP") }
        verify { profileStore.savePersonAvatar(DEP, "avatar-$DEP") }
        assertTrue("its rows are not queued", outbox.requeueCalls.none { it.first == "flagged" })
        assertFalse("its marks are not written back", store.sets.any { "/flagged/" in it })
        assertTrue("its marks were deleted", "marks/$UID/dependents/flagged/symptomMarks/own-of-flagged" in store.deleted)
    }

    @Test
    fun `a deletion that succeeds writes nothing back and its cleared profile drops the dependents to list`() = runTest {
        val outbox = FakeOutboxRepository()
        resendAccount(outbox)

        assertTrue(syncService.deleteAccount())

        assertFalse(store.sets.any { it.startsWith("marks/") })
        verify { profileStore.addDependentsToAdopt(setOf(DEP)) }
        verifyOrder {
            profileStore.addDependentsToAdopt(setOf(DEP))
            profileStore.clearProfile()
        }
        coVerify(exactly = 1) { localDataWipe.clearAllUserData() }
    }

    @Test
    fun `a Room failure before the marks batch leaves it uncommitted and the deletion fails`() = runTest {
        val outbox = FakeOutboxRepository().apply { requeueFailure = IllegalStateException("disk full") }
        resendAccount(outbox)

        assertFalse(syncService.deleteAccount())

        assertEquals(0, store.commits)
        assertTrue(store.deleted.isEmpty())
        assertLocalDataKept()
    }

    @Test
    fun `a retried deletion also deletes the marks of a dependent still to be listed again`() = runTest {
        val outbox = FakeOutboxRepository()
        resendAccount(outbox)
        every { profileStore.dependentsToAdopt() } returns setOf("relisting")
        store.seed("marks/$UID/dependents/relisting/symptomMarks", "31")

        assertTrue(syncService.deleteAccount())

        assertTrue("marks/$UID/dependents/relisting/symptomMarks/31" in store.deleted)
        assertTrue("its rows are queued too", ("relisting" to SyncedCollection.SYMPTOM_MARKS) in outbox.requeueCalls)
    }

    @Test
    fun `a removal of a dependent to be listed again leaves its local data`() = runTest {
        setCurrentUid(UID)
        seedDependentState()
        every { profileStore.dependentsToAdopt() } returns setOf(DEP)
        val cleanup = getPrivateField(syncService, "dependentCleanup") as DependentLocalCleanup

        cleanup.onDependentRemovedRemotely(UID, DEP)
        runCurrent()

        coVerify(exactly = 0) { localDataWipe.deleteAllForTarget(any()) }
        verify(exactly = 0) { profileStore.clearPerson(DEP) }
    }

    @Test
    fun `an account commit that never completes times out without a local wipe`() = runTest {
        seedAccount()
        store.hangCommit = true

        assertFalse(syncService.deleteAccount())

        assertLocalDataKept()
    }

    @Test
    fun `a second account deletion while one is held mid-commit is refused and touches nothing`() = runTest {
        seedAccount()
        every { profileStore.get() } returns UserProfile(pairingCode = "ABCD1234")
        store.existing["pairingCodes/ABCD1234"] = UID
        store.hangCommit = true
        val first = async { syncService.deleteAccount() }
        runCurrent()
        assertEquals("the first is held in its first commit", 1, store.commits)
        val reads = store.reads
        val commits = store.commits

        assertFalse(syncService.deleteAccount())

        assertEquals("no extra read", reads, store.reads)
        assertEquals("no extra batch", commits, store.commits)
        coVerify(exactly = 0) { localDataWipe.clearAllUserData() }
        verify(exactly = 0) { profileStore.clearProfile() }
        assertNull("no lastError from the refused call", syncService.lastError.value)

        store.hangCommit = false
        assertFalse(first.await())
        assertLocalDataKept()
    }

    @Test
    fun `after a failed account deletion a new one runs normally`() = runTest {
        seedAccount()
        store.hangCommit = true
        val first = async { syncService.deleteAccount() }
        runCurrent()
        store.hangCommit = false
        assertFalse(first.await())

        assertTrue(syncService.deleteAccount())
        assertEquals("users/$UID/profile/data", store.deleted.last())
        coVerify(exactly = 1) { localDataWipe.clearAllUserData() }
    }

    @Test
    fun `after a successful account deletion a new one runs normally`() = runTest {
        seedAccount()
        assertTrue(syncService.deleteAccount())
        assertNull("signed out, so a call now exits early as before", syncService.currentUid.value)
        assertFalse(syncService.deleteAccount())
        val commits = store.commits

        setCurrentUid(UID)
        assertTrue(syncService.deleteAccount())

        assertTrue("the new deletion committed", store.commits > commits)
        coVerify(exactly = 2) { localDataWipe.clearAllUserData() }
    }

    @Test
    fun `an exception in an account deletion releases the guard`() = runTest {
        seedAccount()
        every { profileStore.clearProfile() } throws IllegalStateException("prefs gone") andThen Unit

        assertTrue(runCatching { syncService.deleteAccount() }.exceptionOrNull() is IllegalStateException)

        assertTrue("not refused", syncService.deleteAccount())
        verify(exactly = 2) { profileStore.clearProfile() }
    }

    @Test
    fun `a cancelled account deletion releases the guard`() = runTest {
        seedAccount()
        store.beforeCommit = { store.hangCommit = store.commits == 0 }
        val first = launch { syncService.deleteAccount() }
        runCurrent()
        first.cancel()
        first.join()
        assertTrue(first.isCompleted)
        assertTrue(first.isCancelled)

        assertTrue("not refused", syncService.deleteAccount())
        coVerify(exactly = 1) { localDataWipe.clearAllUserData() }
    }

    @Test
    fun `a deletion waits for a reminder write in flight before its first read`() = runTest {
        val guard = AccountDeletionGuard()
        syncService.dispose()
        syncService = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            medications = medications,
            localDataWipe = localDataWipe,
            reminders = reminders,
            firebase = FakeFirebaseProvider.online(auth, db),
            pendingCleanups = cleanups,
            accountDeletionGuard = guard
        )
        seedAccount()
        val release = CompletableDeferred<Unit>()
        var readsWhenWritten: Int? = null
        val write = async {
            guard.since().writeIfClear {
                release.await()
                readsWhenWritten = store.reads
            }
        }
        runCurrent()

        val deletion = async { syncService.deleteAccount() }
        advanceTimeBy(1.seconds)
        assertEquals("no read while the write is in flight", 0, store.reads)
        assertTrue(syncService.accountDeletionRunning.value)
        assertNull("a write marked now is refused", guard.since().writeIfClear { "written" })

        release.complete(Unit)
        assertEquals(Unit, write.await())
        assertTrue(deletion.await())
        assertEquals(0, readsWhenWritten)
    }

    @Test
    fun `a deletion awaits the pending writes before its first read and still runs when they time out`() = runTest {
        seedAccount()
        store.pendingWrites = TaskCompletionSource<Void>().task

        assertTrue(syncService.deleteAccount())

        assertEquals(0, store.readsWhenPendingWritesAwaited)
        assertEquals("users/$UID/profile/data", store.deleted.last())
    }

    @Test
    fun `a deletion whose remote part fails plans every reminder again, a successful or refused one does not`() = runTest {
        seedAccount()
        store.failCommit = true
        assertFalse(syncService.deleteAccount())
        verify(exactly = 1) { reminders.rescheduleAllReminders() }

        store.hangCommit = true
        store.failCommit = false
        val held = async { syncService.deleteAccount() }
        runCurrent()
        assertFalse("refused", syncService.deleteAccount())
        store.hangCommit = false
        assertFalse(held.await())
        verify(exactly = 2) { reminders.rescheduleAllReminders() }

        assertTrue(syncService.deleteAccount())
        verify(exactly = 2) { reminders.rescheduleAllReminders() }
    }

    @Test
    fun `a deletion cancelled in its remote part plans every reminder again`() = runTest {
        seedAccount()
        store.hangCommit = true
        val first = launch { syncService.deleteAccount() }
        runCurrent()
        first.cancel()
        first.join()

        verify(exactly = 1) { reminders.rescheduleAllReminders() }
    }

    @Test
    fun `the running flag is true while a deletion is held, a refused call leaves it, and a failure clears it`() = runTest {
        seedAccount()
        assertFalse(syncService.accountDeletionRunning.value)
        store.hangCommit = true
        val first = async { syncService.deleteAccount() }
        runCurrent()
        assertTrue("held mid-commit", syncService.accountDeletionRunning.value)

        assertFalse(syncService.deleteAccount())
        assertTrue("the refused call neither sets nor clears it", syncService.accountDeletionRunning.value)

        store.hangCommit = false
        assertFalse(first.await())
        assertFalse("cleared after the failure", syncService.accountDeletionRunning.value)
    }

    @Test
    fun `the running flag is true during the local wipe and false after a success`() = runTest {
        seedAccount()
        var seenDuringWipe: Boolean? = null
        coEvery { localDataWipe.clearAllUserData() } answers { seenDuringWipe = syncService.accountDeletionRunning.value }

        assertTrue(syncService.deleteAccount())

        assertEquals(true, seenDuringWipe)
        assertFalse(syncService.accountDeletionRunning.value)
    }

    @Test
    fun `the running flag is false after an exception in the deletion`() = runTest {
        seedAccount()
        every { profileStore.clearProfile() } throws IllegalStateException("prefs gone")

        assertTrue(runCatching { syncService.deleteAccount() }.exceptionOrNull() is IllegalStateException)

        assertFalse(syncService.accountDeletionRunning.value)
    }

    @Test
    fun `the running flag is false after a cancelled deletion`() = runTest {
        seedAccount()
        store.hangCommit = true
        val first = launch { syncService.deleteAccount() }
        runCurrent()
        assertTrue(syncService.accountDeletionRunning.value)

        first.cancel()
        first.join()

        assertFalse(syncService.accountDeletionRunning.value)
    }

    @Test
    fun `account deletion commits in batches of at most 500`() = runTest {
        seedAccount()
        store.seed("marks/$UID/symptomMarks", *Array(600) { "q$it" })

        assertTrue(syncService.deleteAccount())

        assertEquals(6, store.commits)
        assertTrue(store.batchSizes.all { it <= 500 })
    }

    @Test
    fun `a failed account read aborts before any delete or local wipe`() = runTest {
        seedAccount()
        store.failingReads += "users/$UID/messages"

        assertFalse(syncService.deleteAccount())

        assertEquals(0, store.commits)
        assertLocalDataKept()
    }

    @Test
    fun `a failed account batch keeps local data and allows a retry`() = runTest {
        seedAccount()
        store.failCommit = true

        assertFalse(syncService.deleteAccount())
        assertLocalDataKept()

        store.failCommit = false
        assertTrue(syncService.deleteAccount())
        coVerify(exactly = 1) { localDataWipe.clearAllUserData() }
    }

    @Test
    fun `a local wipe that fails once after the remote deletion is tried again and reports nothing`() = runTest {
        seedAccount()
        coEvery { localDataWipe.clearAllUserData() } throws IllegalStateException("disk busy") andThen Unit

        assertTrue(syncService.deleteAccount())

        coVerify(exactly = 2) { localDataWipe.clearAllUserData() }
        verify(exactly = 1) { profileStore.clearProfile() }
        verify { auth.signOut() }
        assertNull(syncService.lastError.value)
    }

    @Test
    fun `a local wipe that fails twice still signs out and reports the data left on the device`() = runTest {
        val guard = AccountDeletionGuard()
        syncService.dispose()
        syncService = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            medications = medications,
            localDataWipe = localDataWipe,
            reminders = reminders,
            firebase = FakeFirebaseProvider.online(auth, db),
            pendingCleanups = cleanups,
            accountDeletionGuard = guard
        )
        seedAccount()
        coEvery { localDataWipe.clearAllUserData() } throws IllegalStateException("disk full")
        var leftWhileHeld: Boolean? = null
        every { profileStore.clearProfile() } answers { leftWhileHeld = guard.localDataLeft && guard.running.value }

        assertTrue(syncService.deleteAccount())
        assertEquals("the queues are told while the guard is held", true, leftWhileHeld)
        assertTrue(guard.accountDeleted)
        assertFalse(guard.since().queueMaySend())

        coVerify(exactly = 2) { localDataWipe.clearAllUserData() }
        verify(exactly = 1) { profileStore.clearProfile() }
        verify { auth.signOut() }
        assertNull(syncService.currentUid.value)
        assertEquals("sync.error.account_deleted_local_data_left", syncService.lastError.value)
    }

    @Test
    fun `linking a child without a signed-in user returns null and reports the failure`() = runTest {
        setCurrentUid(null)

        assertNull(syncService.linkChildByCode("ABCD1234", allowExistingUpdate = false))

        assertEquals("sync.error.link_failed", syncService.lastError.value)
    }

    @Test
    fun `a link the child's side refuses as expired takes back the parent's new link doc`() = runTest {
        val fake = useFakeFirestore()
        fake.seed("pairingCodes/ABCD1234", mapOf("uid" to "kid", "nickname" to "Mari", "avatar" to "🐻"))
        fake.fail("users/kid/linkedParents/$UID", FakeFirestore.permissionDenied(), on = FakeFirestore.On.SET)

        assertNull(syncService.linkChildByCode("ABCD1234", allowExistingUpdate = false))

        assertNull(fake.data("users/$UID/linkedChildren/kid"))
        assertEquals(mapOf<String, Any?>("uid" to "kid", "nickname" to "Mari", "avatar" to "🐻"), fake.data("pairingCodes/ABCD1234"))
        assertEquals("sync.error.code_expired", syncService.lastError.value)
    }

    @Test
    fun `account deletion withdraws the account's requests from every parent's inbox before the links`() = runTest {
        val fake = useFakeFirestore()
        fake.seed("users/$UID/profile/data")
        listOf("par", "par2").forEach { p ->
            fake.seed("users/$UID/linkedParents/$p")
            fake.seed("users/$p/linkedChildren/$UID")
            listOf("role_request", "delete_request", "child_deletion_approved", "other").forEach {
                fake.seed("users/$p/messages/${it}_$UID", mapOf("type" to it))
            }
        }
        fake.seed("users/par/messages/m9", mapOf("type" to "delete_request", "childUid" to "sibling"))

        assertTrue(syncService.deleteAccount())

        val paths = fake.writes.map { it.path }
        listOf("par", "par2").forEach { p ->
            assertNull(fake.data("users/$p/messages/role_request_$UID"))
            assertNull(fake.data("users/$p/messages/delete_request_$UID"))
            assertEquals(mapOf<String, Any?>("type" to "child_deletion_approved"), fake.data("users/$p/messages/child_deletion_approved_$UID"))
            assertEquals(mapOf<String, Any?>("type" to "other"), fake.data("users/$p/messages/other_$UID"))
            assertTrue(paths.indexOf("users/$p/messages/delete_request_$UID") < paths.indexOf("users/$UID/linkedParents/$p"))
        }
        assertEquals("sibling", fake.data("users/par/messages/m9")?.get("childUid"))
        coVerify(exactly = 1) { localDataWipe.clearAllUserData() }
    }

    @Test
    fun `a refused parent message delete fails the account deletion and keeps everything`() = runTest {
        val fake = useFakeFirestore()
        fake.seed("users/$UID/profile/data")
        fake.seed("users/$UID/linkedParents/par")
        fake.seed("users/par/messages/delete_request_$UID", mapOf("type" to "delete_request"))
        fake.fail("users/par/messages/delete_request_$UID", FakeFirestore.permissionDenied(), on = FakeFirestore.On.DELETE)

        assertFalse(syncService.deleteAccount())

        assertTrue(fake.writes.isEmpty())
        assertEquals("delete_request", fake.data("users/par/messages/delete_request_$UID")?.get("type"))
        assertLocalDataKept()
    }

    @Test
    fun `a removed dependent's cached name and type are forgotten`() = runTest {
        setCurrentUid(PARENT)
        seedDependentState()

        assertTrue(syncService.deleteDependent(PARENT, DEP))

        verify(exactly = 1) { profileStore.clearPerson(DEP) }
    }

    @Test
    fun `a dependent whose remote deletion failed keeps its cached name and type`() = runTest {
        setCurrentUid(PARENT)
        seedDependentState()
        store.failCommit = true

        assertFalse(syncService.deleteDependent(PARENT, DEP))

        verify(exactly = 0) { profileStore.clearPerson(any()) }
    }

    @Test
    fun `unlinking a child removes both sides and tells the child in one batch`() = runTest {
        val fake = useFakeFirestore()
        fake.seed("users/$UID/linkedChildren/kid")
        fake.seed("users/kid/linkedParents/$UID")

        syncService.unlinkChild("kid")

        assertEquals(
            listOf(
                "users/$UID/linkedChildren/kid" to FakeFirestore.Op.DELETE,
                "users/kid/linkedParents/$UID" to FakeFirestore.Op.DELETE,
                "users/kid/messages/auto-1" to FakeFirestore.Op.SET
            ),
            fake.writes.map { it.path to it.op }
        )
        assertTrue(fake.writes.all { it.batched })
        assertEquals("removal", fake.data("users/kid/messages/auto-1")?.get("type"))
        assertNull(syncService.lastError.value)
    }

    @Test
    fun `unlinking a child takes its waiting request cards away at once and keeps another child's`() = runTest {
        val fake = useFakeFirestore()
        fake.seed("users/$UID/linkedChildren/kid")
        fake.seed("users/kid/linkedParents/$UID")
        val relationManager = SyncService::class.java.getDeclaredField("relationManager").apply { isAccessible = true }.get(syncService) as RelationSyncManager
        relationManager.updateRoleChangeRequests { listOf(RoleChangeRequest("kid", "A", "🦊", 1L), RoleChangeRequest("kid2", "B", "🦊", 2L)) }
        relationManager.updateAccountDeletionRequests { listOf(AccountDeletionRequest("kid", "A", "🦊", 1L), AccountDeletionRequest("kid2", "B", "🦊", 2L)) }

        syncService.unlinkChild("kid")

        assertEquals(listOf("kid2"), syncService.roleChangeRequests.value.map { it.uid })
        assertEquals(listOf("kid2"), syncService.accountDeletionRequests.value.map { it.uid })
    }

    @Test
    fun `when the rules refuse the removal message both sides are deleted without it`() = runTest {
        val fake = useFakeFirestore()
        fake.seed("users/$UID/linkedChildren/kid")
        fake.fail("users/kid/messages/*", FakeFirestore.permissionDenied(), on = FakeFirestore.On.SET)

        syncService.unlinkChild("kid")

        assertEquals(
            listOf(
                FakeFirestore.Write(FakeFirestore.Op.DELETE, "users/$UID/linkedChildren/kid", batched = true),
                FakeFirestore.Write(FakeFirestore.Op.DELETE, "users/kid/linkedParents/$UID", batched = true)
            ),
            fake.writes
        )
        assertNull(syncService.lastError.value)
    }

    @Test
    fun `a failed unlink leaves both sides and is reported`() = runTest {
        val fake = useFakeFirestore()
        fake.seed("users/$UID/linkedChildren/kid")
        fake.seed("users/kid/linkedParents/$UID")
        fake.fail("users/kid/linkedParents/$UID", on = FakeFirestore.On.DELETE)

        syncService.unlinkChild("kid")

        assertTrue(fake.writes.isEmpty())
        assertEquals("sync.error.unlink_failed", syncService.lastError.value)
    }

    @Test
    fun `unlinking a child cancels its reminders, then deletes its adopted courses and forgets the person`() = runTest {
        useFakeFirestore().seed("users/$UID/linkedChildren/kid")
        seedChildCourses()

        syncService.unlinkChild("kid")

        assertChildForgotten()
    }

    @Test
    fun `a child unlinked on another device is forgotten here from the snapshot`() = runTest {
        val fake = useFakeFirestore()
        fake.seed("users/$UID/linkedChildren/kid")
        callPrivate(syncService, "listenToLinkedChildren", UID)
        fake.emit("users/$UID/linkedChildren")
        assertEquals(listOf("kid"), syncService.linkedChildren.value.map { it.uid })
        seedChildCourses()

        fake.remove("users/$UID/linkedChildren/kid")
        fake.emit("users/$UID/linkedChildren")

        assertTrue(syncService.linkedChildren.value.isEmpty())
        assertChildForgotten()
    }

    @Test
    fun `a refused unlink puts the child back, and writes for it go again`() = runTest {
        val fake = useFakeFirestore()
        fake.seed("users/$UID/linkedChildren/kid")
        fake.seed("users/kid/linkedParents/$UID")
        callPrivate(syncService, "listenToLinkedChildren", UID)
        fake.emit("users/$UID/linkedChildren")
        fake.fail("users/kid/linkedParents/$UID", on = FakeFirestore.On.DELETE)

        syncService.unlinkChild("kid")

        assertEquals(listOf("kid"), syncService.linkedChildren.value.map { it.uid })
        assertFalse("kid" in (getPrivateField(syncService, "unlinked") as UnlinkedChildren))
        syncService.uploadSymptomMark("kid", SymptomMark(id = 4L, date = "2026-10-16", notes = "🤧"))
        assertTrue(fake.writes.any { it.path.startsWith("marks/kid/") && it.op == FakeFirestore.Op.SET })
    }

    @Test
    fun `only a server snapshot sweeps, once the dependents are confirmed, a child unlinked while the device was off`() = runTest {
        val fake = useFakeFirestore()
        coEvery { localDataWipe.rowTargets() } returns setOf("gone", DEP)
        every { profileStore.getPersonType("gone") } returns "child"
        every { profileStore.getPersonType(DEP) } returns "dependent"
        (getPrivateField(syncService, "unlinked") as UnlinkedChildren).reset()
        callPrivate(syncService, "listenToLinkedChildren", UID)
        callPrivate(syncService, "sweepUnlinkedChildren", UID)

        fake.emit("users/$UID/linkedChildren", fromCache = true)
        fake.emit("users/$UID/linkedChildren")
        coVerify(exactly = 0) { localDataWipe.rowTargets() }

        val profileManager = getPrivateField(syncService, "profileManager")
        @Suppress("UNCHECKED_CAST")
        (getPrivateField(profileManager, "_dependentsConfirmedFor") as MutableStateFlow<String?>).value = UID

        coVerify(exactly = 1) { localDataWipe.deleteUnlinkedChildData("gone") }
        coVerify(exactly = 0) { localDataWipe.deleteUnlinkedChildData(DEP) }
        verify { profileStore.clearPerson("gone") }
    }

    @Test
    fun `account deletion cancels every reminder before the local wipe`() = runTest {
        seedAccount()
        val own = MedicationEntry(id = 3L, medicationId = 1L, startDate = "2026-09-01", remoteId = 30L)
        coEvery { medications.getUncompletedMedicationEntries() } returns listOf(own)
        seedChildCourses()
        val meds = getPrivateField(syncService, "medicationManager") as MedicationSyncManager
        meds.setDependentMedicationEntries(DEP, listOf(MedicationEntry(id = 8L, medicationId = 1L, startDate = "2026-09-01", targetUid = DEP)))

        assertTrue(syncService.deleteAccount())

        coVerifyOrder {
            reminders.cancelReminder(own)
            localDataWipe.clearAllUserData()
        }
        coVerifyOrder {
            reminders.cancelRemovedPersonReminders("kid", setOf(5L, 50L, 7L, 70L))
            reminders.cancelRemovedPersonReminders(DEP, setOf(8L))
            reminders.forgetAllReminders()
            localDataWipe.clearAllUserData()
        }
    }

    @Test
    fun `a dependent removed on another device is cleaned up here from the server snapshot`() = runTest {
        val fake = useFakeFirestore()
        every { profileStore.getKnownDependentIds(any()) } returns emptySet()
        fake.seed("users/$UID/dependents/$DEP")
        callPrivate(syncService, "listenToDependents", UID)
        fake.emit("users/$UID/dependents")
        assertTrue(fake.activeListenerPaths.contains("marks/$UID/dependents/$DEP/symptomMarks"))
        (getPrivateField(syncService, "diaryManager") as DiarySyncManager).setDependentSymptomMarks(DEP, listOf(mockk(relaxed = true)))

        fake.remove("users/$UID/dependents/$DEP")
        fake.emit("users/$UID/dependents", fromCache = true)
        coVerify(exactly = 0) { localDataWipe.deleteAllForTarget(any()) }

        fake.emit("users/$UID/dependents")

        coVerify(exactly = 1) { localDataWipe.deleteAllForTarget(DEP) }
        verify(exactly = 1) { profileStore.clearPerson(DEP) }
        assertFalse(DEP in syncService.dependentSymptomMarks.value)
        assertTrue(fake.activeListenerPaths.none { it.startsWith("marks/$UID/dependents/$DEP/") })
    }

    @Test
    fun `a dependent left flagged deleting is deleted once per session and cleaned up here`() = runTest {
        val fake = useFakeFirestore()
        every { profileStore.getKnownDependentIds(any()) } returns emptySet()
        fake.seed("users/$UID/dependents/$DEP", mapOf("deleting" to true))
        fake.seed("marks/$UID/dependents/$DEP/symptomMarks/q1")
        callPrivate(syncService, "listenToDependents", UID)

        fake.emit("users/$UID/dependents")

        assertNull(fake.data("users/$UID/dependents/$DEP"))
        assertNull(fake.data("marks/$UID/dependents/$DEP/symptomMarks/q1"))
        coVerify(exactly = 1) { localDataWipe.deleteAllForTarget(DEP) }
        assertNull(syncService.lastError.value)

        fake.seed("users/$UID/dependents/$DEP", mapOf("deleting" to true))
        fake.emit("users/$UID/dependents", fromCache = true)
        fake.emit("users/$UID/dependents")
        assertEquals(mapOf<String, Any?>("deleting" to true), fake.data("users/$UID/dependents/$DEP"))
    }

    @Test
    fun `a failed local cleanup of a dependent removed elsewhere is reported and tried again`() = runTest {
        val fake = useFakeFirestore()
        val known = mutableMapOf<String, Set<String>>()
        every { profileStore.getKnownDependentIds(any()) } answers { known[firstArg()] ?: emptySet() }
        every { profileStore.setKnownDependentIds(any(), any()) } answers { known[firstArg()] = secondArg() }
        coEvery { localDataWipe.deleteAllForTarget(DEP) } throws IllegalStateException("disk full") andThenJust Runs
        fake.seed("users/$UID/dependents/$DEP")
        callPrivate(syncService, "listenToDependents", UID)
        fake.emit("users/$UID/dependents")
        fake.remove("users/$UID/dependents/$DEP")

        fake.emit("users/$UID/dependents")
        assertEquals("sync.error.dependent_local_delete_failed", syncService.lastError.value)
        assertEquals(setOf(DEP), known[UID])

        fake.emit("users/$UID/dependents", fromCache = true)
        fake.emit("users/$UID/dependents")
        coVerify(exactly = 2) { localDataWipe.deleteAllForTarget(DEP) }
        assertEquals(emptySet<String>(), known[UID])

        fake.emit("users/$UID/dependents", fromCache = true)
        fake.emit("users/$UID/dependents")
        coVerify(exactly = 2) { localDataWipe.deleteAllForTarget(DEP) }
    }

    @Test
    fun `a failed resumed deletion keeps the flag, reports nothing and is not tried again this session`() = runTest {
        val fake = useFakeFirestore()
        every { profileStore.getKnownDependentIds(any()) } returns emptySet()
        fake.seed("users/$UID/dependents/$DEP", mapOf("deleting" to true))
        fake.fail("marks/$UID/dependents/$DEP/symptomMarks", on = FakeFirestore.On.READ)
        callPrivate(syncService, "listenToDependents", UID)

        fake.emit("users/$UID/dependents")
        fake.emit("users/$UID/dependents", fromCache = true)
        fake.emit("users/$UID/dependents")

        assertEquals(mapOf<String, Any?>("deleting" to true), fake.data("users/$UID/dependents/$DEP"))
        assertEquals(1, fake.writes.size)
        assertNull(syncService.lastError.value)
        coVerify(exactly = 0) { localDataWipe.deleteAllForTarget(any()) }
    }

    @Test
    fun `a dependent's medication record is written and deleted under the parent's namespace`() = runTest {
        val fake = useFakeFirestore()
        every { profileStore.getKnownDependentIds(any()) } returns emptySet()
        fake.seed("users/$UID/dependents/$DEP")
        callPrivate(syncService, "listenToDependents", UID)
        fake.emit("users/$UID/dependents")
        val writesBefore = fake.writes.size

        syncService.uploadMedicationRecord(DEP, MedicationRecord(id = 41L, name = "Zyrtec", isCustom = true, targetUid = DEP))
        syncService.deleteMedicationRecordRemoteAwait(DEP, 42L)

        assertEquals(
            listOf("marks/$UID/dependents/$DEP/medicationRecords/41", "marks/$UID/dependents/$DEP/medicationRecords/42"),
            fake.writes.drop(writesBefore).map { it.path }
        )
    }

    @Test
    fun `nothing is written for a dependent that is being deleted`() = runTest {
        val fake = useFakeFirestore()
        every { profileStore.getKnownDependentIds(any()) } returns emptySet()
        fake.seed("users/$UID/dependents/$DEP", mapOf("deleting" to true))
        fake.hang("marks/$UID/dependents/$DEP/symptomMarks", on = FakeFirestore.On.READ)
        callPrivate(syncService, "listenToDependents", UID)
        fake.emit("users/$UID/dependents")
        val writesBefore = fake.writes.size

        syncService.uploadSymptomMark(DEP, mockk(relaxed = true))
        syncService.uploadDiaryEntryFull(DEP, mockk(relaxed = true), emptyList(), emptyList(), emptyList())
        listOf<suspend () -> Unit>(
            { syncService.uploadDiaryEntryFullAwait(DEP, mockk(relaxed = true), emptyList(), emptyList(), emptyList()) },
            { syncService.deleteDiaryEntryRemoteAwait(DEP, 1L) },
            { syncService.deleteSymptomMarkRemoteAwait(DEP, 1L) },
            { syncService.deleteMedicationEntryRemoteAwait(DEP, 1L) },
            { syncService.deleteMedicationTakenLogRemoteAwait(DEP, 1L) },
            { syncService.deleteMedicationRecordRemoteAwait(DEP, 1L) },
            { syncService.uploadMedicationTakenLogAwait(DEP, mockk(relaxed = true)) }
        ).forEach { write ->
            val thrown = runCatching { write() }.exceptionOrNull()
            assertTrue(thrown.toString(), thrown is SyncService.DependentBeingDeletedException)
        }
        syncService.uploadMedicationEntry(DEP, mockk(relaxed = true))
        syncService.uploadMedicationTakenLog(DEP, mockk(relaxed = true))
        syncService.uploadMedicationRecord(DEP, mockk(relaxed = true))
        syncService.uploadDependentSymptomMark(UID, DEP, SymptomMark(id = 1L, date = "2026-09-01"))
        syncService.updateDependent(UID, DEP, "Mari", "👤")

        assertEquals(writesBefore, fake.writes.size)
        assertEquals(listOf(FakeFirestore.Write(FakeFirestore.Op.UPDATE, "users/$UID/dependents/$DEP", mapOf("deleting" to true))), fake.writes)
    }

    @Test
    fun `a linked-parents snapshot without parents withdraws the waiting account deletion request`() = runTest {
        val fake = useFakeFirestore()
        every { profileStore.get() } returns UserProfile(pendingDeletion = true)
        fake.seed("users/$UID/profile/data", mapOf("pendingDeletion" to true))
        fake.seed("accountDeletionRequests/$UID", mapOf("nickname" to "Mari"))
        callPrivate(syncService, "listenToLinkedParents", UID)

        fake.emit("users/$UID/linkedParents")
        testScope.runCurrent()

        assertNull(fake.data("accountDeletionRequests/$UID"))
        assertEquals(false, fake.data("users/$UID/profile/data")?.get("pendingDeletion"))
    }

    @Test
    fun `the messages and own request listeners stopped by an error are registered again by the linked-parents snapshot`() = runTest {
        val fake = useFakeFirestore()
        callPrivate(syncService, "listenToMessages", UID)
        callPrivate(syncService, "listenToOwnRoleChangeRequest", UID)
        callPrivate(syncService, "listenToLinkedParents", UID)

        fake.emitError("users/$UID/messages")
        fake.emitError("roleChangeRequests/$UID")
        assertFalse("users/$UID/messages" in fake.activeListenerPaths)
        assertFalse("roleChangeRequests/$UID" in fake.activeListenerPaths)

        fake.emit("users/$UID/linkedParents")

        assertEquals(1, fake.activeListenerPaths.count { it == "users/$UID/messages" })
        assertEquals(1, fake.activeListenerPaths.count { it == "roleChangeRequests/$UID" })
        fake.emit("users/$UID/linkedParents")
        assertEquals(1, fake.activeListenerPaths.count { it == "users/$UID/messages" })
        assertEquals(1, fake.activeListenerPaths.count { it == "roleChangeRequests/$UID" })
    }

    @Test
    fun `Proovi uuesti registers the stopped linked-children and dependents listeners again at once`() = runTest {
        val fake = useFakeFirestore()
        callPrivate(syncService, "listenToLinkedChildren", UID)
        callPrivate(syncService, "listenToDependents", UID)
        fake.emitError("users/$UID/linkedChildren")
        fake.emitError("users/$UID/dependents")

        syncService.reloadOwnData()

        assertEquals(listOf("users/$UID/linkedChildren", "users/$UID/dependents"), fake.removedListenerPaths)
        assertEquals(listOf("users/$UID/linkedParents", "users/$UID/linkedChildren", "users/$UID/dependents"), fake.activeListenerPaths)
    }

    @Test
    fun `signing out leaves no profile listener to come back from a waiting retry`() = runTest {
        val fake = useFakeFirestore()
        callPrivate(syncService, "listenToLinkedChildren", UID)
        callPrivate(syncService, "listenToDependents", UID)
        fake.emitError("users/$UID/linkedChildren")
        fake.emitError("users/$UID/dependents")

        syncService.signOutAndRestore()
        testScope.advanceTimeBy(ListenerRetry.MAX_DELAY * 10)
        testScope.runCurrent()

        assertTrue(fake.activeListenerPaths.toString(), fake.activeListenerPaths.none { it.startsWith("users/$UID/") })
        assertTrue(fake.removedListenerPaths.isEmpty())
    }

    @Test
    fun `a consumed pairing code ends its listener`() = runTest {
        val fake = useFakeFirestore()
        var deleted = 0
        syncService.listenToPairingCodeDeletion("CODE1") { deleted++ }

        fake.emit("pairingCodes/CODE1")

        assertEquals(1, deleted)
        assertEquals(listOf("pairingCodes/CODE1"), fake.removedListenerPaths)
    }

    @Test
    fun `session clear empties every dependent flow`() {
        seedDependentState()

        callPrivateNoArg(syncService, "clearRemoteDataFlows")

        assertTrue(syncService.dependents.value.isEmpty())
        assertTrue(syncService.dependentSymptomMarks.value.isEmpty())
        assertTrue(syncService.dependentDiaryDetails.value.isEmpty())
        assertTrue(syncService.dependentMedicationEntries.value.isEmpty())
    }

    @get:Rule
    val tmp = TemporaryFolder()

    private val marker get() = AccountDeletionMarker(File(tmp.root, AccountDeletionMarker.FILE_NAME).path)

    private fun startWithMarker(
        firebase: IFirebaseProvider = FakeFirebaseProvider.online(auth, db),
        outbox: FakeOutboxRepository = FakeOutboxRepository(),
    ): AccountDeletionGuard {
        val guard = AccountDeletionGuard(marker)
        syncService = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            medications = medications,
            localDataWipe = localDataWipe,
            reminders = reminders,
            firebase = firebase,
            pendingCleanups = cleanups,
            accountDeletionGuard = guard,
            outbox = outbox
        )
        return guard
    }

    @Test
    fun `a process dying after the marks batch leaves the rows queued and the dependents recorded for the next start`() = runTest {
        val outbox = FakeOutboxRepository()
        val guard = AccountDeletionGuard(marker)
        resendAccount(outbox, guard)
        store.beforeCommit = { if (store.commits == 1) store.hangCommit = true }
        val running = launch { syncService.deleteAccount() }
        runCurrent()
        val queued = outbox.pending.toSet()
        verify(exactly = 1) { profileStore.addDependentsToAdopt(setOf(DEP)) }
        running.cancel()
        marker.write(AccountDeletionMarker.Phase.REMOTE, UID)
        anonymousUser(UID, Tasks.forResult(null))

        startWithMarker(outbox = outbox)
        runCurrent()

        assertEquals("the rows stay queued for the outbox (Room survives the process)", 2, queued.size)
        assertEquals(queued, outbox.pending)
        verify(atLeast = 1) { reminders.rescheduleAllReminders() }
        coVerify(exactly = 0) { localDataWipe.clearAllUserData() }
    }

    @Test
    fun `a deletion marks itself before its first read and a process dying in the remote part leaves the marker`() = runTest {
        startWithMarker()
        store = FakeStore(db)
        seedAccount()
        store.hangCommit = true
        val running = launch { syncService.deleteAccount() }
        runCurrent()

        assertEquals(AccountDeletionMarker.State(AccountDeletionMarker.Phase.REMOTE, UID), marker.read())
        running.cancel()
        running.join()
        assertNull(marker.read())
        verify(exactly = 1) { reminders.rescheduleAllReminders() }
    }

    private val backup get() = DeletedMarksBackup(File(tmp.root, DeletedMarksBackup.DIR_NAME).path)
    private fun kept(): Map<String, Map<String, Any?>> = backup.pending().fold(emptyMap()) { all, (_, batch) -> all + batch.docs }

    private val rowless get() = (MARK_COLLECTIONS.map { "marks/$UID/$it/own-$it" } + MARK_COLLECTIONS.map { "marks/$UID/dependents/$DEP/$it/dep-$it" })
        .associateWith { mapOf<String, Any?>("doc" to it.substringAfterLast('/')) }

    @Test
    fun `a process dying after the marks batch has kept the rowless deleted marks on disk since before its commit`() = runTest {
        val outbox = FakeOutboxRepository()
        resendAccount(outbox, AccountDeletionGuard(marker, backup))
        var keptAtFirstCommit: Map<String, Map<String, Any?>>? = null
        store.beforeCommit = {
            if (store.commits == 0) keptAtFirstCommit = kept()
            if (store.commits == 1) store.hangCommit = true
        }
        val running = launch { syncService.deleteAccount() }
        runCurrent()
        running.cancel()
        running.join()

        assertEquals(rowless, keptAtFirstCommit)
        assertEquals("the in-process write-back never landed: all still kept for the next start", rowless, kept())
        assertFalse("rows Room re-sends are not kept", kept().keys.any { it.endsWith("/11") || it.endsWith("/21") })
    }

    @Test
    fun `an in-process write-back that landed leaves the kept copy, and a deletion that succeeds clears it`() = runTest {
        val guard = AccountDeletionGuard(marker, backup)
        resendAccount(FakeOutboxRepository(), guard)
        store.failCommitAt = 2

        assertFalse(syncService.deleteAccount())
        assertTrue("written back as read, then dropped", kept().isEmpty())

        resendAccount(FakeOutboxRepository(), guard)
        backup.save(UID, mapOf("marks/$UID/symptomMarks/older" to emptyMap()))
        assertTrue(syncService.deleteAccount())
        assertTrue("the account is gone: nothing of it is written back", kept().isEmpty())
    }

    @Test
    fun `a deleted mark whose delete this phone still owes is not kept for a write-back`() = runTest {
        resendAccount(FakeOutboxRepository(), AccountDeletionGuard(marker, backup))
        store.seed("marks/$UID/symptomMarks", "51")
        cleanups.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK, 51L, null, 1L))
        store.beforeCommit = { if (store.commits == 1) store.hangCommit = true }
        val running = launch { syncService.deleteAccount() }
        runCurrent()
        running.cancel()
        running.join()

        assertEquals(rowless, kept())
    }

    @Test
    fun `a kept copy that cannot be written leaves the marks batch uncommitted`() = runTest {
        resendAccount(FakeOutboxRepository(), AccountDeletionGuard(marker, backup))
        File(tmp.root, DeletedMarksBackup.DIR_NAME).writeText("a file in the way")

        assertFalse(syncService.deleteAccount())

        assertEquals(0, store.commits)
        assertTrue(store.deleted.isEmpty())
        assertLocalDataKept()
    }

    @Test
    fun `the marker says the remote part is done before the wipe, only the session after it, and goes once finished`() = runTest {
        startWithMarker()
        store = FakeStore(db)
        seedAccount()
        anonymousUser(UID, Tasks.forResult(null))
        var atWipe: AccountDeletionMarker.State? = null
        var atSignOut: AccountDeletionMarker.State? = null
        coEvery { localDataWipe.clearAllUserData() } answers { atWipe = marker.read() }
        every { profileStore.clearProfile() } answers { atSignOut = marker.read() }

        assertTrue(syncService.deleteAccount())

        assertEquals(AccountDeletionMarker.Phase.LOCAL, atWipe?.phase)
        assertEquals(AccountDeletionMarker.Phase.AUTH, atSignOut?.phase)
        assertNull(marker.read())
    }

    @Test
    fun `a marker that cannot be written fails the deletion before anything is read or deleted`() = runTest {
        startWithMarker()
        store = FakeStore(db)
        seedAccount()
        File(tmp.root, "${AccountDeletionMarker.FILE_NAME}/x").apply {
            parentFile!!.mkdirs()
            writeText("x")
        }

        assertFalse(syncService.deleteAccount())

        assertEquals(0, store.commits)
        assertLocalDataKept()
    }

    @Test
    fun `a wipe that fails twice keeps the marker for the next start`() = runTest {
        val guard = startWithMarker()
        store = FakeStore(db)
        seedAccount()
        coEvery { localDataWipe.clearAllUserData() } throws IllegalStateException("disk full")

        assertTrue(syncService.deleteAccount())

        assertEquals(AccountDeletionMarker.State(AccountDeletionMarker.Phase.LOCAL, UID), marker.read())
        assertFalse(guard.since().queueMaySend())
    }

    @Test
    fun `a process dying in the wipe leaves a marker the next start finishes without sending anything first`() = runTest {
        startWithMarker()
        store = FakeStore(db)
        seedAccount()
        anonymousUser(UID, Tasks.forResult(null))
        coEvery { localDataWipe.clearAllUserData() } coAnswers { kotlinx.coroutines.awaitCancellation() }
        launch { syncService.deleteAccount() }
        runCurrent()
        assertEquals(AccountDeletionMarker.State(AccountDeletionMarker.Phase.LOCAL, UID), marker.read())

        val user = anonymousUser(UID, Tasks.forResult(null))
        clearMocks(localDataWipe, answers = true)
        val guard = startWithMarker()
        testScope.runCurrent()

        coVerify(exactly = 1) { localDataWipe.clearAllUserData() }
        verify(exactly = 1) { user.delete() }
        assertTrue(guard.since().queueMaySend())
        assertNull(marker.read())
        coroutineContext.cancelChildren()
    }

    @Test
    fun `a start after a death in the remote part signs in as usual, replans every reminder and clears the marker`() = runTest {
        marker.write(AccountDeletionMarker.Phase.REMOTE, UID)
        anonymousUser(UID, Tasks.forResult(null))

        val guard = startWithMarker()
        testScope.runCurrent()

        assertFalse(guard.running.value)
        verify(exactly = 1) { reminders.rescheduleAllReminders() }
        assertNull(marker.read())
        coVerify(exactly = 0) { localDataWipe.clearAllUserData() }
        verify(exactly = 0) { profileStore.clearProfile() }
        assertEquals("the account was kept", UID, syncService.currentUid.value)
        assertTrue(guard.since().queueMaySend())
    }

    @Test
    fun `a start after the remote part wipes before any queue may send, then closes the deleted session instead of signing it in`() = runTest {
        marker.write(AccountDeletionMarker.Phase.LOCAL, UID)
        val user = anonymousUser(UID, Tasks.forResult(null))
        val course = MedicationEntry(id = 7, medicationId = 1, startDate = "2026-10-01")
        coEvery { medications.getUncompletedMedicationEntries() } returns listOf(course)
        val wipe = CompletableDeferred<Unit>()
        coEvery { localDataWipe.clearAllUserData() } coAnswers { wipe.await() }

        val guard = startWithMarker()
        testScope.runCurrent()

        assertTrue("held while the wipe runs", guard.running.value)
        assertFalse(guard.since().queueMaySend())
        assertNull("the deleted uid is not signed in again", syncService.currentUid.value)
        verify(exactly = 0) { user.delete() }
        verify { reminders.cancelReminder(course) }
        verify { reminders.forgetAllReminders() }

        wipe.complete(Unit)
        testScope.runCurrent()

        assertFalse(guard.running.value)
        assertTrue("wiped: the next account's rows go", guard.since().queueMaySend())
        verify(exactly = 1) { profileStore.clearProfile() }
        verifyOrder {
            user.delete()
            auth.signInAnonymously()
        }
        verify(exactly = 0) { reminders.rescheduleAllReminders() }
        assertNull(marker.read())
        assertNull(syncService.lastError.value)
    }

    @Test
    fun `a start whose wipe fails again keeps the marker and the queues closed, and a later start finishes it`() = runTest {
        marker.write(AccountDeletionMarker.Phase.LOCAL, UID)
        val user = anonymousUser(UID, Tasks.forResult(null))
        coEvery { localDataWipe.clearAllUserData() } throws IllegalStateException("disk full")

        val guard = startWithMarker()
        testScope.advanceTimeBy(5.seconds)
        testScope.runCurrent()

        assertFalse(guard.running.value)
        assertFalse(guard.since().queueMaySend())
        assertEquals(AccountDeletionMarker.State(AccountDeletionMarker.Phase.LOCAL, UID), marker.read())
        assertEquals("sync.error.account_deleted_local_data_left", syncService.lastError.value)
        verify(exactly = 1) { user.delete() }

        val next = anonymousUser("new-anon", Tasks.forResult(null))
        clearMocks(localDataWipe, profileStore, answers = false)
        coEvery { localDataWipe.clearAllUserData() } returns Unit
        val restarted = startWithMarker()
        testScope.runCurrent()

        coVerify(exactly = 1) { localDataWipe.clearAllUserData() }
        verify(exactly = 0) { profileStore.clearProfile() }
        verify(exactly = 0) { next.delete() }
        assertEquals("new-anon", syncService.currentUid.value)
        assertTrue(restarted.since().queueMaySend())
        assertNull(marker.read())
    }

    @Test
    fun `a wipe that never ends at the start releases the guard after its wait and keeps the queues closed`() = runTest {
        marker.write(AccountDeletionMarker.Phase.LOCAL, UID)
        anonymousUser(UID, Tasks.forResult(null))
        coEvery { localDataWipe.clearAllUserData() } coAnswers { kotlinx.coroutines.awaitCancellation() }

        val guard = startWithMarker()
        testScope.runCurrent()
        assertTrue(guard.running.value)

        testScope.advanceTimeBy(InterruptedAccountDeletion.WIPE_TIMEOUT + 1.milliseconds)
        testScope.runCurrent()

        assertFalse("never stuck on the deletion screen", guard.running.value)
        assertFalse(guard.since().queueMaySend())
        assertEquals(AccountDeletionMarker.Phase.LOCAL, marker.read()?.phase)
    }

    @Test
    fun `a start after the wipe only closes the session, and without Firebase keeps the marker for a start with it`() = runTest {
        marker.write(AccountDeletionMarker.Phase.AUTH, UID)
        val offline = startWithMarker(firebase = FakeFirebaseProvider())
        testScope.runCurrent()

        assertFalse(offline.running.value)
        assertTrue(offline.since().queueMaySend())
        coVerify(exactly = 0) { localDataWipe.clearAllUserData() }
        assertEquals(AccountDeletionMarker.State(AccountDeletionMarker.Phase.AUTH, UID), marker.read())

        val user = anonymousUser(UID, Tasks.forResult(null))
        startWithMarker()
        testScope.runCurrent()

        coVerify(exactly = 0) { localDataWipe.clearAllUserData() }
        verify(exactly = 1) { profileStore.clearProfile() }
        verify(exactly = 1) { user.delete() }
        assertNull(marker.read())
    }

    @Test
    fun `a REMOTE marker while Auth already holds another uid is finished as a deletion past its remote part`() = runTest {
        marker.write(AccountDeletionMarker.Phase.REMOTE, UID)
        anonymousUser("new-anon", Tasks.forResult(null))

        val guard = startWithMarker()
        testScope.runCurrent()

        coVerify(exactly = 1) { localDataWipe.clearAllUserData() }
        verify(exactly = 0) { reminders.rescheduleAllReminders() }
        assertTrue(guard.accountDeleted)
        assertTrue(guard.since().queueMaySend())
        assertEquals("new-anon", syncService.currentUid.value)
        assertNull(marker.read())
    }

    @Test
    fun `an unreadable marker only replans and signs in`() = runTest {
        File(tmp.root, AccountDeletionMarker.FILE_NAME).writeText("garbage")
        anonymousUser(UID, Tasks.forResult(null))

        val guard = startWithMarker()
        testScope.runCurrent()

        verify(exactly = 1) { reminders.rescheduleAllReminders() }
        coVerify(exactly = 0) { localDataWipe.clearAllUserData() }
        assertFalse(guard.accountDeleted)
        assertEquals(UID, syncService.currentUid.value)
        assertNull(marker.read())
    }

    @Test
    fun `a start past the remote part without Firebase wipes and keeps only the session step for later`() = runTest {
        marker.write(AccountDeletionMarker.Phase.LOCAL, UID)

        val guard = startWithMarker(firebase = FakeFirebaseProvider())
        testScope.runCurrent()

        coVerify(exactly = 1) { localDataWipe.clearAllUserData() }
        assertFalse(guard.running.value)
        assertTrue(guard.since().queueMaySend())
        assertEquals(AccountDeletionMarker.State(AccountDeletionMarker.Phase.AUTH, UID), marker.read())
    }

    @Test
    fun `a marker that cannot be read is kept for a later start, and the queues hold meanwhile`() = runTest {
        marker.write(AccountDeletionMarker.Phase.LOCAL, UID)
        val file = File(tmp.root, AccountDeletionMarker.FILE_NAME)
        assertTrue(file.setReadable(false))
        anonymousUser(UID, Tasks.forResult(null))

        val guard = startWithMarker()
        testScope.runCurrent()

        assertFalse(guard.running.value)
        coVerify(exactly = 0) { localDataWipe.clearAllUserData() }
        verify(exactly = 1) { reminders.rescheduleAllReminders() }
        assertFalse("it may say LOCAL: nothing is sent", guard.since().queueMaySend())
        assertTrue(file.exists())
        file.setReadable(true)
        assertEquals(AccountDeletionMarker.State(AccountDeletionMarker.Phase.LOCAL, UID), marker.read())
    }

    @Test
    fun `a REMOTE marker without Firebase is kept for a start with it`() = runTest {
        marker.write(AccountDeletionMarker.Phase.REMOTE, UID)

        val guard = startWithMarker(firebase = FakeFirebaseProvider())
        testScope.runCurrent()

        assertFalse(guard.running.value)
        verify(exactly = 1) { reminders.rescheduleAllReminders() }
        coVerify(exactly = 0) { localDataWipe.clearAllUserData() }
        assertEquals(AccountDeletionMarker.State(AccountDeletionMarker.Phase.REMOTE, UID), marker.read())
    }

    @Test
    fun `a start past the remote part with no Auth session clears the deleted profile before the new sign-in`() = runTest {
        marker.write(AccountDeletionMarker.Phase.AUTH, UID)
        clearMocks(auth, answers = false)
        every { auth.currentUser } returns null

        val guard = startWithMarker()
        testScope.runCurrent()

        assertFalse(guard.running.value)
        coVerify(exactly = 0) { localDataWipe.clearAllUserData() }
        verifyOrder {
            profileStore.clearProfile()
            auth.signInAnonymously()
        }
        assertNull(marker.read())
    }

    private fun assertLocalDataKept() {
        coVerify(exactly = 0) { localDataWipe.clearAllUserData() }
        verify(exactly = 0) { profileStore.clearProfile() }
        verify(exactly = 0) { auth.signOut() }
        assertEquals(UID, syncService.currentUid.value)
        assertEquals("sync.error.account_delete_failed", syncService.lastError.value)
    }

    private fun seedAccount() {
        setCurrentUid(UID)
        store.seed("users/$UID/linkedChildren", "kid")
        store.seed("users/$UID/linkedParents", "par")
        store.seed("users/$UID/messages", "m1")
        store.seed("users/$UID/dependents", DEP)
        (MARK_COLLECTIONS + RETIRED_MARK_COLLECTION).forEach {
            store.seed("marks/$UID/$it", "own-$it")
            store.seed("marks/$UID/dependents/$DEP/$it", "dep-$it")
        }
    }

    @Test
    fun `the synced mirrors hide a record a queued delete names for that person until it is confirmed`() = runTest {
        val diary = getPrivateField(syncService, "diaryManager") as DiarySyncManager
        val meds = getPrivateField(syncService, "medicationManager") as MedicationSyncManager
        val own = SymptomMark(id = 1L, date = "2026-09-01", notes = "🌧")
        val kept = SymptomMark(id = 2L, date = "2026-09-01", notes = "🌞")
        val adopted = MedicationEntry(id = 5L, medicationId = 1L, startDate = "2026-09-01", remoteId = 50L)
        diary.setOwnSymptomMarks(listOf(own, kept))
        diary.setDependentSymptomMarks(DEP, listOf(own, kept))
        diary.setOwnDiaryDetails(listOf(DiaryEntryWithDetails(DiaryEntry(id = 1L, date = "2026-09-01"), emptyList(), emptyList(), emptyList())))
        meds.setOwnMedicationEntries(listOf(adopted))

        val markTombstone =
            cleanups.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK, 1L, null, deletedAt = 1L))
        cleanups.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(PendingRemoteCleanup.KIND_DELETE_MEDICATION_ENTRY, 50L, null, deletedAt = 1L))

        assertEquals(listOf(kept), syncService.remoteOwnSymptomMarks.value)
        assertEquals("another person's copy stays", listOf(own, kept), syncService.dependentSymptomMarks.value[DEP])
        assertEquals("another kind's copy stays", 1, syncService.remoteOwnDiaryDetails.value.size)
        assertTrue("a course is named by its remote id", syncService.remoteOwnMedicationEntries.value.isEmpty())

        cleanups.deletePendingRemoteCleanup(markTombstone)

        assertEquals(listOf(own, kept), syncService.remoteOwnSymptomMarks.value)
    }

    @Test
    fun `a dependent's toggled day mark is written once, under the parent's dependents path`() {
        val fake = useFakeFirestore()
        seedDependentState()
        val mark = SymptomMark(id = 77L, date = "2026-10-07")

        syncService.uploadSymptomMark(DEP, mark)
        testScope.runCurrent()

        assertEquals(listOf("marks/$UID/dependents/$DEP/symptomMarks/77"), fake.writes.map { it.path })
    }

    @Test
    fun `a day mark for a dependent being deleted is not uploaded`() {
        val fake = useFakeFirestore()
        seedDependentState()
        val profileManager = getPrivateField(syncService, "profileManager")
        @Suppress("UNCHECKED_CAST")
        (getPrivateField(profileManager, "_deletingDependentIds") as MutableStateFlow<Set<String>>).value = setOf(DEP)

        syncService.uploadSymptomMark(DEP, SymptomMark(id = 78L, date = "2026-10-07"))
        testScope.runCurrent()

        assertTrue(fake.writes.isEmpty())
    }

    @Test
    fun `a refused parent decision is shown in Seaded, a confirmed one is not`() {
        val fake = useFakeFirestore()
        fake.seed("roleChangeRequests/kid", mapOf("nickname" to "Mari"))
        fake.seed("users/kid/linkedParents/$UID")
        fake.fail("users/kid/profile/data", FakeFirestore.permissionDenied(), on = FakeFirestore.On.UPDATE)

        syncService.approveRoleChange("kid")
        testScope.runCurrent()

        assertEquals(RelationCommandErrors.DECISION_FAILED, syncService.lastError.value)
    }

    @Test
    fun `a later confirmed decision clears the earlier decision error`() {
        val fake = useFakeFirestore()
        fake.seed("roleChangeRequests/kid", mapOf("nickname" to "Mari"))
        fake.seed("users/kid/linkedParents/$UID")
        fake.fail("users/kid/profile/data", FakeFirestore.permissionDenied(), on = FakeFirestore.On.UPDATE)
        syncService.approveRoleChange("kid")
        testScope.runCurrent()
        fake.fail("users/kid/profile/data", FakeFirestore.permissionDenied(), on = FakeFirestore.On.READ)

        syncService.denyRoleChange("kid")
        testScope.runCurrent()

        assertEquals(null, syncService.lastError.value)
    }

    private fun seedDependentState() {
        val profileManager = getPrivateField(syncService, "profileManager")
        @Suppress("UNCHECKED_CAST")
        (getPrivateField(profileManager, "_dependents") as MutableStateFlow<List<DependentPerson>>).value =
            listOf(DependentPerson(id = DEP, nickname = "Mari", avatar = "👤", colorIndex = 0))
        val diary = getPrivateField(syncService, "diaryManager") as DiarySyncManager
        diary.setDependentSymptomMarks(DEP, listOf(SymptomMark(id = 1L, date = "2026-09-01")))
        diary.setDependentDiaryDetails(DEP, listOf(mockk<DiaryEntryWithDetails>(relaxed = true)))
        val meds = getPrivateField(syncService, "medicationManager") as MedicationSyncManager
        meds.setDependentMedicationEntries(DEP, listOf(mockk<MedicationEntry>(relaxed = true)))
    }

    private fun seedChildCourses() {
        coEvery { medications.getAllMedicationEntriesTarget("kid") } returns
            listOf(MedicationEntry(id = 5L, medicationId = 1L, startDate = "2026-09-01", targetUid = "kid", remoteId = 50L))
        val meds = getPrivateField(syncService, "medicationManager") as MedicationSyncManager
        meds.setChildrenMedicationEntries("kid", listOf(MedicationEntry(id = 7L, medicationId = 1L, startDate = "2026-09-01", remoteId = 70L)))
    }

    private fun assertChildForgotten() {
        coVerifyOrder {
            reminders.cancelRemovedPersonReminders("kid", setOf(5L, 50L, 7L, 70L))
            localDataWipe.deleteUnlinkedChildData("kid")
        }
        coVerify(exactly = 0) { localDataWipe.deleteAllForTarget(any()) }
        verify { profileStore.clearPerson("kid") }
        assertFalse("kid" in syncService.childrenMedicationEntries.value)
    }

    private fun useFakeFirestore(): FakeFirestore {
        val fake = FakeFirestore()
        val authManager = getPrivateField(syncService, "authManager")
        authManager.javaClass.getDeclaredField("db").apply { isAccessible = true }.set(authManager, fake.db)
        setCurrentUid(UID)
        return fake
    }

    private fun setCurrentUid(uid: String?) {
        val authManager = getPrivateField(syncService, "authManager")
        @Suppress("UNCHECKED_CAST")
        (getPrivateField(authManager, "_currentUid") as MutableStateFlow<String?>).value = uid
    }

    private fun getPrivateField(target: Any, fieldName: String): Any {
        val field = target.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        return field.get(target)!!
    }

    private fun callPrivate(target: Any, methodName: String, arg: String) {
        target.javaClass.getDeclaredMethod(methodName, String::class.java).apply { isAccessible = true }.invoke(target, arg)
    }

    private fun callPrivateNoArg(target: Any, methodName: String) {
        target.javaClass.getDeclaredMethod(methodName).apply { isAccessible = true }.invoke(target)
    }

    private class FakeStore(private val db: FirebaseFirestore) {
        private val docs = mutableMapOf<String, DocumentReference>()
        private val colls = mutableMapOf<String, CollectionReference>()
        private val contents = mutableMapOf<String, List<String>>()
        val failingReads = mutableSetOf<String>()
        val flaggedDependents = mutableSetOf<String>()
        val deleted = mutableListOf<String>()
        val sets = mutableListOf<String>()
        val setData = mutableMapOf<String, Any?>()
        val batches = mutableListOf<List<String>>()
        val batchSizes = mutableListOf<Int>()
        val existing = mutableMapOf<String, String>()
        var failCommit = false
        var failCommitAt: Int? = null
        var beforeCommit: () -> Unit = {}
        var hangCommit = false
        var commits = 0
        var reads = 0
        private var autoIds = 0

        var pendingWrites: Task<Void> = Tasks.forResult(null)
        var readsWhenPendingWritesAwaited: Int? = null

        init {
            every { db.collection(any()) } answers { coll(firstArg()) }
            every { db.batch() } answers { newBatch() }
            every { db.waitForPendingWrites() } answers {
                readsWhenPendingWritesAwaited = reads
                pendingWrites
            }
        }

        fun seed(collectionPath: String, vararg ids: String) {
            contents[collectionPath] = contents[collectionPath].orEmpty() + ids
        }

        private fun coll(path: String): CollectionReference = colls.getOrPut(path) {
            mockk<CollectionReference>(relaxed = true).also { c ->
                every { c.firestore } returns db
                every { c.document(any()) } answers { doc("$path/${firstArg<String>()}") }
                every { c.document() } answers { doc("$path/auto-${++autoIds}") }
                every { c.get(any<Source>()) } answers {
                    reads++
                    if (path in failingReads) Tasks.forException(RuntimeException("offline"))
                    else Tasks.forResult(snapshot(path))
                }
            }
        }

        private fun doc(path: String): DocumentReference = docs.getOrPut(path) {
            mockk<DocumentReference>(relaxed = true).also { d ->
                every { d.firestore } returns db
                every { d.path } returns path
                every { d.id } returns path.substringAfterLast('/')
                every { d.collection(any()) } answers { coll("$path/${firstArg<String>()}") }
                every { d.update(any<String>(), any(), *anyVararg()) } returns Tasks.forResult(null)
                every { d.get(any<Source>()) } answers {
                    reads++
                    val owner = existing[path]
                    Tasks.forResult(
                        mockk<DocumentSnapshot> {
                            every { exists() } returns (owner != null)
                            every { get(any<String>(), any<DocumentSnapshot.ServerTimestampBehavior>()) } answers {
                                if (firstArg<String>() == "uid") owner else null
                            }
                            every { reference } returns d
                        }
                    )
                }
            }
        }

        private fun snapshot(path: String): QuerySnapshot {
            val snapshots = contents[path].orEmpty().map { docId ->
                val ref = doc("$path/$docId")
                mockk<DocumentSnapshot> {
                    every { id } returns docId
                    every { reference } returns ref
                    every { get(any<String>(), any<DocumentSnapshot.ServerTimestampBehavior>()) } answers {
                        when (val field = firstArg<String>()) {
                            ProfileSyncManager.DELETING -> if (docId in flaggedDependents) true else null
                            "nickname", "avatar" -> "$field-$docId"
                            else -> null
                        }
                    }
                    every { data } returns mapOf("doc" to docId)
                }
            }
            return mockk { every { documents } returns snapshots }
        }

        private fun newBatch(): WriteBatch {
            val pending = mutableListOf<String>()
            val pendingSets = mutableListOf<String>()
            val batch = mockk<WriteBatch>()
            every { batch.delete(any()) } answers {
                pending += firstArg<DocumentReference>().path
                batch
            }
            val pendingData = mutableMapOf<String, Any?>()
            every { batch.set(any(), any()) } answers {
                pendingSets += firstArg<DocumentReference>().path
                pendingData[firstArg<DocumentReference>().path] = secondArg()
                batch
            }
            every { batch.commit() } answers {
                beforeCommit()
                commits++
                if (hangCommit) {
                    TaskCompletionSource<Void>().task
                } else if (failCommit || commits == failCommitAt) {
                    Tasks.forException(RuntimeException("offline"))
                } else {
                    batchSizes += pending.size + pendingSets.size
                    deleted += pending
                    sets += pendingSets
                    setData += pendingData
                    batches += listOf(pending + pendingSets)
                    pending.forEach { p ->
                        val parent = p.substringBeforeLast('/')
                        contents[parent]?.let { ids -> contents[parent] = ids - p.substringAfterLast('/') }
                    }
                    Tasks.forResult(null)
                }
            }
            return batch
        }
    }

    @Test
    fun `each linked child gets one removal message in its own batch with its link deletes`() = runTest {
        val fake = parentWithChildren("a", "b")

        assertTrue(syncService.deleteAccount())

        listOf("a", "b").forEach { kid ->
            assertNull(fake.data("users/$UID/linkedChildren/$kid"))
            assertNull(fake.data("users/$kid/linkedParents/$UID"))
            assertEquals("removal", fake.data(removal(kid))?.get("type"))
            assertEquals(childBatch(kid), fake.batches.single { removal(kid) in it }.toSet())
        }
        coVerify(exactly = 1) { localDataWipe.clearAllUserData() }
    }

    @Test
    fun `a child's message that fails otherwise keeps its links, so they are never written apart`() = runTest {
        val fake = parentWithChildren("a")
        fake.fail("users/a/messages/*", on = FakeFirestore.On.SET)

        assertFalse(syncService.deleteAccount())

        assertTrue(fake.data("users/$UID/linkedChildren/a") != null)
        assertTrue(fake.data("users/a/linkedParents/$UID") != null)
        assertTrue(fake.data("users/$UID/profile/data") != null)
        assertLocalDataKept()
    }

    @Test
    fun `when the rules refuse one child's message the others are still told and every link goes`() = runTest {
        val fake = parentWithChildren("a", "b", "c")
        fake.fail("users/b/messages/*", FakeFirestore.permissionDenied(), on = FakeFirestore.On.SET)

        assertTrue(syncService.deleteAccount())

        listOf("a", "b", "c").forEach { kid ->
            assertNull(fake.data("users/$UID/linkedChildren/$kid"))
            assertNull(fake.data("users/$kid/linkedParents/$UID"))
        }
        val told = fake.writes.filter { "/messages/" in it.path && it.op == FakeFirestore.Op.SET }
        assertEquals(listOf(removal("a"), removal("c")), told.map { it.path })
        assertEquals(1, logs.count("SyncTarget") { it.startsWith("A removal message was refused") })
        assertNull(fake.data("users/$UID/profile/data"))
        assertNull(syncService.lastError.value)
    }

    @Test
    fun `a child's links the rules still refuse without the message fail the deletion`() = runTest {
        val fake = parentWithChildren("a")
        fake.fail("users/a/linkedParents/$UID", FakeFirestore.permissionDenied(), on = FakeFirestore.On.DELETE)

        assertFalse(syncService.deleteAccount())

        assertTrue(fake.data("users/a/linkedParents/$UID") != null)
        assertTrue(fake.data("users/$UID/profile/data") != null)
        assertLocalDataKept()
    }

    @Test
    fun `a parent without children sends no message and deletes as before`() = runTest {
        val fake = parentWithChildren()

        assertTrue(syncService.deleteAccount())

        assertTrue(fake.writes.none { "/messages/" in it.path && it.op == FakeFirestore.Op.SET })
        assertNull(fake.data("users/$UID/profile/data"))
    }

    @Test
    fun `a child whose link is inactive gets no message, its links still go`() = runTest {
        val fake = parentWithChildren("a")
        fake.seed("users/$UID/linkedChildren/b", mapOf("isInactive" to true))
        fake.seed("users/b/linkedParents/$UID")

        assertTrue(syncService.deleteAccount())

        assertNull(fake.data("users/$UID/linkedChildren/b"))
        assertNull(fake.data("users/b/linkedParents/$UID"))
        assertTrue(fake.writes.none { it.path.startsWith("users/b/messages/") })
        assertEquals("removal", fake.data(removal("a"))?.get("type"))
    }

    @Test
    fun `with many children and parents no child's batch or parent pair is split`() = runTest {
        val kids = List(170) { "k$it" }
        val parents = List(300) { "p$it" }
        val fake = parentWithChildren(*kids.toTypedArray())
        parents.forEach {
            fake.seed("users/$UID/linkedParents/$it")
            fake.seed("users/$it/linkedChildren/$UID")
        }

        assertTrue(syncService.deleteAccount())

        kids.forEach { kid -> assertEquals(childBatch(kid), fake.batches.single { removal(kid) in it }.toSet()) }
        parents.forEach { p ->
            val pair = setOf("users/$UID/linkedParents/$p", "users/$p/linkedChildren/$UID")
            assertTrue(fake.batches.single { "users/$UID/linkedParents/$p" in it }.containsAll(pair))
            assertNull(fake.data("users/$p/linkedChildren/$UID"))
        }
        assertTrue(fake.batches.all { it.size <= 500 })
    }

    @Test
    fun `message-less groups are chunked at 500 writes without splitting a pair`() {
        val ref = mockk<dev.gitlive.firebase.firestore.DocumentReference>()
        val groups = List(251) { BatchGroup(listOf(ref, ref)) } + BatchGroup(listOf(ref))

        val chunks = chunkGroups(groups)

        assertEquals(listOf(250, 2), chunks.map { it.size })
        assertEquals(listOf(500, 3), chunks.map { c -> c.sumOf { it.size } })
        assertEquals(groups, chunks.flatten())
        assertTrue(chunkGroups(emptyList()).isEmpty())
    }

    @Test
    fun `the child is told in its own batch and the anonymous Auth user is deleted before the new sign-in`() = runTest {
        seedAccount()
        val user = anonymousUser(UID, Tasks.forResult(null))

        assertTrue(syncService.deleteAccount())

        assertEquals(listOf("users/kid/messages/removal_$UID"), store.sets)
        assertEquals(childBatch("kid"), store.batches.single { "users/kid/messages/removal_$UID" in it }.toSet())
        verifyOrder {
            user.delete()
            auth.signInAnonymously()
        }
        verify(exactly = 0) { auth.signOut() }
        assertNull(syncService.currentUid.value)
        assertNull(syncService.lastError.value)
    }

    @Test
    fun `an Auth delete that needs a recent login only signs out, and the deletion is done`() = runTest {
        seedAccount()
        val user = anonymousUser(UID, Tasks.forException(mockk<FirebaseAuthRecentLoginRequiredException>(relaxed = true)))

        assertTrue(syncService.deleteAccount())

        verifyOrder {
            user.delete()
            auth.signOut()
            auth.signInAnonymously()
        }
        assertEquals(1, logs.count("AuthSyncManager") { it.startsWith("Deleting the anonymous user failed") })
        coVerify(exactly = 1) { localDataWipe.clearAllUserData() }
        assertNull(syncService.lastError.value)
    }

    @Test
    fun `an Auth delete that fails or never answers offline only signs out`() = runTest {
        val failures = listOf(
            Tasks.forException<Void>(mockk<FirebaseNetworkException>(relaxed = true)) to "Deleting the anonymous user failed",
            TaskCompletionSource<Void>().task to "Deleting the anonymous user timed out"
        )
        failures.forEach { (task, logLine) ->
            seedAccount()
            val user = anonymousUser(UID, task)

            assertTrue(syncService.deleteAccount())

            verify(exactly = 1) { user.delete() }
            verify(exactly = 1) { auth.signOut() }
            verify(exactly = 1) { auth.signInAnonymously() }
            assertEquals(1, logs.count("AuthSyncManager") { it.startsWith(logLine) })
            assertNull(syncService.lastError.value)
        }
    }

    @Test
    fun `no user, another uid or a non-anonymous user is only signed out, never deleted`() = runTest {
        val others = listOf(null, anonymousUser("someone-else", Tasks.forResult(null)), anonymousUser(UID, Tasks.forResult(null), anonymous = false))
        others.forEach { user ->
            seedAccount()
            clearMocks(auth, answers = false)
            every { auth.currentUser } returns user

            assertTrue(syncService.deleteAccount())

            user?.let { verify(exactly = 0) { it.delete() } }
            verify(exactly = 1) { auth.signOut() }
            verify(exactly = 1) { auth.signInAnonymously() }
        }
        assertEquals(3, logs.count("AuthSyncManager") { it.startsWith("The signed-in user is not the deleted anonymous account") })
    }

    @Test
    fun `a new anonymous session with the deleted uid is logged`() = runTest {
        seedAccount()
        anonymousUser(UID, Tasks.forException(mockk<FirebaseNetworkException>(relaxed = true)))
        val sameUser = mockk<FirebaseUser>(relaxed = true) { every { uid } returns UID }
        every { auth.signInAnonymously() } returns Tasks.forResult(mockk<AuthResult> { every { user } returns sameUser })

        assertTrue(syncService.deleteAccount())

        assertEquals(1, logs.count("AuthSyncManager", "The new anonymous session has the deleted account's uid"))
    }

    private fun anonymousUser(uid: String, delete: Task<Void>, anonymous: Boolean = true): FirebaseUser {
        clearMocks(auth, answers = false)
        val user = mockk<FirebaseUser> {
            every { this@mockk.uid } returns uid
            every { isAnonymous } returns anonymous
            every { delete() } returns delete
        }
        every { auth.currentUser } returns user
        return user
    }

    private fun removal(kid: String) = "users/$kid/messages/removal_$UID"

    private fun childBatch(kid: String) = setOf("users/$UID/linkedChildren/$kid", "users/$kid/linkedParents/$UID", removal(kid))

    private fun parentWithChildren(vararg kids: String): FakeFirestore {
        val fake = useFakeFirestore()
        fake.seed("users/$UID/profile/data")
        kids.forEach {
            fake.seed("users/$UID/linkedChildren/$it")
            fake.seed("users/$it/linkedParents/$UID")
        }
        return fake
    }

    private companion object {
        const val UID = "me"
        const val PARENT = "parent"
        const val DEP = "dep1"
    }
}
