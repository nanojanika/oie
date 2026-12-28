package ee.nano.sync

import android.content.Context
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.StartView
import ee.nano.testsupport.AppLogRule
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
import org.junit.Rule
import org.junit.Test
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.Timestamp
import android.util.Log
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.util.concurrent.Executor
import ee.nano.testsupport.FakeFirebaseProvider
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.syncService
import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.domain.model.SystemMessage
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

@OptIn(ExperimentalCoroutinesApi::class)
class SyncServiceRoleTest {

    @get:Rule
    val appLog = AppLogRule()

    private val context = mockk<Context>(relaxed = true)
    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val medications = FakeMedicationRepository()
    private val testScope = TestScope(UnconfinedTestDispatcher())

    private lateinit var syncService: SyncService

    private val auth = mockk<FirebaseAuth>(relaxed = true)
    private val fake = FakeFirestore()
    private val db = fake.nativeDb

    @Before
    fun setup() {
        mockkStatic(FieldValue::class)
        every { FieldValue.serverTimestamp() } returns mockk()
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0

        syncService = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            medications = medications,
            firebase = FakeFirebaseProvider.online(auth, db)
        )
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
        unmockkStatic(FieldValue::class)
    }

    @Test
    fun `a launch without Firebase keeps the legacy guest flag for a later launch`() {
        clearMocks(profileStore, answers = false)
        val service = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            medications = medications,
            firebase = FakeFirebaseProvider(isAvailable = false),
        )

        assertFalse(service.isAvailable.value)
        assertEquals(0, appLog.count("SyncService") { it.startsWith("Firebase init failed") })
        verify(exactly = 1) { profileStore.restoreLegacyGuestBackup() }
        verify(exactly = 0) { profileStore.neutralizeLegacyGuestSession() }
    }

    @Test
    fun `a failed Firebase init keeps the legacy guest flag for a later launch`() {
        clearMocks(profileStore, answers = false)
        val service = syncService(
            context = context,
            scope = testScope,
            profileStore = profileStore,
            medications = medications,
            firebase = FakeFirebaseProvider(isAvailable = true),
        )

        assertFalse(service.isAvailable.value)
        assertEquals(1, appLog.count("SyncService") { it.startsWith("Firebase init failed") })
        verify(exactly = 1) { profileStore.restoreLegacyGuestBackup() }
        verify(exactly = 0) { profileStore.neutralizeLegacyGuestSession() }
    }

    @Test
    fun `a launch with Firebase neutralizes the legacy guest session`() {
        verify(exactly = 1) { profileStore.neutralizeLegacyGuestSession() }
    }

    @Test
    fun `UserRole fromKey returns correct role`() {
        assertEquals(UserRole.CHILD, UserRole.fromKey("child"))
        assertEquals(UserRole.PARENT, UserRole.fromKey("parent"))
        assertEquals(UserRole.CHILD, UserRole.fromKey("unknown"))
        assertEquals(UserRole.CHILD, UserRole.fromKey(null))
        assertEquals(null, UserRole.fromKeyOrNull("unknown"))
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
        val child = UserProfile(role = UserRole.CHILD)
        assertTrue(child.isChild)
        assertFalse(child.isParent)

        val parent = UserProfile(role = UserRole.PARENT)
        assertTrue(parent.isParent)
        assertFalse(parent.isChild)
    }

    @Test
    fun `the start view depends on role when none is chosen and the diary tab does not`() {
        val child = UserProfile(role = UserRole.CHILD)
        assertEquals(StartView.DIARY to DiarySubTab.SYMPTOM, child.resolvedStartView to child.diaryTab)

        val parent = UserProfile(role = UserRole.PARENT)
        assertEquals(StartView.POLLEN to DiarySubTab.SYMPTOM, parent.resolvedStartView to parent.diaryTab)

        assertEquals(StartView.POLLEN, child.copy(startView = StartView.POLLEN).resolvedStartView)
        assertEquals(StartView.DIARY, parent.copy(startView = StartView.DIARY).resolvedStartView)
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
        assertEquals(1, appLog.count("SyncService") { it.startsWith("roleChangeRequests listener failed: ") })

        callPrivate(getPrivateField(syncService, "childRequests"), "listenToRoleChangeRequest", "kid1")
        verify(exactly = 2) { roleRequestDoc.addSnapshotListener(any<Executor>(), any<MetadataChanges>(), any<EventListener<DocumentSnapshot>>()) }
    }

    @Test
    fun `unlinking a child clears only that child's request cards`() {
        val relationManager = getPrivateField(syncService, "relationManager") as RelationSyncManager
        relationManager.updateRoleChangeRequests { listOf(RoleChangeRequest("kid1", "A", "🦊", 1L), RoleChangeRequest("kid2", "B", "🦊", 2L)) }
        relationManager.updateAccountDeletionRequests { listOf(AccountDeletionRequest("kid1", "A", "🦊", 1L), AccountDeletionRequest("kid2", "B", "🦊", 2L)) }

        callPrivate(syncService, "removeChildRequestListeners", "kid1")

        assertEquals(listOf("kid2"), syncService.roleChangeRequests.value.map { it.uid })
        assertEquals(listOf("kid2"), syncService.accountDeletionRequests.value.map { it.uid })
    }

    @Test
    fun `a new role_request message gives exactly one notification with the child's name`() {
        val msg = SystemMessage("m1", "role_request", mapOf("childUid" to "kid1", "childNickname" to "Mari"))

        val notifications = newMessageNotifications(listOf(msg), seenKeys = emptySet())

        assertEquals(listOf(msg to "Mari"), notifications)
        assertTrue(newMessageNotifications(listOf(msg), seenKeys = setOf(msg.shownKey)).isEmpty())
        assertEquals("", newMessageNotifications(listOf(SystemMessage("m2", "removal")), emptySet()).single().second)
    }

    @Test
    fun `the own request document drives pending, and a listen error keeps it and allows re-registration`() {
        val requestColl = mockk<CollectionReference>(relaxed = true)
        val ownDoc = mockk<DocumentReference>(relaxed = true)
        val listener = slot<EventListener<DocumentSnapshot>>()
        every { db.collection("roleChangeRequests") } returns requestColl
        every { requestColl.document("kid1") } returns ownDoc
        every { ownDoc.firestore } returns db
        every { ownDoc.addSnapshotListener(any<Executor>(), any<MetadataChanges>(), capture(listener)) } returns mockk(relaxed = true)
        val profileManager = getPrivateField(syncService, "profileManager")
        stateField<Boolean>(profileManager, "_hasLinkedParents").value = true
        callPrivate(syncService, "listenToOwnRoleChangeRequest", "kid1")

        listener.captured.onEvent(requestSnapshot("kid1", exists = true), null)
        assertTrue(syncService.roleChangePending.value)

        listener.captured.onEvent(requestSnapshot("kid1", exists = false, fromCache = true), null)
        assertTrue(syncService.roleChangePending.value)

        listener.captured.onEvent(null, mockk<FirebaseFirestoreException>(relaxed = true))
        assertTrue(syncService.roleChangePending.value)
        callPrivate(syncService, "listenToOwnRoleChangeRequest", "kid1")
        verify(exactly = 2) { ownDoc.addSnapshotListener(any<Executor>(), any<MetadataChanges>(), any<EventListener<DocumentSnapshot>>()) }

        listener.captured.onEvent(requestSnapshot("kid1", exists = false), null)
        assertFalse(syncService.roleChangePending.value)
    }

    @Test
    fun `a message already shown on this device is not notified again, and a second device still notifies`() {
        val msg = SystemMessage("m1", "role_request", mapOf("childUid" to "kid1", "childNickname" to "Mari"), timestamp = 7L)
        val deviceA =
            nextShownMessageIds(emptySet(), newMessageNotifications(listOf(msg), emptySet()).map { it.first.shownKey }, listOf(msg.shownKey), complete = true)

        assertEquals(setOf("m1@7"), deviceA)
        assertTrue(newMessageNotifications(listOf(msg), deviceA).isEmpty())
        assertEquals(1, newMessageNotifications(listOf(msg), seenKeys = emptySet()).size)
    }

    @Test
    fun `requests from two children are two notifications, tagged with each child's uid`() {
        val kid1 = SystemMessage("role_request_kid1", "role_request", mapOf("childUid" to "kid1", "childNickname" to "Mari"), timestamp = 7L)
        val kid2 = SystemMessage("role_request_kid2", "role_request", mapOf("childUid" to "kid2", "childNickname" to "Jaan"), timestamp = 8L)

        val notifications = newMessageNotifications(listOf(kid1, kid2), emptySet())

        assertEquals(listOf("Mari", "Jaan"), notifications.map { it.second })
        assertEquals(listOf("kid1", "kid2"), notifications.map { it.first.notificationTag })
        assertEquals(null, SystemMessage("m1", "role_denied").notificationTag)
    }

    @Test
    fun `a new request under the same message id is notified again`() {
        val first = SystemMessage("role_request_kid1", "role_request", mapOf("childNickname" to "Mari"), timestamp = 7L)
        val second = first.copy(timestamp = 9L)

        assertEquals(listOf(second to "Mari"), newMessageNotifications(listOf(second), setOf(first.shownKey)))
    }

    @Test
    fun `shown keys drop messages that are gone only on a complete snapshot`() {
        assertEquals(setOf("m2", "m3"), nextShownMessageIds(setOf("m1", "m2"), listOf("m3"), listOf("m2", "m3"), complete = true))
        assertEquals(setOf("m1", "m2", "m3"), nextShownMessageIds(setOf("m1", "m2"), listOf("m3"), listOf("m2", "m3"), complete = false))
    }

    @Test
    fun `only notification-only messages past the retention expire`() {
        val now = 100L * 24 * 60 * 60 * 1000
        val old = now - NOTIFICATION_MESSAGE_RETENTION_MILLIS - 1
        val messages = listOf(
            SystemMessage("old-request", "role_request", timestamp = old),
            SystemMessage("old-deletion", "child_deletion_approved", timestamp = old),
            SystemMessage("fresh", "delete_request", timestamp = now - 1000),
            SystemMessage("pending", "role_request", timestamp = null),
            SystemMessage("old-removal", "removal", timestamp = old),
            SystemMessage("old-approved", "delete_approved", timestamp = old),
            SystemMessage("old-denied", "role_denied", timestamp = old)
        )

        assertEquals(listOf("old-request", "old-deletion"), expiredNotificationMessageIds(messages, now))
    }

    @Test
    fun `each message type has its own notification id and texts, role_denied included`() {
        val kinds = listOf("role_request", "delete_request", "delete_approved", "child_deletion_approved", "removal", "role_denied")
            .map { systemNotificationKind(it)!! }

        assertEquals(kinds.size, kinds.map { it.id }.toSet().size)
        assertEquals(SystemNotificationKind(1006, "notif.role_denied_title", "notif.role_denied_body"), systemNotificationKind("role_denied"))
        assertEquals(null, systemNotificationKind("unknown"))
        kinds.forEach { kind ->
            listOf(AppLanguage.ET, AppLanguage.EN).forEach { lang ->
                assertTrue(AppStrings.get(kind.titleKey, lang) != kind.titleKey)
                assertTrue(AppStrings.get(kind.bodyKey, lang) != kind.bodyKey)
            }
        }
        assertEquals(setOf("removal", "delete_approved", "role_denied"), DIALOG_MESSAGE_TYPES)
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

    @Test
    fun `account deletion request listener notifies once for a new request, not for a replacement or removal`() {
        val notifier = mockk<SystemMessageNotifier>(relaxed = true)
        setPrivateField(syncService, "systemNotifier", notifier)
        setPrivateField(getPrivateField(syncService, "childRequests"), "systemNotifier", notifier)
        val requestColl = mockk<CollectionReference>(relaxed = true)
        val requestDoc = mockk<DocumentReference>(relaxed = true)
        val listener = slot<EventListener<DocumentSnapshot>>()
        every { db.collection("accountDeletionRequests") } returns requestColl
        every { requestColl.document("kid1") } returns requestDoc
        every { requestDoc.firestore } returns db
        every { requestDoc.addSnapshotListener(any<Executor>(), any<MetadataChanges>(), capture(listener)) } returns mockk(relaxed = true)
        callPrivate(getPrivateField(syncService, "childRequests"), "listenToAccountDeletionRequest", "kid1")

        listener.captured.onEvent(requestSnapshot("kid1", exists = true, nickname = "Mari"), null)
        listener.captured.onEvent(requestSnapshot("kid1", exists = true, nickname = "Mari-Liis"), null)
        assertEquals(listOf("Mari-Liis"), syncService.accountDeletionRequests.value.map { it.nickname })
        listener.captured.onEvent(requestSnapshot("kid1", exists = false), null)

        assertTrue(syncService.accountDeletionRequests.value.isEmpty())
        verify(exactly = 1) { notifier.showSystemNotification("delete_request", "Mari", "kid1") }
        verify(exactly = 1) { notifier.showSystemNotification(any(), any(), any()) }
    }

    @Test
    fun `upsertAccountDeletionRequest keeps other children's requests`() {
        val a = AccountDeletionRequest("a", "A", "🦊", 1L)
        val b = AccountDeletionRequest("b", "B", "🦊", 2L)
        val b2 = b.copy(nickname = "B2")

        assertEquals(listOf(a, b), upsertAccountDeletionRequest(listOf(a), "b", b))
        assertEquals(listOf(a, b2), upsertAccountDeletionRequest(listOf(a, b), "b", b2))
        assertEquals(listOf(b), upsertAccountDeletionRequest(listOf(a, b), "a", null))
        assertEquals(listOf(a), upsertAccountDeletionRequest(listOf(a), "missing", null))
    }

    private val roleRequestDoc = mockk<DocumentReference>(relaxed = true)

    private fun captureRoleChangeRequestListener(childUid: String): EventListener<DocumentSnapshot> {
        val requestColl = mockk<CollectionReference>(relaxed = true)
        val listener = slot<EventListener<DocumentSnapshot>>()
        every { db.collection("roleChangeRequests") } returns requestColl
        every { requestColl.document(childUid) } returns roleRequestDoc
        every { roleRequestDoc.firestore } returns db
        every { roleRequestDoc.addSnapshotListener(any<Executor>(), any<MetadataChanges>(), capture(listener)) } returns mockk(relaxed = true)

        callPrivate(getPrivateField(syncService, "childRequests"), "listenToRoleChangeRequest", childUid)
        return listener.captured
    }

    private fun requestSnapshot(uid: String, exists: Boolean, nickname: String = "", fromCache: Boolean = false): DocumentSnapshot {
        val doc = mockk<DocumentSnapshot>()
        every { doc.id } returns uid
        every { doc.exists() } returns exists
        every { doc.metadata } returns mockk { every { isFromCache } returns fromCache }
        every { doc.get("nickname", DocumentSnapshot.ServerTimestampBehavior.NONE) } returns nickname
        every { doc.get("avatar", DocumentSnapshot.ServerTimestampBehavior.NONE) } returns "🦊"
        every { doc.get("timestamp", DocumentSnapshot.ServerTimestampBehavior.NONE) } returns Timestamp(1, 0)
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
        stateField<String?>(authManager, "_currentUid").value = parentUid
        stateField<String?>(profileManager, "_dependentsConfirmedFor").value = parentUid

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
            logDocument.set(
                match<Map<String, Any?>> {
                    it["medicationEntryId"] == 42L &&
                        it["date"] == "2026-08-14" &&
                        it["takenByUid"] == parentUid
                }
            )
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
        stateField<String?>(authManager, "_currentUid").value = parentUid
        stateField<String?>(profileManager, "_dependentsConfirmedFor").value = parentUid
        stateField<List<DependentPerson>>(profileManager, "_dependents").value =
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

    private fun statusDocument(root: DocumentReference, courseId: Long): DocumentReference {
        val entries = mockk<CollectionReference>()
        val entry = mockk<DocumentReference>()
        every { root.collection("medicationEntries") } returns entries
        every { entries.document(courseId.toString()) } returns entry
        every { entry.update(any<Map<String, Any>>()) } returns Tasks.forResult(null)
        return entry
    }

    @Test
    fun `an automatic status change writes the status and its statusBase marker alone, in the own namespace or a dependent's`() = runTest {
        val parentUid = "parent-123"
        val dependentId = "dependent-456"
        val authManager = getPrivateField(syncService, "authManager")
        val profileManager = getPrivateField(syncService, "profileManager")
        stateField<String?>(authManager, "_currentUid").value = parentUid
        stateField<List<DependentPerson>>(profileManager, "_dependents").value =
            listOf(DependentPerson(id = dependentId, nickname = "Mari", avatar = "👤", colorIndex = 0))
        val marks = mockk<CollectionReference>()
        val parentDocument = mockk<DocumentReference>()
        val dependents = mockk<CollectionReference>()
        val dependentDocument = mockk<DocumentReference>()
        every { db.collection("marks") } returns marks
        every { marks.document(parentUid) } returns parentDocument
        every { parentDocument.collection("dependents") } returns dependents
        every { dependents.document(dependentId) } returns dependentDocument
        val own = statusDocument(parentDocument, 51L)
        val dependent = statusDocument(dependentDocument, 900L)

        syncService.uploadMedicationStatusAwait(parentUid, 51L, MedicationStatus.COMPLETED, 70L)
        syncService.uploadMedicationStatusAwait(dependentId, 900L, MedicationStatus.ACTIVE, 80L)

        verify(exactly = 1) { own.update(mapOf<String, Any>("status" to "COMPLETED", "statusBase" to 70L)) }
        verify(exactly = 1) { dependent.update(mapOf<String, Any>("status" to "ACTIVE", "statusBase" to 80L)) }
        verify(exactly = 0) { marks.document(dependentId) }
    }

    private fun setPrivateField(target: Any, fieldName: String, value: Any) {
        val field = target.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        field.set(target, value)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> stateField(target: Any, fieldName: String): MutableStateFlow<T> =
        getPrivateField(target, fieldName) as MutableStateFlow<T>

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
