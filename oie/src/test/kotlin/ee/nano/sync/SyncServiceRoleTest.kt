package ee.nano.sync

import android.content.Context
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.UserProfile
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.enum.UserRole
import io.mockk.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.Timestamp
import android.util.Log
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SyncServiceRoleTest {

    private val context = mockk<Context>(relaxed = true)
    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val dao = mockk<ee.nano.data.local.DiaryDao>(relaxed = true)
    private val testScope = TestScope(UnconfinedTestDispatcher())
    
    private lateinit var syncService: SyncService
    
    private val auth = mockk<FirebaseAuth>(relaxed = true)
    private val db = mockk<FirebaseFirestore>(relaxed = true)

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
        
        syncService = SyncService(context, testScope, profileStore, dao)
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `UserRole fromKey returns correct role`() {
        assertEquals(UserRole.CHILD,  UserRole.fromKey("child"))
        assertEquals(UserRole.PARENT, UserRole.fromKey("parent"))
        assertEquals(UserRole.CHILD,  UserRole.fromKey("unknown"))
    }

    @Test
    fun `session listener reset preserves Firebase availability`() {
        assertTrue(syncService.isAvailable.value)

        callPrivateNoArg(syncService, "resetListeners")

        assertTrue(syncService.isAvailable.value)
    }

    @Test
    fun `terminal disposal makes service unavailable`() {
        assertTrue(syncService.isAvailable.value)

        syncService.dispose()

        assertFalse(syncService.isAvailable.value)
    }

    @Test
    fun `UserProfile isParent and isChild helpers work correctly`() {
        val child = UserProfile(role = UserProfile.ROLE_CHILD)
        assertTrue(child.isChild)
        assertFalse(child.isParent)

        val parent = UserProfile(role = UserProfile.ROLE_PARENT)
        assertTrue(parent.isParent)
        assertFalse(parent.isChild)
    }

    @Test
    fun `UserProfile resolvedDefaultTab depends on role when empty`() {
        val child = UserProfile(role = UserProfile.ROLE_CHILD, defaultTab = "")
        assertEquals(UserProfile.DEFAULT_TAB_SYMPTOM, child.resolvedDefaultTab)

        val parent = UserProfile(role = UserProfile.ROLE_PARENT, defaultTab = "")
        assertEquals(UserProfile.DEFAULT_TAB_OIE, parent.resolvedDefaultTab)

        val custom = UserProfile(role = UserProfile.ROLE_CHILD, defaultTab = UserProfile.DEFAULT_TAB_ALLERGY)
        assertEquals(UserProfile.DEFAULT_TAB_ALLERGY, custom.resolvedDefaultTab)
    }

    @Test
    fun `requestRoleChange writes the request, then a message to each linked parent`() = runTest {
        val m = mockRoleChangeRequest("kid123", listOf("p1", "p2"))

        syncService.requestRoleChange()

        verify { m.requestDoc.set(match<Map<String, Any>> { it["nickname"] == "Mari" && it["avatar"] == "🦊" }) }
        listOf("p1", "p2").forEach { parent ->
            verify(exactly = 1) { m.batch.set(m.messageRefs.getValue(parent), match<Map<String, Any>> {
                it["type"] == "role_request" && it["childUid"] == "kid123" && it["childNickname"] == "Mari"
            }) }
        }
        verify(exactly = 2) { m.batch.set(any(), any<Map<String, Any>>()) }
        verify(exactly = 1) { m.batch.commit() }
        assertTrue(syncService.roleChangePending.value)
    }

    @Test
    fun `requestRoleChange without linked parents writes only the request`() = runTest {
        val m = mockRoleChangeRequest("kid123", emptyList())

        syncService.requestRoleChange()

        verify(exactly = 1) { m.requestDoc.set(any()) }
        verify(exactly = 0) { m.batch.set(any(), any<Map<String, Any>>()) }
        assertTrue(syncService.roleChangePending.value)
    }

    @Test
    fun `requestRoleChange keeps the request when the message batch fails`() = runTest {
        val m = mockRoleChangeRequest("kid123", listOf("p1"), messagesFail = true)

        syncService.requestRoleChange()

        verify(exactly = 1) { m.requestDoc.set(any()) }
        verify(exactly = 1) { m.batch.commit() }
        assertTrue(syncService.roleChangePending.value)
        verify { Log.w(any(), match<String> { it.startsWith("Role change request messages failed") }) }
    }

    @Test
    fun `requestRoleChange leaves pending false and sends no messages when the request fails`() = runTest {
        val m = mockRoleChangeRequest("kid123", listOf("p1"), requestFails = true)

        syncService.requestRoleChange()

        assertFalse(syncService.roleChangePending.value)
        verify(exactly = 0) { m.batch.commit() }
    }

    @Test
    fun `role change request listener adds, updates and removes the child's card`() {
        val listener = captureRoleChangeRequestListener("kid1")

        listener.onEvent(requestSnapshot("kid1", exists = true, nickname = "Mari"), null)
        assertEquals(listOf("Mari"), syncService.roleChangeRequests.value.map { it.nickname })
        assertEquals(1_000L, syncService.roleChangeRequests.value.single().timestamp)

        listener.onEvent(requestSnapshot("kid1", exists = true, nickname = "Mari-Liis"), null)
        assertEquals(listOf("Mari-Liis"), syncService.roleChangeRequests.value.map { it.nickname })

        listener.onEvent(requestSnapshot("kid1", exists = false), null)
        assertTrue(syncService.roleChangeRequests.value.isEmpty())
    }

    @Test
    fun `role change request listener error leaves the list unchanged and allows re-registration`() {
        val listener = captureRoleChangeRequestListener("kid1")
        listener.onEvent(requestSnapshot("kid1", exists = true, nickname = "Mari"), null)

        listener.onEvent(null, mockk<FirebaseFirestoreException>(relaxed = true))

        assertEquals(listOf("kid1"), syncService.roleChangeRequests.value.map { it.uid })
        verify { Log.w("SyncService", any<String>()) }

        callPrivate(syncService, "listenToRoleChangeRequest", "kid1")
        verify(exactly = 2) { roleRequestDoc.addSnapshotListener(any<EventListener<DocumentSnapshot>>()) }
    }

    @Test
    fun `unlinking a child clears only that child's request cards`() {
        val relationManager = getPrivateField(syncService, "relationManager") as RelationSyncManager
        relationManager.setRoleChangeRequests(listOf(RoleChangeRequest("kid1", "A", "🦊", 1L), RoleChangeRequest("kid2", "B", "🦊", 2L)))
        relationManager.setAccountDeletionRequests(listOf(AccountDeletionRequest("kid1", "A", "🦊", 1L), AccountDeletionRequest("kid2", "B", "🦊", 2L)))

        callPrivate(syncService, "removeChildRequestListeners", "kid1")

        assertEquals(listOf("kid2"), syncService.roleChangeRequests.value.map { it.uid })
        assertEquals(listOf("kid2"), syncService.accountDeletionRequests.value.map { it.uid })
    }

    @Test
    fun `a new role_request message gives exactly one notification with the child's name`() {
        val msg = SystemMessage("m1", "role_request", mapOf("childUid" to "kid1", "childNickname" to "Mari"))

        val notifications = newMessageNotifications(listOf(msg), seenIds = emptySet())

        assertEquals(listOf(msg to "Mari"), notifications)
        assertTrue(newMessageNotifications(listOf(msg), seenIds = setOf("m1")).isEmpty())
        assertEquals("", newMessageNotifications(listOf(SystemMessage("m2", "removal")), emptySet()).single().second)
    }

    @Test
    fun `upsertRoleChangeRequest keeps other children's requests`() {
        val a = RoleChangeRequest("a", "A", "🦊", 1L)
        val b = RoleChangeRequest("b", "B", "🦊", 2L)
        val b2 = b.copy(nickname = "B2")

        assertEquals(listOf(a, b), upsertRoleChangeRequest(listOf(a), "b", b))
        assertEquals(listOf(a, b2), upsertRoleChangeRequest(listOf(a, b), "b", b2))
        assertEquals(listOf(b), upsertRoleChangeRequest(listOf(a, b), "a", null))
        assertEquals(listOf(a), upsertRoleChangeRequest(listOf(a), "missing", null))
    }

    private class RoleChangeMocks(val requestDoc: DocumentReference, val batch: WriteBatch, val messageRefs: Map<String, DocumentReference>)

    private fun mockRoleChangeRequest(
        kidUid: String,
        parentUids: List<String>,
        requestFails: Boolean = false,
        messagesFail: Boolean = false
    ): RoleChangeMocks {
        val authManager = getPrivateField(syncService, "authManager")
        (getPrivateField(authManager, "_currentUid") as MutableStateFlow<String?>).value = kidUid
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🦊", role = UserProfile.ROLE_CHILD)

        val requestColl = mockk<CollectionReference>(relaxed = true)
        val requestDoc = mockk<DocumentReference>(relaxed = true)
        every { db.collection("roleChangeRequests") } returns requestColl
        every { requestColl.document(kidUid) } returns requestDoc
        every { requestDoc.set(any()) } returns
            if (requestFails) Tasks.forException(RuntimeException("denied")) else Tasks.forResult(null)

        val batch = mockk<WriteBatch>(relaxed = true)
        every { db.batch() } returns batch
        every { batch.commit() } returns
            if (messagesFail) Tasks.forException(RuntimeException("denied")) else Tasks.forResult(null)

        val users = mockk<CollectionReference>(relaxed = true)
        val kidDoc = mockk<DocumentReference>(relaxed = true)
        val linkedParents = mockk<CollectionReference>(relaxed = true)
        val parentsSnap = mockk<QuerySnapshot>()
        every { db.collection("users") } returns users
        every { users.document(kidUid) } returns kidDoc
        every { kidDoc.collection("linkedParents") } returns linkedParents
        every { linkedParents.get() } returns Tasks.forResult(parentsSnap)
        every { parentsSnap.documents } returns parentUids.map { uid -> mockk<DocumentSnapshot> { every { id } returns uid } }
        val messageRefs = parentUids.associateWith { parent ->
            val parentDoc = mockk<DocumentReference>(relaxed = true)
            val messages = mockk<CollectionReference>(relaxed = true)
            val msgRef = mockk<DocumentReference>(relaxed = true)
            every { users.document(parent) } returns parentDoc
            every { parentDoc.collection("messages") } returns messages
            every { messages.document() } returns msgRef
            msgRef
        }
        return RoleChangeMocks(requestDoc, batch, messageRefs)
    }

    private val roleRequestDoc = mockk<DocumentReference>(relaxed = true)

    private fun captureRoleChangeRequestListener(childUid: String): EventListener<DocumentSnapshot> {
        val requestColl = mockk<CollectionReference>(relaxed = true)
        val listener = slot<EventListener<DocumentSnapshot>>()
        every { db.collection("roleChangeRequests") } returns requestColl
        every { requestColl.document(childUid) } returns roleRequestDoc
        every { roleRequestDoc.addSnapshotListener(capture(listener)) } returns mockk(relaxed = true)

        callPrivate(syncService, "listenToRoleChangeRequest", childUid)
        return listener.captured
    }

    private fun requestSnapshot(uid: String, exists: Boolean, nickname: String = ""): DocumentSnapshot {
        val doc = mockk<DocumentSnapshot>()
        every { doc.id } returns uid
        every { doc.exists() } returns exists
        every { doc.getString("nickname") } returns nickname
        every { doc.getString("avatar") } returns "🦊"
        every { doc.get("timestamp") } returns Timestamp(1, 0)
        return doc
    }

    @Test
    fun `parent taken write uses child namespace and canonical entry date`() = runTest {
        val parentUid = "parent-123"
        val childUid = "child-456"
        val log = MedicationTakenLog(
            id = 991L,
            medicationEntryId = 42L,
            date = "2026-08-14",
            takenByUid = parentUid
        )
        val authManager = getPrivateField(syncService, "authManager")
        val profileManager = getPrivateField(syncService, "profileManager")
        (getPrivateField(authManager, "_currentUid") as MutableStateFlow<String?>).value = parentUid
        (getPrivateField(profileManager, "_dependentsLoaded") as MutableStateFlow<Boolean>).value = true

        val marks = mockk<CollectionReference>()
        val childDocument = mockk<DocumentReference>()
        val logs = mockk<CollectionReference>()
        val logDocument = mockk<DocumentReference>()
        every { db.collection("marks") } returns marks
        every { marks.document(childUid) } returns childDocument
        every { childDocument.collection("medicationTakenLogs") } returns logs
        val factId = medicationTakenFactId(log.medicationEntryId, log.date)
        every { logs.document(factId.toString()) } returns logDocument
        every { logDocument.set(any<Map<String, Any?>>()) } returns Tasks.forResult(null)

        syncService.uploadMedicationTakenLogAwait(childUid, log)

        verify(exactly = 1) {
            logDocument.set(match<Map<String, Any?>> {
                it["medicationEntryId"] == 42L &&
                    it["date"] == "2026-08-14" &&
                    it["takenByUid"] == parentUid
            })
        }
        verify(exactly = 0) { marks.document(parentUid) }
    }

    @Test
    fun `managed person taken write waits for resolved dependent namespace`() = runTest {
        val parentUid = "parent-123"
        val dependentId = "dependent-456"
        val log = MedicationTakenLog(
            id = 17L,
            medicationEntryId = 42L,
            date = "2026-08-14",
            takenByUid = parentUid
        )
        val authManager = getPrivateField(syncService, "authManager")
        val profileManager = getPrivateField(syncService, "profileManager")
        (getPrivateField(authManager, "_currentUid") as MutableStateFlow<String?>).value = parentUid
        (getPrivateField(profileManager, "_dependentsLoaded") as MutableStateFlow<Boolean>).value = true
        (getPrivateField(profileManager, "_dependents") as MutableStateFlow<List<DependentPerson>>).value = 
            listOf(DependentPerson(id = dependentId, nickname = "Mari", avatar = "👤", colorIndex = 0))

        val marks = mockk<CollectionReference>()
        val parentDocument = mockk<DocumentReference>()
        val dependents = mockk<CollectionReference>()
        val dependentDocument = mockk<DocumentReference>()
        val logs = mockk<CollectionReference>()
        val logDocument = mockk<DocumentReference>()
        every { db.collection("marks") } returns marks
        every { marks.document(parentUid) } returns parentDocument
        every { parentDocument.collection("dependents") } returns dependents
        every { dependents.document(dependentId) } returns dependentDocument
        every { dependentDocument.collection("medicationTakenLogs") } returns logs
        every { logs.document(medicationTakenFactId(42L, "2026-08-14").toString()) } returns logDocument
        every { logDocument.set(any<Map<String, Any?>>()) } returns Tasks.forResult(null)

        syncService.uploadMedicationTakenLogAwait(dependentId, log)

        verify(exactly = 1) { logDocument.set(any<Map<String, Any?>>()) }
        verify(exactly = 0) { marks.document(dependentId) }
    }

    private fun setPrivateField(target: Any, fieldName: String, value: Any) {
        val field = target.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        field.set(target, value)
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
}
