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
import org.junit.Before
import org.junit.Test
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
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
        
        syncService = SyncService(context, testScope, profileStore, dao)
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
    fun `requestRoleChange creates a request in firestore`() = runTest {
        val kidUid = "kid123"
        val authManager = getPrivateField(syncService, "authManager")
        (getPrivateField(authManager, "_currentUid") as MutableStateFlow<String?>).value = kidUid
        
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🦊", role = UserProfile.ROLE_CHILD)
        
        val requestColl = mockk<CollectionReference>(relaxed = true)
        val requestDoc = mockk<DocumentReference>(relaxed = true)
        
        every { db.collection("roleChangeRequests") } returns requestColl
        every { requestColl.document(kidUid) } returns requestDoc
        every { requestDoc.set(any()) } returns Tasks.forResult(null)
        
        syncService.requestRoleChange()
        
        coVerify { requestDoc.set(match<Map<String, Any>> { 
            it["nickname"] == "Mari" && it["avatar"] == "🦊"
        }) }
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

    private fun callPrivateNoArg(target: Any, methodName: String) {
        target.javaClass.getDeclaredMethod(methodName).apply { isAccessible = true }.invoke(target)
    }
}
