package ee.nano.sync

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.DiaryEntryWithDetails
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.notification.MedicationReminderScheduler
import ee.nano.testsupport.FakeFirestore
import io.mockk.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncServiceDeletionTest {

    private val context = mockk<Context>(relaxed = true)
    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val dao = mockk<DiaryDao>(relaxed = true)
    private val testScope = TestScope(UnconfinedTestDispatcher())
    private val auth = mockk<FirebaseAuth>(relaxed = true)
    private val db = mockk<FirebaseFirestore>(relaxed = true)
    private lateinit var store: FakeStore
    private lateinit var syncService: SyncService

    @Before
    fun setup() {
        mockkStatic(FirebaseAuth::class)
        mockkStatic(FirebaseFirestore::class)
        mockkStatic(FieldValue::class)
        every { FirebaseAuth.getInstance() } returns auth
        every { FirebaseFirestore.getInstance() } returns db
        every { FieldValue.serverTimestamp() } returns mockk()
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        mockkObject(MedicationReminderScheduler)
        every { MedicationReminderScheduler.cancelReminder(any(), any(), any()) } just Runs
        every { profileStore.get() } returns UserProfile()

        syncService = SyncService(context, testScope, profileStore, dao)
        store = FakeStore(db)
    }

    @After
    fun tearDown() {
        unmockkObject(MedicationReminderScheduler)
        unmockkStatic(Log::class, FieldValue::class, FirebaseFirestore::class, FirebaseAuth::class)
    }

    @Test
    fun `deleting a dependent removes all six collections, the doc, Room rows and flows`() = runTest {
        setCurrentUid(PARENT)
        MARK_COLLECTIONS.forEach { store.seed("marks/$PARENT/dependents/$DEP/$it", "x-$it") }
        seedDependentState()

        assertTrue(syncService.deleteDependent(PARENT, DEP))

        val expected = MARK_COLLECTIONS.map { "marks/$PARENT/dependents/$DEP/$it/x-$it" } + "users/$PARENT/dependents/$DEP"
        assertEquals(expected.toSet(), store.deleted.toSet())
        coVerify(exactly = 1) { dao.deleteAllForTarget(DEP) }
        assertTrue(syncService.dependents.value.isEmpty())
        assertEquals("users/$PARENT/dependents/$DEP", store.deleted.last())
        assertFalse(DEP in syncService.dependentSymptomMarks.value)
        assertFalse(DEP in syncService.dependentQuickMarks.value)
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

        coVerify(exactly = 0) { dao.deleteAllForTarget(any()) }
        assertEquals(listOf(DEP), syncService.dependents.value.map { it.id })
        assertTrue(DEP in syncService.dependentQuickMarks.value)
        assertTrue(DEP in syncService.dependentDiaryDetails.value)
        assertTrue(syncService.lastError.value!!.startsWith("Isiku kustutamine ebaõnnestus"))
    }

    @Test
    fun `a failed dependent read commits nothing`() = runTest {
        setCurrentUid(PARENT)
        seedDependentState()
        store.failingReads += "marks/$PARENT/dependents/$DEP/medicationTakenLogs"

        assertFalse(syncService.deleteDependent(PARENT, DEP))

        assertEquals(0, store.commits)
        coVerify(exactly = 0) { dao.deleteAllForTarget(any()) }
        assertEquals(listOf(DEP), syncService.dependents.value.map { it.id })
    }

    @Test
    fun `a dependent commit that never completes times out and keeps everything`() = runTest {
        setCurrentUid(PARENT)
        MARK_COLLECTIONS.forEach { store.seed("marks/$PARENT/dependents/$DEP/$it", "x-$it") }
        seedDependentState()
        store.hangCommit = true

        assertFalse(syncService.deleteDependent(PARENT, DEP))

        coVerify(exactly = 0) { dao.deleteAllForTarget(any()) }
        assertEquals(listOf(DEP), syncService.dependents.value.map { it.id })
        assertTrue(syncService.lastError.value!!.startsWith("Isiku kustutamine ebaõnnestus"))
    }

    @Test
    fun `dependent reminders are cancelled before the Room rows are deleted`() = runTest {
        setCurrentUid(PARENT)
        seedDependentState()
        coEvery { dao.getAllMedicationEntriesTarget(DEP) } returns
            listOf(MedicationEntry(id = 5L, medicationId = 1L, startDate = "2026-09-01", targetUid = DEP, remoteId = 50L))

        assertTrue(syncService.deleteDependent(PARENT, DEP))

        coVerifyOrder {
            MedicationReminderScheduler.cancelReminder(any(), 5L, DEP)
            dao.deleteAllForTarget(DEP)
        }
        verify { MedicationReminderScheduler.cancelReminder(any(), 50L, DEP) }
    }

    @Test
    fun `a local cleanup failure is reported but the deleted dependent still leaves the list`() = runTest {
        setCurrentUid(PARENT)
        seedDependentState()
        coEvery { dao.deleteAllForTarget(DEP) } throws IllegalStateException("disk full")

        assertTrue(syncService.deleteDependent(PARENT, DEP))

        assertTrue(syncService.dependents.value.isEmpty())
        assertFalse(DEP in syncService.dependentQuickMarks.value)
        assertTrue(syncService.lastError.value!!.startsWith("Isiku kohalike andmete kustutamine ebaõnnestus"))
    }

    @Test
    fun `deleting the account removes own, dependent, link, request and message docs, then wipes locally`() = runTest {
        seedAccount()

        assertTrue(syncService.deleteAccount())

        val expected = listOf(
            "users/$UID/profile/data",
            "users/$UID/linkedChildren/kid", "users/kid/linkedParents/$UID",
            "users/$UID/linkedParents/par", "users/par/linkedChildren/$UID",
            "roleChangeRequests/$UID", "accountDeletionRequests/$UID",
            "users/$UID/messages/m1",
            "users/par/messages/role_request_$UID", "users/par/messages/delete_request_$UID",
            "users/$UID/dependents/$DEP"
        ) + MARK_COLLECTIONS.map { "marks/$UID/$it/own-$it" } +
            MARK_COLLECTIONS.map { "marks/$UID/dependents/$DEP/$it/dep-$it" }
        assertEquals(expected.toSet(), store.deleted.toSet())
        val order = store.deleted
        val lastData = order.indexOf("accountDeletionRequests/$UID")
        assertTrue(expected.filter { it.startsWith("marks/") || "/messages/" in it }.all { order.indexOf(it) < lastData })
        assertTrue(order.indexOf("users/$UID/dependents/$DEP") > lastData)
        assertTrue(order.indexOf("users/$UID/linkedChildren/kid") > order.indexOf("users/$UID/dependents/$DEP"))
        assertEquals("users/$UID/profile/data", order.last())
        assertEquals(4, store.commits)
        coVerify(exactly = 1) { dao.clearAllUserData() }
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

        assertTrue("marks/$UID/quickMarks/own-quickMarks" in store.deleted)
        assertFalse(store.deleted.any { it.startsWith("users/$UID/dependents/") || "/linked" in it || it.endsWith("profile/data") })
        assertLocalDataKept()
    }

    @Test
    fun `an account commit that never completes times out without a local wipe`() = runTest {
        seedAccount()
        store.hangCommit = true

        assertFalse(syncService.deleteAccount())

        assertLocalDataKept()
    }

    @Test
    fun `account deletion commits in batches of at most 500`() = runTest {
        seedAccount()
        store.seed("marks/$UID/quickMarks", *Array(600) { "q$it" })

        assertTrue(syncService.deleteAccount())

        assertEquals(5, store.commits)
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
        coVerify(exactly = 1) { dao.clearAllUserData() }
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
        coVerify(exactly = 1) { dao.clearAllUserData() }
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
    fun `session clear empties every dependent flow`() {
        seedDependentState()

        callPrivateNoArg(syncService, "clearRemoteDataFlows")

        assertTrue(syncService.dependents.value.isEmpty())
        assertTrue(syncService.dependentSymptomMarks.value.isEmpty())
        assertTrue(syncService.dependentQuickMarks.value.isEmpty())
        assertTrue(syncService.dependentDiaryDetails.value.isEmpty())
        assertTrue(syncService.dependentMedicationEntries.value.isEmpty())
    }

    private fun assertLocalDataKept() {
        coVerify(exactly = 0) { dao.clearAllUserData() }
        verify(exactly = 0) { profileStore.clearProfile() }
        verify(exactly = 0) { auth.signOut() }
        assertEquals(UID, syncService.currentUid.value)
        assertTrue(syncService.lastError.value!!.startsWith("Konto kustutamine ebaõnnestus"))
    }

    private fun seedAccount() {
        setCurrentUid(UID)
        store.seed("users/$UID/linkedChildren", "kid")
        store.seed("users/$UID/linkedParents", "par")
        store.seed("users/$UID/messages", "m1")
        store.seed("users/$UID/dependents", DEP)
        MARK_COLLECTIONS.forEach {
            store.seed("marks/$UID/$it", "own-$it")
            store.seed("marks/$UID/dependents/$DEP/$it", "dep-$it")
        }
    }

    private fun seedDependentState() {
        val profileManager = getPrivateField(syncService, "profileManager")
        @Suppress("UNCHECKED_CAST")
        (getPrivateField(profileManager, "_dependents") as MutableStateFlow<List<DependentPerson>>).value =
            listOf(DependentPerson(id = DEP, nickname = "Mari", avatar = "👤", colorIndex = 0))
        val diary = getPrivateField(syncService, "diaryManager") as DiarySyncManager
        diary.setDependentSymptomMarks(DEP, listOf(SymptomMark(id = 1L, date = "2026-09-01")))
        diary.setDependentQuickMarks(DEP, listOf(mockk<QuickMark>(relaxed = true)))
        diary.setDependentDiaryDetails(DEP, listOf(mockk<DiaryEntryWithDetails>(relaxed = true)))
        val meds = getPrivateField(syncService, "medicationManager") as MedicationSyncManager
        meds.setDependentMedicationEntries(DEP, listOf(mockk<MedicationEntry>(relaxed = true)))
    }

    private fun useFakeFirestore(): FakeFirestore {
        val fake = FakeFirestore()
        val authManager = getPrivateField(syncService, "authManager")
        authManager.javaClass.getDeclaredField("db").apply { isAccessible = true }.set(authManager, fake.db)
        setCurrentUid(UID)
        return fake
    }

    private fun setCurrentUid(uid: String) {
        val authManager = getPrivateField(syncService, "authManager")
        @Suppress("UNCHECKED_CAST")
        (getPrivateField(authManager, "_currentUid") as MutableStateFlow<String?>).value = uid
    }

    private fun getPrivateField(target: Any, fieldName: String): Any {
        val field = target.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        return field.get(target)!!
    }

    private fun callPrivateNoArg(target: Any, methodName: String) {
        target.javaClass.getDeclaredMethod(methodName).apply { isAccessible = true }.invoke(target)
    }

    private class FakeStore(db: FirebaseFirestore) {
        private val docs = mutableMapOf<String, DocumentReference>()
        private val colls = mutableMapOf<String, CollectionReference>()
        private val contents = mutableMapOf<String, List<String>>()
        val failingReads = mutableSetOf<String>()
        val deleted = mutableListOf<String>()
        val batchSizes = mutableListOf<Int>()
        val existing = mutableMapOf<String, String>()
        var failCommit = false
        var failCommitAt: Int? = null
        var hangCommit = false
        var commits = 0

        init {
            every { db.collection(any()) } answers { coll(firstArg()) }
            every { db.batch() } answers { newBatch() }
        }

        fun seed(collectionPath: String, vararg ids: String) {
            contents[collectionPath] = contents[collectionPath].orEmpty() + ids
        }

        private fun coll(path: String): CollectionReference = colls.getOrPut(path) {
            mockk<CollectionReference>(relaxed = true).also { c ->
                every { c.document(any()) } answers { doc("$path/${firstArg<String>()}") }
                every { c.get(any<Source>()) } answers {
                    if (path in failingReads) Tasks.forException(RuntimeException("offline"))
                    else Tasks.forResult(snapshot(path))
                }
            }
        }

        private fun doc(path: String): DocumentReference = docs.getOrPut(path) {
            mockk<DocumentReference>(relaxed = true).also { d ->
                every { d.path } returns path
                every { d.id } returns path.substringAfterLast('/')
                every { d.collection(any()) } answers { coll("$path/${firstArg<String>()}") }
                every { d.get(any<Source>()) } answers {
                    val owner = existing[path]
                    Tasks.forResult(mockk<DocumentSnapshot> {
                        every { exists() } returns (owner != null)
                        every { getString("uid") } returns owner
                        every { reference } returns d
                    })
                }
            }
        }

        private fun snapshot(path: String): QuerySnapshot {
            val snapshots = contents[path].orEmpty().map { docId ->
                val ref = doc("$path/$docId")
                mockk<DocumentSnapshot> {
                    every { id } returns docId
                    every { reference } returns ref
                }
            }
            return mockk { every { documents } returns snapshots }
        }

        private fun newBatch(): WriteBatch {
            val pending = mutableListOf<String>()
            val batch = mockk<WriteBatch>()
            every { batch.delete(any()) } answers { pending += firstArg<DocumentReference>().path; batch }
            every { batch.commit() } answers {
                commits++
                if (hangCommit) TaskCompletionSource<Void>().task
                else if (failCommit || commits == failCommitAt) Tasks.forException(RuntimeException("offline"))
                else { batchSizes += pending.size; deleted += pending; Tasks.forResult(null) }
            }
            return batch
        }
    }

    private companion object {
        const val UID = "me"
        const val PARENT = "parent"
        const val DEP = "dep1"
    }
}
