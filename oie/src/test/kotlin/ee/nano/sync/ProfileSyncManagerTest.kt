package ee.nano.sync

import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.UserProfile
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

class ProfileSyncManagerTest {

    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val db = mockk<FirebaseFirestore>()

    @Before
    fun setup() {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `uploadProfile merges only nickname avatar and role`() = runTest {
        every { profileStore.get() } returns UserProfile(
            nickname = "Mari",
            avatar = "🦊",
            role = UserProfile.ROLE_CHILD,
            pairingCode = "ABCD1234",
            isInactive = true,
            pendingDeletion = true
        )
        val users = mockk<CollectionReference>()
        val userDoc = mockk<DocumentReference>()
        val profileColl = mockk<CollectionReference>()
        val profileDoc = mockk<DocumentReference>()
        val linkedChildren = mockk<CollectionReference>()
        val emptySnapshot = mockk<QuerySnapshot>()
        every { db.collection("users") } returns users
        every { users.document("kid") } returns userDoc
        every { userDoc.collection("profile") } returns profileColl
        every { profileColl.document("data") } returns profileDoc
        every { profileDoc.set(any(), any<SetOptions>()) } returns Tasks.forResult(null)
        every { userDoc.collection("linkedChildren") } returns linkedChildren
        every { linkedChildren.get() } returns Tasks.forResult(emptySnapshot)
        every { emptySnapshot.documents } returns emptyList()

        ProfileSyncManager(TestScope(), profileStore).uploadProfile(db, "kid")

        verify(exactly = 1) {
            profileDoc.set(
                mapOf("nickname" to "Mari", "avatar" to "🦊", "role" to UserProfile.ROLE_CHILD),
                SetOptions.merge()
            )
        }
        verify(exactly = 0) { profileDoc.set(any()) }
    }

    @Test
    fun `own-profile snapshot saves the deletion flags once`() {
        var local = UserProfile(nickname = "Mari")
        every { profileStore.get() } answers { local }
        every { profileStore.save(any()) } answers { local = firstArg() }
        val users = mockk<CollectionReference>()
        val userDoc = mockk<DocumentReference>()
        val profileColl = mockk<CollectionReference>()
        val profileDoc = mockk<DocumentReference>()
        val listener = slot<EventListener<DocumentSnapshot>>()
        every { db.collection("users") } returns users
        every { users.document("kid") } returns userDoc
        every { userDoc.collection("profile") } returns profileColl
        every { profileColl.document("data") } returns profileDoc
        every { profileDoc.addSnapshotListener(capture(listener)) } returns mockk<ListenerRegistration>(relaxed = true)
        val snapshot = mockk<DocumentSnapshot>()
        every { snapshot.exists() } returns true
        every { snapshot.getString("role") } returns UserProfile.ROLE_CHILD
        every { snapshot.getBoolean("isInactive") } returns true
        every { snapshot.getBoolean("pendingDeletion") } returns true

        ProfileSyncManager(TestScope(), profileStore).listenToOwnProfile(db, "kid") {}
        listener.captured.onEvent(snapshot, null)
        listener.captured.onEvent(snapshot, null)

        verify(exactly = 1) { profileStore.save(any()) }
        assert(local.isInactive && local.pendingDeletion)
    }
}
