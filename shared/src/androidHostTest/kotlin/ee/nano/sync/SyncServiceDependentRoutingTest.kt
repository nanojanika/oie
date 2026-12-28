package ee.nano.sync

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeFirebaseProvider
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.remoteCleanupFlusher
import ee.nano.testsupport.syncService
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart.UNDISPATCHED
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class SyncServiceDependentRoutingTest {

    @get:Rule
    val appLog = AppLogRule()

    private val scope = TestScope(StandardTestDispatcher())
    private val fakeFirestore = FakeFirestore()
    private val db = fakeFirestore.nativeDb
    private val queue = FakePendingCleanupRepository()
    private val order = RemoteWriteOrder()
    private lateinit var service: SyncService
    private val guard = AccountDeletionGuard()
    private val clock = TestClock("2026-10-16T09:00:00Z")
    private lateinit var marks: CollectionReference
    private lateinit var dependentRoot: DocumentReference
    private lateinit var ownRoot: DocumentReference

    @Before
    fun setup() {
        mockkStatic(FieldValue::class)
        every { FieldValue.serverTimestamp() } returns mockk()
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        service = syncService(
            context = mockk<Context>(relaxed = true),
            scope = scope,
            profileStore = mockk<UserProfileStore>(relaxed = true),
            medications = FakeMedicationRepository(),
            firebase = FakeFirebaseProvider.online(mockk<FirebaseAuth>(relaxed = true), db),
            pendingCleanups = queue,
            writeOrder = order,
            accountDeletionGuard = guard,
            clock = clock
        )
        scope.runCurrent()
        currentUid().value = ME
        marks = mockk(relaxed = true)
        ownRoot = mockk()
        val parentDependents = mockk<CollectionReference>()
        dependentRoot = mockk()
        every { db.collection("marks") } returns marks
        every { marks.document(ME) } returns ownRoot
        every { ownRoot.collection("dependents") } returns parentDependents
        every { parentDependents.document(DEP) } returns dependentRoot
    }

    @After
    fun tearDown() {
        service.dispose()
        unmockkStatic(Log::class)
        unmockkStatic(FieldValue::class)
    }

    private fun currentUid(): MutableStateFlow<String?> = stateField(field(service, "authManager"), "_currentUid")

    private fun serverListsDependent() {
        val profileManager = field(service, "profileManager")
        stateField<List<DependentPerson>>(profileManager, "_dependents").value = listOf(DependentPerson(DEP, "Mari", "👤", 0))
        stateField<String?>(profileManager, "_dependentsConfirmedFor").value = ME
    }

    private fun document(root: DocumentReference, collection: String, id: Long): DocumentReference {
        val coll = mockk<CollectionReference>()
        val doc = mockk<DocumentReference>()
        every { root.collection(collection) } returns coll
        every { coll.document(id.toString()) } returns doc
        every { doc.set(any<Map<String, Any?>>()) } returns Tasks.forResult(null)
        every { doc.delete() } returns Tasks.forResult(null)
        return doc
    }

    @Test
    fun `a Room-backed write for a person not placed yet sends nothing live and is left to the outbox`() {
        val wrongDoc = document(mockk<DocumentReference>().also { every { marks.document(DEP) } returns it }, "symptomMarks", 77L)
        val dependentDoc = document(dependentRoot, "symptomMarks", 77L)
        val sent = mutableListOf<SentRecord>()
        scope.backgroundScope.launch { service.uploaded.collect { sent += it } }
        scope.runCurrent()

        service.uploadSymptomMark(DEP, SymptomMark(id = 77L, date = DAY, notes = "🤧"))
        serverListsDependent()
        scope.runCurrent()

        verify(exactly = 0) { wrongDoc.set(any<Map<String, Any?>>()) }
        verify(exactly = 0) { dependentDoc.set(any<Map<String, Any?>>()) }
        assertTrue("no row is confirmed: it stays PENDING for the outbox", sent.isEmpty())

        val write = scope.async { service.uploadSymptomMarkAwait(DEP, SymptomMark(id = 77L, date = DAY, notes = "🤧")) }
        scope.runCurrent()
        assertTrue(write.isCompleted)
        verify(exactly = 1) { dependentDoc.set(any<Map<String, Any?>>()) }
    }

    @Test
    fun `a remote-only taken fact for a person not placed yet goes to the dependent once the list arrives`() {
        val fact = document(dependentRoot, "medicationTakenLogs", FACT_ID)

        service.uploadMedicationTakenLog(DEP, takenLog, remoteOnly = true)
        scope.runCurrent()
        verify(exactly = 0) { fact.set(any<Map<String, Any?>>()) }

        serverListsDependent()
        scope.runCurrent()

        verify(exactly = 1) { fact.set(any<Map<String, Any?>>()) }
        verify(exactly = 0) { marks.document(DEP) }
    }

    @Test
    fun `a remote-only write whose delete was queued during the wait is dropped`() {
        val fact = document(dependentRoot, "medicationTakenLogs", FACT_ID)
        service.uploadMedicationTakenLog(DEP, takenLog, remoteOnly = true)
        scope.runCurrent()

        scope.launch {
            queue.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(PendingRemoteCleanup.KIND_DELETE_MEDICATION_TAKEN_LOG, FACT_ID, DEP, 1L))
        }
        scope.runCurrent()
        serverListsDependent()
        scope.runCurrent()

        verify(exactly = 0) { fact.set(any<Map<String, Any?>>()) }
    }

    @Test
    fun `a held write whose delete was issued and acknowledged before it ran recreates nothing`() {
        val fact = document(dependentRoot, "medicationTakenLogs", FACT_ID)
        val deletes =
            remoteCleanupFlusher(service, FakeUserProfileRepository(), pendingCleanups = queue, scope = scope.backgroundScope, writeOrder = order).remoteDeletes
        service.uploadMedicationTakenLog(DEP, takenLog, remoteOnly = true)
        scope.runCurrent()

        stateField<List<DependentPerson>>(field(service, "profileManager"), "_dependents").value = listOf(DependentPerson(DEP, "Mari", "👤", 0))
        deletes.queueRemoteDelete(PendingRemoteCleanup.KIND_DELETE_MEDICATION_TAKEN_LOG, FACT_ID, DEP, sendTo = DEP)
        verify(exactly = 1) { fact.delete() }
        assertTrue("acknowledged: no tombstone row is left", queue.cleanups.isEmpty())
        scope.runCurrent()

        verify(exactly = 0) { fact.set(any<Map<String, Any?>>()) }
    }

    @Test
    fun `a remote-only write still unplaced after the wait is not sent and shows the write-rejected card`() {
        val fact = document(dependentRoot, "medicationTakenLogs", FACT_ID)
        service.uploadMedicationTakenLog(DEP, takenLog, remoteOnly = true)
        scope.runCurrent()
        assertFalse(service.writeRejected.value)

        scope.advanceTimeBy(DependentTargetResolver.DEPENDENTS_WAIT + 1.milliseconds)
        scope.runCurrent()

        verify(exactly = 0) { fact.set(any<Map<String, Any?>>()) }
        assertTrue(service.writeRejected.value)
    }

    @Test
    fun `a remote-only write is dropped when the user changed during the wait`() {
        val fact = document(dependentRoot, "medicationTakenLogs", FACT_ID)
        service.uploadMedicationTakenLog(DEP, takenLog, remoteOnly = true)
        scope.runCurrent()

        currentUid().value = "someone-else"
        serverListsDependent()
        scope.runCurrent()

        verify(exactly = 0) { fact.set(any<Map<String, Any?>>()) }
        assertFalse("a user change is no failure", service.writeRejected.value)
    }

    @Test
    fun `two remote-only edits before the list loads end with the newer one on the server`() {
        val course = document(dependentRoot, "medicationEntries", 900L)
        val payloads = mutableListOf<Map<String, Any?>>()
        every { course.set(any<Map<String, Any?>>()) } answers {
            @Suppress("UNCHECKED_CAST")
            payloads += firstArg<Any>() as Map<String, Any?>
            Tasks.forResult(null)
        }
        val entry = MedicationEntry(id = 900L, medicationId = 40L, startDate = DAY, targetUid = DEP)

        service.uploadMedicationEntry(DEP, entry.copy(notes = "older"), null, remoteOnly = true)
        service.uploadMedicationEntry(DEP, entry.copy(notes = "newer"), null, remoteOnly = true)
        serverListsDependent()
        scope.runCurrent()

        assertEquals(listOf("older", "newer"), payloads.map { it["notes"] })
    }

    @Test
    fun `a write of a record held back waits behind it, also once the person is known`() {
        val course = document(dependentRoot, "medicationEntries", 900L)
        val payloads = mutableListOf<Any?>()
        every { course.set(any<Map<String, Any?>>()) } answers {
            payloads += firstArg<Map<String, Any?>>()["notes"]
            Tasks.forResult(null)
        }
        val entry = MedicationEntry(id = 900L, medicationId = 40L, startDate = DAY, targetUid = DEP)

        service.uploadMedicationEntry(DEP, entry.copy(notes = "held"), null, remoteOnly = true)
        stateField<List<DependentPerson>>(field(service, "profileManager"), "_dependents").value = listOf(DependentPerson(DEP, "Mari", "👤", 0))
        service.uploadMedicationEntry(DEP, entry.copy(notes = "later"), null)
        scope.runCurrent()

        assertEquals(listOf("held", "later"), payloads)
    }

    @Test
    fun `a live write carries the graph clock's send time`() {
        val doc = document(ownRoot, "symptomMarks", 77L)
        val sent = slot<Map<String, Any?>>()
        every { doc.set(capture(sent)) } returns Tasks.forResult(null)

        service.uploadSymptomMark(ME, SymptomMark(id = 77L, date = DAY, notes = "🤧", updatedAt = 5L))

        assertEquals(clock.nowMillis(), sent.captured["updatedAt"])
    }

    @Test
    fun `a mark and a quick unmark reach Firestore in that order`() {
        val doc = document(ownRoot, "symptomMarks", 77L)

        service.uploadSymptomMark(ME, SymptomMark(id = 77L, date = DAY, notes = "🤧"))
        verify(exactly = 1) { doc.set(any<Map<String, Any?>>()) }
        scope.launch { service.deleteSymptomMarkRemoteAwait(ME, 77L) }
        scope.runCurrent()

        verifyOrder {
            doc.set(any<Map<String, Any?>>())
            doc.delete()
        }
    }

    @Test
    fun `a write held for a child goes nowhere once the child is unlinked, nor does a later one`() {
        val childRoot = mockk<DocumentReference>()
        every { marks.document(KID) } returns childRoot
        val fact = document(childRoot, "medicationTakenLogs", FACT_ID)
        service.uploadMedicationTakenLog(KID, takenLog, remoteOnly = true)
        scope.runCurrent()

        service.unlinkChild(KID)
        serverListsDependent()
        scope.runCurrent()
        service.uploadMedicationTakenLog(KID, takenLog, remoteOnly = false)
        val awaited = scope.async { runCatching { service.uploadMedicationTakenLogAwait(KID, takenLog) } }
        scope.runCurrent()

        verify(exactly = 0) { fact.set(any<Map<String, Any?>>()) }
        val thrown = awaited.getCompleted().exceptionOrNull()
        assertTrue("the outbox's write is dropped quietly: $thrown", thrown is SyncService.ChildUnlinkedException)
        assertFalse("a dropped write is no failure", service.writeRejected.value)
    }

    @Test
    fun `a write held before an unlink is not sent after the child is linked again`() {
        val childRoot = mockk<DocumentReference>()
        every { marks.document(KID) } returns childRoot
        val fact = document(childRoot, "medicationTakenLogs", FACT_ID)
        service.uploadMedicationTakenLog(KID, takenLog, remoteOnly = true)
        scope.runCurrent()

        service.unlinkChild(KID)
        (field(service, "unlinked") as UnlinkedChildren).onListed(KID)
        stateField<List<LinkedChild>>(field(service, "profileManager"), "_linkedChildren").value = listOf(LinkedChild(KID, "Mia", "🦊", 0))
        serverListsDependent()
        scope.runCurrent()
        verify(exactly = 0) { fact.set(any<Map<String, Any?>>()) }

        service.uploadMedicationTakenLog(KID, takenLog, remoteOnly = true)
        scope.runCurrent()
        verify(exactly = 1) { fact.set(any<Map<String, Any?>>()) }
    }

    private val takenLog = MedicationTakenLog(id = 17L, medicationEntryId = 42L, date = DAY, takenByUid = ME)

    private fun field(target: Any, name: String): Any =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(target)!!

    @Suppress("UNCHECKED_CAST")
    private fun <T> stateField(target: Any, name: String): MutableStateFlow<T> = field(target, name) as MutableStateFlow<T>

    @Test
    fun `a held write is not sent while an account deletion that started during its wait runs, and is sent once it kept the account`() {
        val fact = document(dependentRoot, "medicationTakenLogs", FACT_ID)
        service.uploadMedicationTakenLog(DEP, takenLog, remoteOnly = true)
        scope.runCurrent()
        val release = CompletableDeferred<Unit>()
        scope.launch(start = UNDISPATCHED) { guard.runIfFree(Unit) { release.await() } }

        serverListsDependent()
        scope.runCurrent()

        verify(exactly = 0) { fact.set(any<Map<String, Any?>>()) }
        release.complete(Unit)
        scope.runCurrent()
        verify(exactly = 1) { fact.set(any<Map<String, Any?>>()) }
    }

    @Test
    fun `a remote-only write made during a deletion that deleted the account is not sent to the next one`() {
        val fact = document(dependentRoot, "medicationTakenLogs", FACT_ID)
        serverListsDependent()
        val release = CompletableDeferred<Unit>()
        scope.launch(start = UNDISPATCHED) {
            guard.runIfFree(Unit) {
                release.await()
                guard.remoteFinished()
            }
        }

        service.uploadMedicationTakenLog(DEP, takenLog, remoteOnly = true)
        currentUid().value = "new-anonymous"
        release.complete(Unit)
        scope.runCurrent()

        verify(exactly = 0) { fact.set(any<Map<String, Any?>>()) }
    }

    @Test
    fun `after a deletion that left its rows on the device no live write is sent`() {
        val fact = document(dependentRoot, "medicationTakenLogs", FACT_ID)
        serverListsDependent()
        runBlocking {
            guard.runIfFree(Unit) {
                guard.remoteFinished()
                guard.localWipeFailed()
            }
        }

        service.uploadMedicationTakenLog(DEP, takenLog, remoteOnly = true)
        scope.runCurrent()

        verify(exactly = 0) { fact.set(any<Map<String, Any?>>()) }
    }

    private companion object {
        const val ME = "parent-123"
        const val DEP = "dependent-456"
        const val KID = "child-789"
        const val DAY = "2026-10-16"
        val FACT_ID = medicationTakenFactId(42L, DAY)
    }
}
