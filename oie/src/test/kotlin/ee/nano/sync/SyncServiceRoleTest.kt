package ee.nano.sync

import android.content.Context
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.UserProfile
import ee.nano.domain.model.LinkedParent
import io.mockk.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.flow.MutableStateFlow

@OptIn(ExperimentalCoroutinesApi::class)
class SyncServiceRoleTest {

    private val context = mockk<Context>(relaxed = true)
    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val testScope = TestScope(UnconfinedTestDispatcher())
    
    private lateinit var syncService: SyncService
    
    private val auth = mockk<FirebaseAuth>(relaxed = true)
    private val db = mockk<FirebaseFirestore>(relaxed = true)

    @Before
    fun setup() {
        mockkStatic(FirebaseAuth::class)
        mockkStatic(FirebaseFirestore::class)
        every { FirebaseAuth.getInstance() } returns auth
        every { FirebaseFirestore.getInstance() } returns db
        
        syncService = SyncService(context, testScope, profileStore)
    }

    @Test
    fun `requestRoleChange for unlinked kid updates role immediately`() = runTest {
        val kidUid = "kid123"
        setPrivateField(syncService, "_currentUid", MutableStateFlow(kidUid))
        setPrivateField(syncService, "_linkedParentsList", MutableStateFlow(emptyList<LinkedParent>()))
        
        every { profileStore.get() } returns UserProfile(role = UserProfile.ROLE_CHILD)
        
        val userDoc = mockk<DocumentReference>(relaxed = true)
        val profileColl = mockk<CollectionReference>(relaxed = true)
        val profileDoc = mockk<DocumentReference>(relaxed = true)
        
        every { db.collection("users").document(kidUid) } returns userDoc
        every { userDoc.collection("profile") } returns profileColl
        every { profileColl.document("data") } returns profileDoc
        
        syncService.requestRoleChange()
        
        coVerify { profileDoc.update("role", UserProfile.ROLE_PARENT) }
        verify { profileStore.save(match { it.role == UserProfile.ROLE_PARENT }) }
    }

    @Test
    fun `requestRoleChange for linked kid creates a request`() = runTest {
        val kidUid = "kid123"
        val parentUid = "parent456"
        
        setPrivateField(syncService, "_currentUid", MutableStateFlow(kidUid))
        setPrivateField(syncService, "_linkedParentsList", MutableStateFlow(listOf(LinkedParent(parentUid, "Dad", "🐻"))))
        
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🦊", role = UserProfile.ROLE_CHILD)
        
        val requestColl = mockk<CollectionReference>(relaxed = true)
        val requestDoc = mockk<DocumentReference>(relaxed = true)
        
        every { db.collection("roleChangeRequests") } returns requestColl
        every { requestColl.document(kidUid) } returns requestDoc
        
        syncService.requestRoleChange()
        
        coVerify { requestDoc.set(match { 
            (it as Map<*, *>)["nickname"] == "Mari" && 
            (it as Map<*, *>)["parentUids"] == listOf(parentUid)
        }) }
    }

    private fun setPrivateField(target: Any, fieldName: String, value: Any) {
        val field = target.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        field.set(target, value)
    }
}
