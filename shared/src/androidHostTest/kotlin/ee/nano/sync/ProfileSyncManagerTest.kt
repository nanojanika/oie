package ee.nano.sync

import ee.nano.domain.enum.UserRole
import ee.nano.testsupport.AppLogRule
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.FirebaseFirestore as NativeFirebaseFirestore
import dev.gitlive.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.QuerySnapshot
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.CHILD_COLOR_COUNT
import ee.nano.domain.model.DEPENDENT_COLOR_COUNT
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.commonFirestore
import ee.nano.testsupport.FakeFirestore.Op
import ee.nano.testsupport.FakeFirestore.Write
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.math.absoluteValue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executor

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileSyncManagerTest {

    @get:Rule
    val appLog = AppLogRule()

    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val db = mockk<NativeFirebaseFirestore>()

    private fun commonDb(native: NativeFirebaseFirestore): FirebaseFirestore = commonFirestore(native)

    private val knownDependentIds = mutableMapOf<String, Set<String>>()

    @Before
    fun setup() {
        stubAndroidLog()
        every { profileStore.getKnownDependentIds(any()) } answers { knownDependentIds[firstArg()] ?: emptySet() }
        every { profileStore.setKnownDependentIds(any(), any()) } answers { knownDependentIds[firstArg()] = secondArg() }
    }

    @After
    fun tearDown() {
        unstubAndroidLog()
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
        every { profileDoc.firestore } returns db
        every {
            profileDoc.addSnapshotListener(any<Executor>(), any<MetadataChanges>(), capture(listener))
        } returns mockk<ListenerRegistration>(relaxed = true)
        val snapshot = mockk<DocumentSnapshot>()
        every { snapshot.exists() } returns true
        every { snapshot.getString("role") } returns UserRole.CHILD.key
        every { snapshot.getBoolean("isInactive") } returns true
        every { snapshot.getBoolean("pendingDeletion") } returns true
        every { snapshot.get(any<String>(), any<DocumentSnapshot.ServerTimestampBehavior>()) } answers {
            when (firstArg<String>()) {
                "role" -> UserRole.CHILD.key
                "isInactive", "pendingDeletion" -> true
                else -> null
            }
        }
        every { snapshot.metadata } returns mockk(relaxed = true)

        ProfileSyncManager(TestScope(), profileStore).listenToOwnProfile(commonDb(db), "kid") {}
        listener.captured.onEvent(snapshot, null)
        listener.captured.onEvent(snapshot, null)

        verify(exactly = 1) { profileStore.save(any()) }
        assert(local.isInactive && local.pendingDeletion)
    }

    private val fake = FakeFirestore()
    private lateinit var manager: ProfileSyncManager

    private fun runManagerTest(body: suspend TestScope.() -> Unit) = runTest {
        manager = ProfileSyncManager(this, profileStore)
        body()
    }

    @Test
    fun `the first upload after setup merges nickname, avatar and role and leaves the other fields`() = runManagerTest {
        every { profileStore.isSetupComplete() } returns true
        every { profileStore.get() } returns UserProfile(
            nickname = "Mari",
            avatar = "🦊",
            role = UserRole.PARENT,
            pairingCode = "ABCD1234",
            isInactive = true,
            pendingDeletion = true
        )

        manager.uploadProfile(fake.db, CHILD)

        assertEquals(
            listOf(Write(Op.SET, "users/$CHILD/profile/data", mapOf("nickname" to "Mari", "avatar" to "🦊", "role" to UserRole.PARENT.key), merge = true)),
            fake.writes
        )
    }

    @Test
    fun `once the remote profile has a role the upload no longer writes it`() = runManagerTest {
        every { profileStore.isSetupComplete() } returns true
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🦊", role = UserRole.CHILD)
        fake.seed(
            "users/$CHILD/profile/data",
            mapOf("nickname" to "Old", "role" to UserRole.PARENT.key, "pairingCode" to "ABCD1234", "isInactive" to true)
        )

        manager.uploadProfile(fake.db, CHILD)

        assertEquals(
            listOf(Write(Op.SET, "users/$CHILD/profile/data", mapOf("nickname" to "Mari", "avatar" to "🦊"), merge = true)),
            fake.writes
        )
        assertEquals(
            mapOf("nickname" to "Mari", "avatar" to "🦊", "role" to UserRole.PARENT.key, "pairingCode" to "ABCD1234", "isInactive" to true),
            fake.data("users/$CHILD/profile/data")
        )
    }

    @Test
    fun `an unreadable remote profile is uploaded without the role`() = runManagerTest {
        every { profileStore.isSetupComplete() } returns true
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🦊", role = UserRole.CHILD)
        fake.fail("users/$CHILD/profile/data", on = FakeFirestore.On.READ)

        manager.uploadProfile(fake.db, CHILD)

        assertEquals(mapOf("nickname" to "Mari", "avatar" to "🦊"), fake.data("users/$CHILD/profile/data"))
        assertTrue(appLog.count("ProfileSyncManager", "Profile read before upload failed: offline") >= 1)
    }

    @Test
    fun `the sign-in upload before setup leaves the role to the upload that completes setup`() = runManagerTest {
        var setupComplete = false
        var local = UserProfile()
        every { profileStore.isSetupComplete() } answers { setupComplete }
        every { profileStore.get() } answers { local }

        manager.uploadProfile(fake.db, CHILD)
        assertEquals(mapOf("nickname" to "", "avatar" to "🦊"), fake.data("users/$CHILD/profile/data"))

        local = UserProfile(nickname = "Ema", avatar = "🌷", role = UserRole.PARENT)
        setupComplete = true
        manager.uploadProfile(fake.db, CHILD)

        assertEquals(
            mapOf("nickname" to "Ema", "avatar" to "🌷", "role" to UserRole.PARENT.key),
            fake.data("users/$CHILD/profile/data")
        )
    }

    @Test
    fun `a refused merge with the role is sent again without it and the parent copies still follow`() = runManagerTest {
        every { profileStore.isSetupComplete() } returns true
        every { profileStore.get() } returns UserProfile(nickname = "Ema", avatar = "🌷", role = UserRole.PARENT)
        fake.seed("users/$PARENT/linkedChildren/$CHILD")
        fake.fail(
            "users/$PARENT/profile/data",
            FakeFirestore.permissionDenied(),
            FakeFirestore.On.SET,
            whenData = { "role" in it }
        )

        manager.uploadProfile(fake.db, PARENT)

        assertEquals(
            listOf(
                Write(Op.SET, "users/$PARENT/profile/data", mapOf("nickname" to "Ema", "avatar" to "🌷"), merge = true),
                Write(Op.SET, "users/$CHILD/linkedParents/$PARENT", mapOf("nickname" to "Ema", "avatar" to "🌷"), merge = true)
            ),
            fake.writes
        )
        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("Profile upload with the role refused; retrying without it") })
        assertEquals(0, appLog.count("ProfileSyncManager") { it.startsWith("Profile upload failed") })
    }

    @Test
    fun `the retry sends the nickname and avatar stored now, and the parent copies follow them`() = runManagerTest {
        var local = UserProfile(nickname = "Ema", avatar = "🌷", role = UserRole.PARENT)
        every { profileStore.isSetupComplete() } returns true
        every { profileStore.get() } answers { local.also { local = it.copy(nickname = "Emme", avatar = "🌻") } }
        fake.seed("users/$PARENT/linkedChildren/$CHILD")
        fake.fail(
            "users/$PARENT/profile/data",
            FakeFirestore.permissionDenied(),
            FakeFirestore.On.SET,
            whenData = { "role" in it }
        )

        manager.uploadProfile(fake.db, PARENT)

        val newer = mapOf("nickname" to "Emme", "avatar" to "🌻")
        assertEquals(
            listOf(
                Write(Op.SET, "users/$PARENT/profile/data", newer, merge = true),
                Write(Op.SET, "users/$CHILD/linkedParents/$PARENT", newer, merge = true)
            ),
            fake.writes
        )
    }

    @Test
    fun `a refused retry is logged once as a failed upload and writes no parent copies`() = runManagerTest {
        every { profileStore.isSetupComplete() } returns true
        every { profileStore.get() } returns UserProfile(nickname = "Ema", avatar = "🌷", role = UserRole.PARENT)
        fake.seed("users/$PARENT/linkedChildren/$CHILD")
        fake.fail("users/$PARENT/profile/data", FakeFirestore.permissionDenied(), FakeFirestore.On.SET)

        manager.uploadProfile(fake.db, PARENT)

        assertTrue(fake.writes.isEmpty())
        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("Profile upload with the role refused; retrying without it") })
        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("Profile upload failed") })
    }

    @Test
    fun `a merge with the role that fails for another reason is not retried`() = runManagerTest {
        every { profileStore.isSetupComplete() } returns true
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🦊", role = UserRole.CHILD)
        fake.fail("users/$CHILD/profile/data", on = FakeFirestore.On.SET, whenData = { "role" in it })

        manager.uploadProfile(fake.db, CHILD)

        assertTrue(fake.writes.isEmpty())
        assertNull(fake.data("users/$CHILD/profile/data"))
        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("Profile upload failed") })
        assertEquals(0, appLog.count("ProfileSyncManager") { it.startsWith("Profile upload with the role refused; retrying without it") })
    }

    @Test
    fun `a refused merge without the role is not retried`() = runManagerTest {
        every { profileStore.isSetupComplete() } returns true
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🦊", role = UserRole.CHILD)
        fake.seed("users/$CHILD/profile/data", mapOf("role" to UserRole.PARENT.key))
        fake.fail("users/$CHILD/profile/data", FakeFirestore.permissionDenied(), FakeFirestore.On.SET)

        manager.uploadProfile(fake.db, CHILD)

        assertTrue(fake.writes.isEmpty())
        assertEquals(0, appLog.count("ProfileSyncManager") { it.startsWith("Profile upload with the role refused; retrying without it") })
        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("Profile upload failed") })
    }

    @Test
    fun `uploadProfile copies nickname and avatar to each linked child's linkedParents entry`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Ema", avatar = "🌷", role = UserRole.PARENT)
        fake.seed("users/$PARENT/linkedChildren/$CHILD")
        fake.seed("users/$PARENT/linkedChildren/$CHILD2")

        manager.uploadProfile(fake.db, PARENT)

        val copy = mapOf("nickname" to "Ema", "avatar" to "🌷")
        assertEquals(
            listOf(
                Write(Op.SET, "users/$CHILD/linkedParents/$PARENT", copy, merge = true),
                Write(Op.SET, "users/$CHILD2/linkedParents/$PARENT", copy, merge = true)
            ),
            fake.writes.drop(1)
        )
    }

    @Test
    fun `a failing linked-parent copy does not skip the remaining children`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Ema", avatar = "🌷", role = UserRole.PARENT)
        fake.seed("users/$PARENT/linkedChildren/$CHILD")
        fake.seed("users/$PARENT/linkedChildren/$CHILD2")
        fake.fail("users/$CHILD/linkedParents/$PARENT")

        manager.uploadProfile(fake.db, PARENT)

        assertEquals(listOf("users/$PARENT/profile/data", "users/$CHILD2/linkedParents/$PARENT"), fake.writes.map { it.path })
        assertEquals(mapOf("nickname" to "Ema", "avatar" to "🌷"), fake.data("users/$CHILD2/linkedParents/$PARENT"))
        assertTrue(appLog.count("ProfileSyncManager", "Linked profile copy failed: $CHILD: offline") >= 1)
    }

    @Test
    fun `a failed linked-children read skips the copies after the profile upload`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Ema", avatar = "🌷", role = UserRole.PARENT)
        fake.fail("users/$PARENT/linkedChildren", on = FakeFirestore.On.READ)

        manager.uploadProfile(fake.db, PARENT)

        assertEquals(listOf("users/$PARENT/profile/data"), fake.writes.map { it.path })
        assertTrue(appLog.count("ProfileSyncManager", "Linked profile copy update failed: offline") >= 1)
    }

    @Test
    fun `the linked-parent copy merges and keeps the entry's pairing code`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Ema", avatar = "🌷", role = UserRole.PARENT)
        fake.seed("users/$PARENT/linkedChildren/$CHILD")
        fake.seed("users/$CHILD/linkedParents/$PARENT", mapOf("nickname" to "Old", "avatar" to "👤", "pairingCode" to "ABCD1234"))

        manager.uploadProfile(fake.db, PARENT)

        assertEquals(
            mapOf("nickname" to "Ema", "avatar" to "🌷", "pairingCode" to "ABCD1234"),
            fake.data("users/$CHILD/linkedParents/$PARENT")
        )
    }

    @Test
    fun `linked children snapshot publishes the children and listens to each child's profile`() = runManagerTest {
        val added = mutableListOf<String>()
        val listen = mutableListOf<String>()
        fake.seed("users/$PARENT/linkedChildren/$CHILD", mapOf("nickname" to "Mari", "avatar" to "🐻"))
        fake.seed("users/$PARENT/linkedChildren/$CHILD2", mapOf("isInactive" to true))

        manager.listenToLinkedChildren(fake.db, PARENT, { added += it }, { listen += it }, {})
        fake.emit("users/$PARENT/linkedChildren")

        assertEquals(
            listOf(
                LinkedChild(CHILD, "Mari", "🐻", childColor(CHILD)),
                LinkedChild(CHILD2, "", "🦊", childColor(CHILD2), isInactive = true)
            ),
            manager.linkedChildren.value
        )
        assertEquals(listOf(CHILD, CHILD2), added)
        assertEquals(listOf(CHILD, CHILD2), listen)
        assertEquals(
            listOf("users/$PARENT/linkedChildren", "users/$CHILD/profile/data", "users/$CHILD2/profile/data"),
            fake.activeListenerPaths
        )
    }

    @Test
    fun `a child missing from the next snapshot loses its profile listener and triggers the remove callback`() = runManagerTest {
        val removed = mutableListOf<String>()
        fake.seed("users/$PARENT/linkedChildren/$CHILD", mapOf("nickname" to "Mari"))
        fake.seed("users/$PARENT/linkedChildren/$CHILD2", mapOf("nickname" to "Jüri"))
        manager.listenToLinkedChildren(fake.db, PARENT, {}, {}, { removed += it })
        fake.emit("users/$PARENT/linkedChildren")

        fake.remove("users/$PARENT/linkedChildren/$CHILD2")
        fake.emit("users/$PARENT/linkedChildren")

        assertEquals(listOf(CHILD), manager.linkedChildren.value.map { it.uid })
        assertEquals(listOf(CHILD2), removed)
        assertEquals(listOf("users/$CHILD2/profile/data"), fake.removedListenerPaths)
        assertEquals(listOf("users/$PARENT/linkedChildren", "users/$CHILD/profile/data"), fake.activeListenerPaths)
    }

    @Test
    fun `a child's profile snapshot updates that child's name, avatar and inactive flag`() = runManagerTest {
        listenToTwoChildren()

        fake.seed("users/$CHILD/profile/data", mapOf("nickname" to "Mari-Liis", "avatar" to "🐼", "isInactive" to true))
        fake.emit("users/$CHILD/profile/data")
        fake.seed("users/$CHILD2/profile/data", mapOf("avatar" to "🐸"))
        fake.emit("users/$CHILD2/profile/data")

        assertEquals(
            listOf(
                LinkedChild(CHILD, "Mari-Liis", "🐼", childColor(CHILD), isInactive = true),
                LinkedChild(CHILD2, "Jüri", "🦊", childColor(CHILD2))
            ),
            manager.linkedChildren.value
        )
    }

    @Test
    fun `a child profile error or missing profile doc leaves the children unchanged`() = runManagerTest {
        listenToTwoChildren()
        val before = manager.linkedChildren.value

        fake.emitError("users/$CHILD/profile/data")
        fake.emit("users/$CHILD2/profile/data")

        assertEquals(before, manager.linkedChildren.value)
        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("linkedChildProfile listener failed: $CHILD:") })
    }

    @Test
    fun `a later list or a failed unlink keeps the child's live name and avatar over the link's older copy`() = runManagerTest {
        listenToTwoChildren()
        fake.seed("users/$CHILD/profile/data", mapOf("nickname" to "Mari-Liis", "avatar" to "🐼"))
        fake.emit("users/$CHILD/profile/data")

        fake.seed("users/$PARENT/linkedChildren/$CHILD2", mapOf("nickname" to "Jüri", "isInactive" to true))
        fake.emit("users/$PARENT/linkedChildren")

        val live = LinkedChild(CHILD, "Mari-Liis", "🐼", childColor(CHILD))
        assertEquals(live, manager.linkedChildren.value.single { it.uid == CHILD })
        assertTrue(manager.linkedChildren.value.single { it.uid == CHILD2 }.isInactive)

        manager.removeLinkedChild(CHILD)
        assertTrue(manager.endUnlink(CHILD, failed = true))
        assertEquals(live, manager.linkedChildren.value.single { it.uid == CHILD })
    }

    @Test
    fun `linked children count as loaded from the first snapshot or error until clear`() = runManagerTest {
        manager.listenToLinkedChildren(fake.db, PARENT, {}, {}, {})
        assertFalse(manager.linkedChildrenLoaded.value)

        fake.emit("users/$PARENT/linkedChildren")
        assertTrue(manager.linkedChildrenLoaded.value)

        manager.clear()
        fake.emitError("users/$PARENT/linkedChildren")
        assertTrue("a failed listener is done, not loading forever", manager.linkedChildrenLoaded.value)

        manager.clear()
        assertFalse(manager.linkedChildrenLoaded.value)
    }

    @Test
    fun `a linked children listener error leaves the list unchanged`() = runManagerTest {
        fake.seed("users/$PARENT/linkedChildren/$CHILD", mapOf("nickname" to "Mari"))
        manager.listenToLinkedChildren(fake.db, PARENT, {}, {}, {})
        fake.emit("users/$PARENT/linkedChildren")
        val before = manager.linkedChildren.value

        fake.emitError("users/$PARENT/linkedChildren")

        assertEquals(before, manager.linkedChildren.value)
        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("linkedChildren listener failed:") })
    }

    @Test
    fun `removeLinkedChild drops the child and removes its profile listener`() = runManagerTest {
        listenToTwoChildren()

        manager.removeLinkedChild(CHILD)

        assertEquals(listOf(CHILD2), manager.linkedChildren.value.map { it.uid })
        assertEquals(listOf("users/$CHILD/profile/data"), fake.removedListenerPaths)
    }

    @Test
    fun `a cached snapshot without a child after a re-registration reports no removal, the server's does`() = runManagerTest {
        val removed = mutableListOf<String>()
        fake.seed("users/$PARENT/linkedChildren/$CHILD", mapOf("nickname" to "Mari"))
        manager.listenToLinkedChildren(fake.db, PARENT, {}, {}, { removed += it })
        fake.emit("users/$PARENT/linkedChildren")
        assertEquals(PARENT, manager.linkedChildrenConfirmedFor.value)
        manager.clear()
        assertNull(manager.linkedChildrenConfirmedFor.value)

        fake.emitError("users/$PARENT/linkedChildren")
        passRetryDelay()
        fake.remove("users/$PARENT/linkedChildren/$CHILD")
        fake.emit("users/$PARENT/linkedChildren", fromCache = true)
        assertTrue("a cache answer deletes nothing", removed.isEmpty())
        assertNull("a cache answer confirms nothing", manager.linkedChildrenConfirmedFor.value)

        fake.emit("users/$PARENT/linkedChildren")
        assertEquals(listOf(CHILD), removed)
        assertEquals(PARENT, manager.linkedChildrenConfirmedFor.value)
    }

    @Test
    fun `a pending local delete never reports a child gone, its rollback keeps it and its acknowledgement reports it once`() = runManagerTest {
        val removed = mutableListOf<String>()
        fake.seed("users/$PARENT/linkedChildren/$CHILD", mapOf("nickname" to "Mari"))
        manager.listenToLinkedChildren(fake.db, PARENT, {}, {}, { removed += it })
        fake.emit("users/$PARENT/linkedChildren")

        fake.remove("users/$PARENT/linkedChildren/$CHILD")
        fake.emit("users/$PARENT/linkedChildren", pendingWrites = true)
        fake.seed("users/$PARENT/linkedChildren/$CHILD", mapOf("nickname" to "Mari"))
        fake.emit("users/$PARENT/linkedChildren")
        assertTrue("a refused batch wipes nothing", removed.isEmpty())
        assertEquals(listOf(CHILD), manager.linkedChildren.value.map { it.uid })

        fake.remove("users/$PARENT/linkedChildren/$CHILD")
        fake.emit("users/$PARENT/linkedChildren", pendingWrites = true)
        assertTrue(removed.isEmpty())
        fake.emit("users/$PARENT/linkedChildren")
        assertEquals(listOf(CHILD), removed)
    }

    @Test
    fun `a child unlinked here stays out of snapshots until the unlink ends, and a failed unlink puts it back`() = runManagerTest {
        val removed = mutableListOf<String>()
        fake.seed("users/$PARENT/linkedChildren/$CHILD", mapOf("nickname" to "Mari"))
        fake.seed("users/$PARENT/linkedChildren/$CHILD2", mapOf("nickname" to "Jüri"))
        manager.listenToLinkedChildren(fake.db, PARENT, {}, {}, { removed += it })
        fake.emit("users/$PARENT/linkedChildren")

        manager.removeLinkedChild(CHILD)
        fake.emit("users/$PARENT/linkedChildren")
        assertEquals(listOf(CHILD2), manager.linkedChildren.value.map { it.uid })
        assertEquals(listOf("users/$PARENT/linkedChildren", "users/$CHILD2/profile/data"), fake.activeListenerPaths)

        assertTrue(manager.endUnlink(CHILD, failed = true))
        assertEquals(setOf(CHILD, CHILD2), manager.linkedChildren.value.map { it.uid }.toSet())
        assertTrue("users/$CHILD/profile/data" in fake.activeListenerPaths)

        manager.removeLinkedChild(CHILD)
        assertFalse("a successful unlink puts nothing back", manager.endUnlink(CHILD, failed = false))
        fake.remove("users/$PARENT/linkedChildren/$CHILD")
        fake.emit("users/$PARENT/linkedChildren")
        assertEquals(listOf(CHILD2), manager.linkedChildren.value.map { it.uid })
        assertTrue("forgotten by the unlink itself, not reported again", removed.isEmpty())
    }

    @Test
    fun `linked parents snapshot publishes the parents and reports whether there are any`() = runManagerTest {
        var hasParentsFor: String? = null
        var noParents = 0
        fake.seed("users/$CHILD/linkedParents/$PARENT", mapOf("nickname" to "Ema", "avatar" to "🌷"))
        fake.seed("users/$CHILD/linkedParents/p2")
        manager.listenToLinkedParents(fake.db, CHILD, { hasParentsFor = it }, { noParents++ })

        fake.emit("users/$CHILD/linkedParents")

        assertTrue(manager.hasLinkedParents.value)
        assertEquals(listOf(LinkedParent("p2", "", "👤"), LinkedParent(PARENT, "Ema", "🌷")), manager.linkedParentsList.value)
        assertEquals(CHILD, hasParentsFor)

        fake.remove("users/$CHILD/linkedParents/$PARENT")
        fake.remove("users/$CHILD/linkedParents/p2")
        fake.emit("users/$CHILD/linkedParents")

        assertFalse(manager.hasLinkedParents.value)
        assertTrue(manager.linkedParentsList.value.isEmpty())
        assertEquals(1, noParents)
    }

    @Test
    fun `a linked parents listener error leaves the state unchanged`() = runManagerTest {
        fake.seed("users/$CHILD/linkedParents/$PARENT", mapOf("nickname" to "Ema"))
        manager.listenToLinkedParents(fake.db, CHILD, {}, {})
        fake.emit("users/$CHILD/linkedParents")

        fake.emitError("users/$CHILD/linkedParents")

        assertTrue(manager.hasLinkedParents.value)
        assertEquals(listOf(PARENT), manager.linkedParentsList.value.map { it.uid })
        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("linkedParents listener failed:") })
    }

    @Test
    fun `the linked-parents and dependents listeners settle on a snapshot or an error, while loaded needs a snapshot`() = runManagerTest {
        manager.listenToLinkedParents(fake.db, CHILD, {}, {})
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        assertFalse(manager.linkedParentsSettled.value)
        assertFalse(manager.dependentsSettled.value)

        fake.emitError("users/$CHILD/linkedParents")
        fake.emitError("users/$PARENT/dependents")
        assertTrue(manager.linkedParentsSettled.value)
        assertTrue(manager.dependentsSettled.value)
        assertFalse(manager.linkedParentsLoaded.value)
        assertNull(manager.dependentsConfirmedFor.value)

        manager.clear()
        assertFalse(manager.linkedParentsSettled.value)
        assertFalse(manager.dependentsSettled.value)
        manager.listenToLinkedParents(fake.db, CHILD, {}, {})
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        fake.emit("users/$CHILD/linkedParents")
        fake.emit("users/$PARENT/dependents")
        assertTrue(manager.linkedParentsSettled.value)
        assertTrue(manager.dependentsSettled.value)
    }

    @Test
    fun `a remote promotion to parent is saved and reported once`() = runManagerTest {
        var local = UserProfile(nickname = "Mari", role = UserRole.CHILD)
        every { profileStore.get() } answers { local }
        every { profileStore.save(any()) } answers { local = firstArg() }
        val roleChanges = mutableListOf<Boolean>()
        fake.seed("users/$CHILD/profile/data", mapOf("role" to UserRole.PARENT.key))
        manager.listenToOwnProfile(fake.db, CHILD) { roleChanges += it }

        fake.emit("users/$CHILD/profile/data")
        fake.emit("users/$CHILD/profile/data")

        verify(exactly = 1) { profileStore.save(UserProfile(nickname = "Mari", role = UserRole.PARENT)) }
        assertEquals(listOf(false), roleChanges)
    }

    @Test
    fun `a profile doc the server no longer has clears the stored deletion flags and keeps the role`() = runManagerTest {
        var local = UserProfile(nickname = "Mari", role = UserRole.PARENT, isInactive = true, pendingDeletion = true)
        every { profileStore.get() } answers { local }
        every { profileStore.save(any()) } answers { local = firstArg() }
        manager.listenToOwnProfile(fake.db, CHILD) {}

        fake.emit("users/$CHILD/profile/data")
        fake.emit("users/$CHILD/profile/data")

        verify(exactly = 1) { profileStore.save(UserProfile(nickname = "Mari", role = UserRole.PARENT)) }
    }

    @Test
    fun `a profile doc missing only from the cache keeps the stored deletion flags`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Mari", isInactive = true, pendingDeletion = true)
        manager.listenToOwnProfile(fake.db, CHILD) {}

        fake.emit("users/$CHILD/profile/data", fromCache = true)

        verify(exactly = 0) { profileStore.save(any()) }
    }

    @Test
    fun `a remote profile without a role keeps the local role`() = runManagerTest {
        var local = UserProfile(nickname = "Mari", role = UserRole.PARENT)
        every { profileStore.get() } answers { local }
        every { profileStore.save(any()) } answers { local = firstArg() }
        fake.seed("users/$CHILD/profile/data", mapOf("nickname" to "Mari", "isInactive" to true))
        manager.listenToOwnProfile(fake.db, CHILD) {}

        fake.emit("users/$CHILD/profile/data")

        verify(exactly = 1) { profileStore.save(UserProfile(nickname = "Mari", role = UserRole.PARENT, isInactive = true)) }
    }

    @Test
    fun `a server-confirmed pending deletion on an active account with no request is cleared`() = runManagerTest {
        var local = UserProfile(nickname = "Mari", role = UserRole.CHILD)
        every { profileStore.get() } answers { local }
        every { profileStore.save(any()) } answers { local = firstArg() }
        fake.seed("users/$CHILD/profile/data", mapOf("role" to UserRole.CHILD.key, "pendingDeletion" to true))
        manager.listenToOwnProfile(fake.db, CHILD) {}

        fake.emit("users/$CHILD/profile/data")
        advanceUntilIdle()

        assertEquals(
            listOf(Write(Op.UPDATE, "users/$CHILD/profile/data", mapOf("pendingDeletion" to false))),
            fake.writes
        )
        assertEquals(1, appLog.count("ProfileSyncManager", "Cleared a pending deletion that had no request"))
    }

    @Test
    fun `a pending deletion keeps its flag while the request exists, on a closed account, or unconfirmed`() = runManagerTest {
        var local = UserProfile(nickname = "Mari", role = UserRole.CHILD)
        every { profileStore.get() } answers { local }
        every { profileStore.save(any()) } answers { local = firstArg() }
        val profile = "users/$CHILD/profile/data"
        manager.listenToOwnProfile(fake.db, CHILD) {}

        fake.seed(profile, mapOf("role" to UserRole.CHILD.key, "pendingDeletion" to true))
        fake.seed("accountDeletionRequests/$CHILD", mapOf("nickname" to "Mari"))
        fake.emit(profile)
        advanceUntilIdle()
        fake.remove("accountDeletionRequests/$CHILD")
        fake.emit(profile, fromCache = true)
        fake.emit(profile, pendingWrites = true)
        fake.seed(profile, mapOf("role" to UserRole.CHILD.key, "pendingDeletion" to true, "isInactive" to true))
        fake.emit(profile)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
    }

    @Test
    fun `a failed pending-deletion check is logged and a later snapshot tries again`() = runManagerTest {
        var local = UserProfile(nickname = "Mari", role = UserRole.CHILD)
        every { profileStore.get() } answers { local }
        every { profileStore.save(any()) } answers { local = firstArg() }
        val profile = "users/$CHILD/profile/data"
        fake.seed(profile, mapOf("role" to UserRole.CHILD.key, "pendingDeletion" to true))
        fake.fail("accountDeletionRequests/$CHILD", on = FakeFirestore.On.READ)
        manager.listenToOwnProfile(fake.db, CHILD) {}

        fake.emit(profile)
        advanceUntilIdle()
        fake.fail("accountDeletionRequests/$CHILD", on = FakeFirestore.On.DELETE)
        fake.emit(profile)
        advanceUntilIdle()

        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("Clearing a pending deletion without a request failed") })
        assertEquals(listOf(Write(Op.UPDATE, profile, mapOf("pendingDeletion" to false))), fake.writes)
    }

    @Test
    fun `an own-profile error or missing doc saves nothing`() = runManagerTest {
        var roleChanges = 0
        manager.listenToOwnProfile(fake.db, CHILD) { roleChanges++ }

        fake.emitError("users/$CHILD/profile/data")
        fake.emit("users/$CHILD/profile/data")

        verify(exactly = 0) { profileStore.save(any()) }
        assertEquals(0, roleChanges)
        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("ownProfile listener failed:") })
    }

    @Test
    fun `dependents snapshot publishes the dependents, marks them loaded and reports each`() = runManagerTest {
        val added = mutableListOf<Pair<String, String>>()
        fake.seed("users/$PARENT/dependents/$DEP", mapOf("nickname" to "Vanaema", "avatar" to "👵"))
        fake.seed("users/$PARENT/dependents/dep2")
        manager.listenToDependents(fake.db, PARENT) { parent, id -> added += parent to id }

        fake.emit("users/$PARENT/dependents")

        assertEquals(
            listOf(
                DependentPerson(DEP, "Vanaema", "👵", dependentColor(DEP)),
                DependentPerson("dep2", "", "👤", dependentColor("dep2"))
            ),
            manager.dependents.value
        )
        assertEquals(PARENT, manager.dependentsConfirmedFor.value)
        assertEquals(listOf(PARENT to DEP, PARENT to "dep2"), added)
    }

    @Test
    fun `a dependents listener error leaves them unloaded`() = runManagerTest {
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }

        fake.emitError("users/$PARENT/dependents")

        assertTrue(manager.dependents.value.isEmpty())
        assertNull(manager.dependentsConfirmedFor.value)
        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("dependents listener failed:") })
    }

    @Test
    fun `createDependent sets nickname and avatar under a new id`() = runManagerTest {
        manager.createDependent(fake.db, PARENT, "Vanaema", "👵") { error(it) }
        advanceUntilIdle()

        val write = fake.writes.single()
        assertTrue(write.path, write.path.matches(Regex("users/$PARENT/dependents/[0-9a-f-]{36}")))
        assertEquals(Write(Op.SET, write.path, mapOf("nickname" to "Vanaema", "avatar" to "👵")), write)
    }

    @Test
    fun `updateDependent updates the dependent doc, never recreates a deleted one, and reports a failure`() = runManagerTest {
        val errors = mutableListOf<String>()
        fake.seed("users/$PARENT/dependents/$DEP", mapOf("nickname" to "Vanaema", "avatar" to "👵", "deleting" to false))
        manager.updateDependent(fake.db, PARENT, DEP, "Vanaisa", "👴") { errors += it }
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.UPDATE, "users/$PARENT/dependents/$DEP", mapOf("nickname" to "Vanaisa", "avatar" to "👴"))), fake.writes)
        assertEquals(false, fake.data("users/$PARENT/dependents/$DEP")!!["deleting"])

        fake.remove("users/$PARENT/dependents/$DEP")
        manager.updateDependent(fake.db, PARENT, DEP, "Vanaisa", "👴") { errors += it }
        advanceUntilIdle()
        assertNull(fake.data("users/$PARENT/dependents/$DEP"))
        assertEquals(listOf("sync.error.dependent_update_failed"), errors)
        errors.clear()
        fake.seed("users/$PARENT/dependents/$DEP")

        fake.fail("users/$PARENT/dependents/$DEP")
        manager.updateDependent(fake.db, PARENT, DEP, "Vanaisa", "👴") { errors += it }
        advanceUntilIdle()

        assertEquals(listOf("sync.error.dependent_update_failed"), errors)
    }

    @Test
    fun `deleteDependent flags the dependent by update, batch-deletes every mark collection and the retired one, then the dependent doc, then reports removal`() = runManagerTest {
        val removed = mutableListOf<String>()
        val collections = listOf(RETIRED_MARK_COLLECTION) + MARK_COLLECTIONS
        collections.forEach { fake.seed("marks/$PARENT/dependents/$DEP/$it/x-$it") }
        seedDependents()

        assertTrue(manager.deleteDependent(fake.db, PARENT, DEP, { error(it) }, { removed += it }))

        assertEquals(
            listOf(Write(Op.UPDATE, "users/$PARENT/dependents/$DEP", mapOf("deleting" to true))) +
                collections.map { Write(Op.DELETE, "marks/$PARENT/dependents/$DEP/$it/x-$it", batched = true) } +
                Write(Op.DELETE, "users/$PARENT/dependents/$DEP", batched = true),
            fake.writes
        )
        assertEquals(listOf(DEP), removed)
        assertEquals(listOf("dep2"), manager.dependents.value.map { it.id })
    }

    @Test
    fun `a failed dependent delete keeps the dependent and reports the error`() = runManagerTest {
        val errors = mutableListOf<String>()
        var removed = 0
        fake.seed("marks/$PARENT/dependents/$DEP/symptomMarks/q1")
        seedDependents()
        fake.fail("users/$PARENT/dependents/$DEP")

        assertFalse(manager.deleteDependent(fake.db, PARENT, DEP, { errors += it }, { removed++ }))

        assertTrue(fake.writes.isEmpty())
        assertEquals(0, removed)
        assertEquals(listOf("sync.error.dependent_delete_failed"), errors)
        assertEquals(listOf(DEP, "dep2"), manager.dependents.value.map { it.id })
    }

    @Test
    fun `a dependent with more than 500 marks is deleted in chunks and a failed second chunk keeps the dependent`() = runManagerTest {
        val errors = mutableListOf<String>()
        var removed = 0
        val marks = (0 until 501).map { "marks/$PARENT/dependents/$DEP/symptomMarks/q%03d".format(it) }
        marks.forEach { fake.seed(it) }
        seedDependents()
        fake.fail("users/$PARENT/dependents/$DEP", on = FakeFirestore.On.DELETE)

        assertFalse(manager.deleteDependent(fake.db, PARENT, DEP, { errors += it }, { removed++ }))

        assertEquals(
            listOf(Write(Op.UPDATE, "users/$PARENT/dependents/$DEP", mapOf("deleting" to true))) +
                marks.take(500).map { Write(Op.DELETE, it, batched = true) } +
                Write(Op.UPDATE, "users/$PARENT/dependents/$DEP", mapOf("deleting" to false)),
            fake.writes
        )
        assertEquals(0, removed)
        assertEquals(listOf("sync.error.dependent_delete_failed"), errors)
        assertEquals(listOf(DEP, "dep2"), manager.dependents.value.map { it.id })
    }

    @Test
    fun `a failed server read of the dependent's marks deletes nothing`() = runManagerTest {
        val errors = mutableListOf<String>()
        fake.seed("marks/$PARENT/dependents/$DEP/symptomMarks/q1")
        seedDependents()
        fake.fail("marks/$PARENT/dependents/$DEP/medicationRecords", on = FakeFirestore.On.READ)

        assertFalse(manager.deleteDependent(fake.db, PARENT, DEP, { errors += it }, { error("removed") }))

        assertTrue(fake.writes.none { it.op == Op.DELETE })
        assertEquals(false, fake.data("users/$PARENT/dependents/$DEP")!!["deleting"])
        assertEquals(listOf("sync.error.dependent_delete_failed"), errors)
        assertEquals(listOf(DEP, "dep2"), manager.dependents.value.map { it.id })
    }

    @Test
    fun `a dependent delete commit that never completes times out after 30 seconds`() = runManagerTest {
        val errors = mutableListOf<String>()
        seedDependents()
        fake.hang("users/$PARENT/dependents/$DEP", on = FakeFirestore.On.DELETE)

        assertFalse(manager.deleteDependent(fake.db, PARENT, DEP, { errors += it }, { error("removed") }))

        assertEquals(DELETE_BATCH_TIMEOUT.inWholeMilliseconds, currentTime)
        assertEquals(listOf("sync.error.dependent_delete_failed"), errors)
        assertEquals(listOf(DEP, "dep2"), manager.dependents.value.map { it.id })
    }

    @Test
    fun `a cancellation during dependent deletion is rethrown, not reported`() = runManagerTest {
        seedDependents()
        fake.fail("marks/$PARENT/dependents/$DEP/symptomMarks", CancellationException("left the screen"), on = FakeFirestore.On.READ)

        val thrown = runCatching {
            manager.deleteDependent(fake.db, PARENT, DEP, { error("reported: $it") }, { error("removed") })
        }.exceptionOrNull()

        assertTrue(thrown.toString(), thrown is CancellationException)
        assertEquals(listOf(DEP, "dep2"), manager.dependents.value.map { it.id })
    }

    @Test
    fun `a dependent missing from a server snapshot is reported removed, from a cached one not`() = runManagerTest {
        val removed = mutableListOf<String>()
        fake.seed("users/$PARENT/dependents/$DEP")
        fake.seed("users/$PARENT/dependents/dep2")
        manager.listenToDependents(fake.db, PARENT, onDependentRemoved = { removed += it }) { _, _ -> }
        fake.emit("users/$PARENT/dependents", fromCache = true)

        fake.remove("users/$PARENT/dependents/$DEP")
        fake.emit("users/$PARENT/dependents", fromCache = true)
        assertTrue(removed.isEmpty())
        assertNull(manager.dependentsConfirmedFor.value)

        fake.emit("users/$PARENT/dependents")
        assertEquals(listOf(DEP), removed)
        assertEquals(PARENT, manager.dependentsConfirmedFor.value)
        assertEquals(setOf(DEP, "dep2"), knownDependentIds[PARENT])
        reconnect("users/$PARENT/dependents")
        assertEquals(listOf(DEP, DEP), removed)

        manager.forgetKnownDependent(PARENT, DEP)
        reconnect("users/$PARENT/dependents")
        assertEquals(listOf(DEP, DEP), removed)
        assertEquals(setOf("dep2"), knownDependentIds[PARENT])

        manager.rememberRemovedDependent(PARENT, DEP)
        reconnect("users/$PARENT/dependents")
        assertEquals(listOf(DEP, DEP, DEP), removed)
    }

    @Test
    fun `a dependent deleted while the app was closed is reported removed on the first server snapshot`() = runManagerTest {
        val removed = mutableListOf<String>()
        knownDependentIds[PARENT] = setOf(DEP, "dep2")
        knownDependentIds["otherParent"] = setOf("theirs")
        fake.seed("users/$PARENT/dependents/dep2")
        manager.listenToDependents(fake.db, PARENT, onDependentRemoved = { removed += it }) { _, _ -> }

        fake.emit("users/$PARENT/dependents")

        assertEquals(listOf(DEP), removed)
        assertEquals(setOf(DEP, "dep2"), knownDependentIds[PARENT])
        assertEquals(setOf("theirs"), knownDependentIds["otherParent"])
    }

    @Test
    fun `a dependent flagged deleting is hidden, never reported added or removed, and reported for resuming`() = runManagerTest {
        val added = mutableListOf<String>()
        val removed = mutableListOf<String>()
        val deleting = mutableListOf<String>()
        fake.seed("users/$PARENT/dependents/$DEP", mapOf("nickname" to "Vanaema", "deleting" to true))
        fake.seed("users/$PARENT/dependents/dep2", mapOf("deleting" to false))
        manager.listenToDependents(fake.db, PARENT, { removed += it }, { deleting += it }) { _, id -> added += id }

        fake.emit("users/$PARENT/dependents")

        assertEquals(listOf("dep2"), manager.dependents.value.map { it.id })
        assertEquals(setOf(DEP), manager.deletingDependentIds.value)
        assertEquals(listOf("dep2"), added)
        assertEquals(listOf(DEP), deleting)
        assertTrue(removed.isEmpty())
        assertEquals(setOf(DEP, "dep2"), knownDependentIds[PARENT])

        fake.seed("users/$PARENT/dependents/$DEP", mapOf("nickname" to "Vanaema"))
        fake.emit("users/$PARENT/dependents")
        assertEquals(listOf(DEP, "dep2"), manager.dependents.value.map { it.id })
        assertTrue(manager.deletingDependentIds.value.isEmpty())
    }

    @Test
    fun `updateDependent leaves a dependent that is being deleted alone`() = runManagerTest {
        fake.seed("users/$PARENT/dependents/$DEP", mapOf("nickname" to "Vanaema", "deleting" to true))
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        fake.emit("users/$PARENT/dependents")

        manager.updateDependent(fake.db, PARENT, DEP, "Vanaisa", "👴") { error(it) }
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
    }

    private fun onLastMarkRead(onRead: (call: Int) -> Exception?) {
        fake.onRead("marks/$PARENT/dependents/$DEP/${MARK_COLLECTIONS.last()}", onRead)
    }

    @Test
    fun `marks a write recreated during the deletion are swept again, before the local cleanup`() = runManagerTest {
        fake.seed("marks/$PARENT/dependents/$DEP/symptomMarks/q1")
        seedDependents()
        onLastMarkRead { call ->
            if (call == 1) fake.seed("marks/$PARENT/dependents/$DEP/symptomMarks/late")
            null
        }
        var lateGoneAtCleanup: Boolean? = null

        assertTrue(
            manager.deleteDependent(fake.db, PARENT, DEP, { error(it) }) {
                lateGoneAtCleanup = fake.data("marks/$PARENT/dependents/$DEP/symptomMarks/late") == null
            }
        )

        assertEquals(true, lateGoneAtCleanup)
        assertEquals(Write(Op.DELETE, "marks/$PARENT/dependents/$DEP/symptomMarks/late", batched = true), fake.writes.last())
    }

    @Test
    fun `a failed re-sweep is only logged, the dependent stays deleted`() = runManagerTest {
        seedDependents()
        onLastMarkRead { call -> if (call == 2) RuntimeException("offline") else null }
        var removed = 0

        assertTrue(manager.deleteDependent(fake.db, PARENT, DEP, { error(it) }) { removed++ })

        assertEquals(1, removed)
        assertNull(fake.data("users/$PARENT/dependents/$DEP"))
        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("Dependent mark re-sweep failed") })
    }

    @Test
    fun `a failed or hanging flag write deletes nothing and reports the error`() = runManagerTest {
        val errors = mutableListOf<String>()
        fake.seed("marks/$PARENT/dependents/$DEP/symptomMarks/q1")
        seedDependents()
        fake.fail("users/$PARENT/dependents/$DEP", on = FakeFirestore.On.UPDATE)

        assertFalse(manager.deleteDependent(fake.db, PARENT, DEP, { errors += it }, { error("removed") }))

        fake.hang("users/$PARENT/dependents/$DEP", on = FakeFirestore.On.UPDATE)
        assertFalse(manager.deleteDependent(fake.db, PARENT, DEP, { errors += it }, { error("removed") }))

        assertTrue(fake.writes.isEmpty())
        assertEquals(2 * DELETE_BATCH_TIMEOUT.inWholeMilliseconds, currentTime)
        assertEquals(listOf("sync.error.dependent_delete_failed", "sync.error.dependent_delete_failed"), errors)
        assertEquals(listOf(DEP, "dep2"), manager.dependents.value.map { it.id })
    }

    @Test
    fun `a dependent doc already deleted elsewhere is not recreated, its marks still go`() = runManagerTest {
        val removed = mutableListOf<String>()
        fake.seed("marks/$PARENT/dependents/$DEP/symptomMarks/q1")
        seedDependents()
        fake.remove("users/$PARENT/dependents/$DEP")

        assertTrue(manager.deleteDependent(fake.db, PARENT, DEP, { error(it) }) { removed += it })

        assertNull(fake.data("users/$PARENT/dependents/$DEP"))
        assertEquals(listOf(Write(Op.DELETE, "marks/$PARENT/dependents/$DEP/symptomMarks/q1", batched = true)), fake.writes)
        assertEquals(listOf(DEP), removed)
    }

    @Test
    fun `a failed resumed deletion keeps the flag, a failed own deletion clears it`() = runManagerTest {
        seedDependents()
        fake.seed("users/$PARENT/dependents/$DEP", mapOf("nickname" to "Vanaema", "deleting" to true))
        fake.fail("marks/$PARENT/dependents/$DEP/symptomMarks", on = FakeFirestore.On.READ)

        assertFalse(manager.resumeDependentDeletion(fake.db, PARENT, DEP) { error("removed") })
        assertEquals(true, fake.data("users/$PARENT/dependents/$DEP")!!["deleting"])
        assertEquals(1, appLog.count("ProfileSyncManager") { it.startsWith("Resumed dependent deletion failed") })

        assertFalse(manager.deleteDependent(fake.db, PARENT, DEP, {}, { error("removed") }))
        assertEquals(false, fake.data("users/$PARENT/dependents/$DEP")!!["deleting"])
    }

    @Test
    fun `a second deletion of a dependent already being deleted returns false at once`() = runManagerTest {
        seedDependents()
        fake.hang("users/$PARENT/dependents/$DEP", on = FakeFirestore.On.DELETE)
        val first = async { manager.deleteDependent(fake.db, PARENT, DEP, {}, { error("removed") }) }
        runCurrent()
        assertEquals(setOf(DEP), manager.deletingDependentIds.value)

        assertFalse(manager.deleteDependent(fake.db, PARENT, DEP, { error(it) }, { error("removed") }))

        assertFalse(first.await())
        assertTrue(manager.deletingDependentIds.value.isEmpty())
    }

    @Test
    fun `a dependent deleted here is not reported removed by the next server snapshot`() = runManagerTest {
        val removed = mutableListOf<String>()
        fake.seed("users/$PARENT/dependents/$DEP")
        fake.seed("users/$PARENT/dependents/dep2")
        manager.listenToDependents(fake.db, PARENT, onDependentRemoved = { removed += it }) { _, _ -> }
        fake.emit("users/$PARENT/dependents")

        assertTrue(
            manager.deleteDependent(fake.db, PARENT, DEP, { error(it) }) {
                fake.emit("users/$PARENT/dependents")
            }
        )
        reconnect("users/$PARENT/dependents")

        assertTrue(removed.isEmpty())
        assertEquals(setOf("dep2"), knownDependentIds[PARENT])
    }

    private fun reconnect(path: String) {
        fake.emit(path, fromCache = true)
        fake.emit(path)
    }

    @Test
    fun `the server confirming a cached snapshot without a change persists the known ids`() = runManagerTest {
        val added = mutableListOf<String>()
        val removed = mutableListOf<String>()
        fake.seed("users/$PARENT/dependents/$DEP")
        manager.listenToDependents(fake.db, PARENT, onDependentRemoved = { removed += it }) { _, id -> added += id }

        fake.emit("users/$PARENT/dependents", fromCache = true)
        assertNull(knownDependentIds[PARENT])

        fake.emit("users/$PARENT/dependents")

        assertEquals(setOf(DEP), knownDependentIds[PARENT])
        assertTrue(removed.isEmpty())
        assertEquals(listOf(DEP, DEP), added)
        assertEquals(listOf(DEP), manager.dependents.value.map { it.id })
    }

    @Test
    fun `the server confirming a cached snapshot reports a known dependent the cache no longer has`() = runManagerTest {
        val removed = mutableListOf<String>()
        knownDependentIds[PARENT] = setOf(DEP, "dep2")
        fake.seed("users/$PARENT/dependents/dep2")
        manager.listenToDependents(fake.db, PARENT, onDependentRemoved = { removed += it }) { _, _ -> }

        fake.emit("users/$PARENT/dependents", fromCache = true)
        assertTrue(removed.isEmpty())

        fake.emit("users/$PARENT/dependents")

        assertEquals(listOf(DEP), removed)
        assertEquals(setOf(DEP, "dep2"), knownDependentIds[PARENT])
    }

    @Test
    fun `a metadata-only event that does not turn a cached view into a server one is skipped`() = runManagerTest {
        val added = mutableListOf<String>()
        val deleting = mutableListOf<String>()
        fake.seed("users/$PARENT/dependents/$DEP")
        fake.seed("users/$PARENT/dependents/dep2", mapOf("deleting" to true))
        manager.listenToDependents(fake.db, PARENT, onDependentDeleting = { deleting += it }) { _, id -> added += id }
        fake.emit("users/$PARENT/dependents")
        verify(exactly = 1) { profileStore.setKnownDependentIds(PARENT, any()) }

        fake.emit("users/$PARENT/dependents")
        fake.emit("users/$PARENT/dependents", fromCache = true)
        fake.emit("users/$PARENT/dependents", fromCache = true)

        assertEquals(listOf(DEP), added)
        assertEquals(listOf("dep2"), deleting)
        verify(exactly = 1) { profileStore.setKnownDependentIds(PARENT, any()) }

        fake.emit("users/$PARENT/dependents")
        assertEquals(listOf(DEP, DEP), added)
        verify(exactly = 2) { profileStore.setKnownDependentIds(PARENT, any()) }
    }

    @Test
    fun `a document change is handled whatever the metadata, and a new registration starts afresh`() = runManagerTest {
        val added = mutableListOf<String>()
        fake.seed("users/$PARENT/dependents/$DEP")
        manager.listenToDependents(fake.db, PARENT) { _, id -> added += id }
        fake.emit("users/$PARENT/dependents")

        fake.seed("users/$PARENT/dependents/dep2")
        fake.emit("users/$PARENT/dependents")
        fake.seed("users/$PARENT/dependents/dep2", mapOf("nickname" to "Vanaisa"))
        fake.emit("users/$PARENT/dependents", fromCache = true)
        assertEquals(listOf(DEP, DEP, "dep2", DEP, "dep2"), added)
        assertEquals("Vanaisa", manager.dependents.value.single { it.id == "dep2" }.nickname)

        manager.listenToDependents(fake.db, PARENT) { _, id -> added += id }
        fake.emit("users/$PARENT/dependents", fromCache = true)
        assertEquals(listOf(DEP, DEP, "dep2", DEP, "dep2", DEP, "dep2"), added)
        assertEquals(listOf("users/$PARENT/dependents"), fake.activeListenerPaths)
    }

    @Test
    fun `a first server snapshot without dependents persists the empty set`() = runManagerTest {
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }

        fake.emit("users/$PARENT/dependents")

        assertEquals(emptySet<String>(), knownDependentIds[PARENT])
        assertEquals(PARENT, manager.dependentsConfirmedFor.value)
    }

    @Test
    fun `the dependents listener asks for metadata changes`() {
        val coll = mockk<CollectionReference>()
        val users = mockk<CollectionReference>()
        val userDoc = mockk<DocumentReference>()
        every { db.collection("users") } returns users
        every { users.document(PARENT) } returns userDoc
        every { userDoc.collection("dependents") } returns coll
        every { coll.firestore } returns db
        every { coll.addSnapshotListener(any<Executor>(), any<MetadataChanges>(), any<EventListener<QuerySnapshot>>()) } returns mockk(relaxed = true)

        ProfileSyncManager(TestScope(), profileStore).listenToDependents(commonDb(db), PARENT) { _, _ -> }

        verify(exactly = 1) { coll.addSnapshotListener(any<Executor>(), MetadataChanges.INCLUDE, any<EventListener<QuerySnapshot>>()) }
    }

    private fun TestScope.passRetryDelay(wait: Duration = ListenerRetry.BASE_DELAY) {
        advanceTimeBy(wait)
        runCurrent()
    }

    @Test
    fun `a linked children listener error registers it again after the backoff, and its snapshot is handled`() = runManagerTest {
        manager.listenToLinkedChildren(fake.db, PARENT, {}, {}, {})
        fake.emitError("users/$PARENT/linkedChildren")

        passRetryDelay(ListenerRetry.BASE_DELAY - 1.milliseconds)
        assertTrue("not before the backoff", fake.removedListenerPaths.isEmpty())
        passRetryDelay(1.milliseconds)
        assertEquals(listOf("users/$PARENT/linkedChildren"), fake.removedListenerPaths)
        assertEquals(listOf("users/$PARENT/linkedChildren"), fake.activeListenerPaths)

        fake.seed("users/$PARENT/linkedChildren/$CHILD", mapOf("nickname" to "Mari"))
        fake.emit("users/$PARENT/linkedChildren")
        assertEquals(listOf(CHILD), manager.linkedChildren.value.map { it.uid })
    }

    @Test
    fun `the own-profile, linked-parents and dependents listeners come back after an error`() = runManagerTest {
        manager.listenToOwnProfile(fake.db, PARENT) {}
        manager.listenToLinkedParents(fake.db, PARENT, {}, {})
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        val paths = listOf("users/$PARENT/profile/data", "users/$PARENT/linkedParents", "users/$PARENT/dependents")
        paths.forEach { fake.emitError(it) }

        passRetryDelay()

        assertEquals(paths, fake.removedListenerPaths)
        assertEquals(paths, fake.activeListenerPaths)
    }

    @Test
    fun `the backoff doubles up to the cap, then the listener stays stopped until retried by hand`() = runManagerTest {
        manager.listenToOwnProfile(fake.db, PARENT) {}
        val path = "users/$PARENT/profile/data"
        var wait = ListenerRetry.BASE_DELAY
        repeat(ListenerRetry.MAX_ATTEMPTS) { attempt ->
            fake.emitError(path)
            passRetryDelay(wait - 1.milliseconds)
            assertEquals("attempt ${attempt + 1} waits $wait", attempt, fake.removedListenerPaths.size)
            passRetryDelay(1.milliseconds)
            assertEquals(attempt + 1, fake.removedListenerPaths.size)
            wait = (wait * 2).coerceAtMost(ListenerRetry.MAX_DELAY)
        }

        fake.emitError(path)
        advanceTimeBy(ListenerRetry.MAX_DELAY * 10)
        runCurrent()
        assertEquals("stopped after the last automatic retry", ListenerRetry.MAX_ATTEMPTS, fake.removedListenerPaths.size)
        assertEquals(1, appLog.count("ListenerRetry") { it.startsWith("Listener stays stopped") })

        manager.retryStoppedListeners()
        assertEquals(ListenerRetry.MAX_ATTEMPTS + 1, fake.removedListenerPaths.size)
        assertEquals(listOf(path), fake.activeListenerPaths)

        fake.emitError(path)
        passRetryDelay()
        assertEquals(ListenerRetry.MAX_ATTEMPTS + 2, fake.removedListenerPaths.size)
    }

    @Test
    fun `a snapshot starts the backoff afresh`() = runManagerTest {
        manager.listenToOwnProfile(fake.db, PARENT) {}
        val path = "users/$PARENT/profile/data"
        fake.emitError(path)
        passRetryDelay()
        fake.emitError(path)
        passRetryDelay(ListenerRetry.BASE_DELAY * 2)
        assertEquals(2, fake.removedListenerPaths.size)

        fake.emit(path)
        fake.emitError(path)
        passRetryDelay()
        assertEquals(3, fake.removedListenerPaths.size)
    }

    @Test
    fun `retrying by hand leaves a live listener alone`() = runManagerTest {
        manager.listenToOwnProfile(fake.db, PARENT) {}
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        fake.emitError("users/$PARENT/dependents")

        manager.retryStoppedListeners()

        assertEquals(listOf("users/$PARENT/dependents"), fake.removedListenerPaths)
        passRetryDelay(ListenerRetry.MAX_DELAY * 10)
        assertEquals("the waiting retry was replaced, not run as well", 1, fake.removedListenerPaths.size)
    }

    @Test
    fun `a new registration or dispose cancels a waiting retry`() = runManagerTest {
        manager.listenToOwnProfile(fake.db, PARENT) {}
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        fake.emitError("users/$PARENT/profile/data")
        fake.emitError("users/$PARENT/dependents")
        manager.listenToDependents(fake.db, OTHER) { _, _ -> }

        passRetryDelay()
        assertEquals(listOf("users/$OTHER/dependents", "users/$PARENT/profile/data"), fake.activeListenerPaths)

        fake.emitError("users/$PARENT/profile/data")
        manager.dispose()
        manager.retryStoppedListeners()
        passRetryDelay(ListenerRetry.MAX_DELAY * 10)
        assertTrue(fake.activeListenerPaths.isEmpty())
    }

    @Test
    fun `a still-linked child's profile listener comes back, an unlinked child's does not`() = runManagerTest {
        val removed = mutableListOf<String>()
        fake.seed("users/$PARENT/linkedChildren/$CHILD", mapOf("nickname" to "Mari"))
        fake.seed("users/$PARENT/linkedChildren/$CHILD2", mapOf("nickname" to "Jüri"))
        manager.listenToLinkedChildren(fake.db, PARENT, {}, {}, { removed += it })
        fake.emit("users/$PARENT/linkedChildren")

        fake.emitError("users/$CHILD/profile/data")
        fake.emitError("users/$CHILD2/profile/data", FakeFirestore.permissionDenied())
        fake.remove("users/$PARENT/linkedChildren/$CHILD2")
        fake.emit("users/$PARENT/linkedChildren")
        passRetryDelay(ListenerRetry.MAX_DELAY * 10)

        assertEquals(listOf(CHILD2), removed)
        assertEquals(listOf("users/$PARENT/linkedChildren", "users/$CHILD/profile/data"), fake.activeListenerPaths)
        assertEquals(listOf("users/$CHILD/profile/data"), fake.removedListenerPaths)
    }

    @Test
    fun `a child removed or dropped from the list before its retry runs is not listened to again`() = runManagerTest {
        val removed = mutableListOf<String>()
        fake.seed("users/$PARENT/linkedChildren/$CHILD", mapOf("nickname" to "Mari"))
        fake.seed("users/$PARENT/linkedChildren/$CHILD2", mapOf("nickname" to "Jüri"))
        manager.listenToLinkedChildren(fake.db, PARENT, {}, {}, { removed += it })
        fake.emit("users/$PARENT/linkedChildren")

        fake.emitError("users/$CHILD2/profile/data", FakeFirestore.permissionDenied())
        manager.removeLinkedChild(CHILD2)
        fake.emitError("users/$CHILD/profile/data", FakeFirestore.permissionDenied())
        manager.updateLinkedChildren { list -> list.filter { it.uid != CHILD } }
        passRetryDelay(ListenerRetry.MAX_DELAY * 10)
        assertTrue(fake.activeListenerPaths.none { it.endsWith("/profile/data") })

        fake.remove("users/$PARENT/linkedChildren/$CHILD")
        fake.remove("users/$PARENT/linkedChildren/$CHILD2")
        fake.emit("users/$PARENT/linkedChildren")
        assertEquals(listOf(CHILD), removed)
        assertEquals(listOf("users/$PARENT/linkedChildren"), fake.activeListenerPaths)
    }

    @Test
    fun `a cached snapshot between errors does not reset the count, so the cap still holds`() = runManagerTest {
        manager.listenToOwnProfile(fake.db, PARENT) {}
        val path = "users/$PARENT/profile/data"
        var wait = ListenerRetry.BASE_DELAY
        repeat(ListenerRetry.MAX_ATTEMPTS) {
            fake.emit(path, fromCache = true)
            fake.emitError(path)
            passRetryDelay(wait)
            wait = (wait * 2).coerceAtMost(ListenerRetry.MAX_DELAY)
        }
        assertEquals(ListenerRetry.MAX_ATTEMPTS, fake.removedListenerPaths.size)

        fake.emit(path, fromCache = true)
        fake.emitError(path)
        passRetryDelay(ListenerRetry.MAX_DELAY * 10)
        assertEquals(ListenerRetry.MAX_ATTEMPTS, fake.removedListenerPaths.size)
    }

    @Test
    fun `coming to the foreground gives a listener that gave up a fresh round, not one still waiting`() = runManagerTest {
        manager.listenToOwnProfile(fake.db, PARENT) {}
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        giveUp("users/$PARENT/profile/data")
        fake.emitError("users/$PARENT/dependents")
        val removedBefore = fake.removedListenerPaths.size

        manager.retryGivenUpListeners()

        assertEquals(removedBefore + 1, fake.removedListenerPaths.size)
        assertEquals("users/$PARENT/profile/data", fake.removedListenerPaths.last())
        fake.emitError("users/$PARENT/profile/data")
        passRetryDelay()
        assertEquals(listOf("users/$PARENT/profile/data", "users/$PARENT/dependents"), fake.activeListenerPaths.sorted().reversed())
        assertEquals(removedBefore + 3, fake.removedListenerPaths.size)
    }

    @Test
    fun `a server linked-children snapshot that still lists a child restarts its given-up profile listener`() = runManagerTest {
        listenToTwoChildren()
        giveUp("users/$CHILD/profile/data")
        val removedBefore = fake.removedListenerPaths.size

        fake.seed("users/$PARENT/linkedChildren/$CHILD2", mapOf("nickname" to "Jüri-Mats"))
        fake.emit("users/$PARENT/linkedChildren", fromCache = true)
        assertEquals("a cached list proves nothing", removedBefore, fake.removedListenerPaths.size)

        fake.seed("users/$PARENT/linkedChildren/$CHILD2", mapOf("nickname" to "Jüri"))
        fake.emit("users/$PARENT/linkedChildren")
        assertEquals(removedBefore + 1, fake.removedListenerPaths.size)
        assertEquals(1, fake.activeListenerPaths.count { it == "users/$CHILD/profile/data" })
    }

    @Test
    fun `a retry racing a direct registration leaves exactly one live listener`() {
        val users = mockk<CollectionReference>()
        val userDoc = mockk<DocumentReference>()
        val profileColl = mockk<CollectionReference>()
        val profileDoc = mockk<DocumentReference>()
        var live = ConcurrentHashMap.newKeySet<ListenerRegistration>()
        val listeners = ConcurrentLinkedDeque<EventListener<DocumentSnapshot>>()
        every { db.collection("users") } returns users
        every { users.document(PARENT) } returns userDoc
        every { userDoc.collection("profile") } returns profileColl
        every { profileColl.document("data") } returns profileDoc
        every { profileDoc.firestore } returns db
        every {
            profileDoc.addSnapshotListener(any<Executor>(), any<MetadataChanges>(), any<EventListener<DocumentSnapshot>>())
        } answers {
            listeners += thirdArg<EventListener<DocumentSnapshot>>()
            val set = live
            object : ListenerRegistration { override fun remove() { set.remove(this) } }.also { set += it }
        }
        val error = FakeFirestore.firestoreError("UNAVAILABLE")
        repeat(RACE_ROUNDS) { round ->
            live = ConcurrentHashMap.newKeySet()
            val raced = ProfileSyncManager(TestScope(), profileStore)
            raced.listenToOwnProfile(commonDb(db), PARENT) {}
            listeners.last.onEvent(null, error)
            val barrier = CyclicBarrier(2)
            val other = kotlin.concurrent.thread {
                barrier.await()
                raced.listenToOwnProfile(commonDb(db), PARENT) {}
            }
            barrier.await()
            raced.retryStoppedListeners()
            other.join()
            assertEquals("round $round", 1, live.size)
        }
    }

    private fun TestScope.giveUp(path: String) {
        var wait = ListenerRetry.BASE_DELAY
        repeat(ListenerRetry.MAX_ATTEMPTS) {
            fake.emitError(path)
            passRetryDelay(wait)
            wait = (wait * 2).coerceAtMost(ListenerRetry.MAX_DELAY)
        }
        fake.emitError(path)
        passRetryDelay(ListenerRetry.MAX_DELAY * 10)
    }

    @Test
    fun `a dependents error takes the confirmation back until the new registration's server snapshot`() = runManagerTest {
        fake.seed("users/$PARENT/dependents/$DEP")
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        fake.emit("users/$PARENT/dependents")
        assertEquals(PARENT, manager.dependentsConfirmedFor.value)

        fake.emitError("users/$PARENT/dependents")
        assertNull(manager.dependentsConfirmedFor.value)
        assertEquals("the list stays as it was", listOf(DEP), manager.dependents.value.map { it.id })
        assertTrue(manager.dependentsSettled.value)

        passRetryDelay()
        fake.emit("users/$PARENT/dependents", fromCache = true)
        assertNull("a cached snapshot does not confirm", manager.dependentsConfirmedFor.value)
        fake.emit("users/$PARENT/dependents")
        assertEquals(PARENT, manager.dependentsConfirmedFor.value)
    }

    @Test
    fun `dispose removes every listener registration`() = runManagerTest {
        listenToTwoChildren()
        manager.listenToLinkedParents(fake.db, PARENT, {}, {})
        manager.listenToOwnProfile(fake.db, PARENT) {}
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        val all = listOf(
            "users/$PARENT/linkedChildren", "users/$CHILD/profile/data", "users/$CHILD2/profile/data",
            "users/$PARENT/linkedParents", "users/$PARENT/profile/data", "users/$PARENT/dependents"
        )
        assertEquals(all, fake.activeListenerPaths)

        manager.dispose()

        assertTrue(fake.activeListenerPaths.isEmpty())
        assertEquals(all, fake.removedListenerPaths)
    }

    @Test
    fun `listening again replaces the previous registration`() = runManagerTest {
        repeat(2) {
            manager.listenToLinkedChildren(fake.db, PARENT, {}, {}, {})
            manager.listenToLinkedParents(fake.db, PARENT, {}, {})
            manager.listenToOwnProfile(fake.db, PARENT) {}
            manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        }

        val paths = listOf(
            "users/$PARENT/linkedChildren", "users/$PARENT/linkedParents",
            "users/$PARENT/profile/data", "users/$PARENT/dependents"
        )
        assertEquals(paths, fake.activeListenerPaths)
        assertEquals(paths, fake.removedListenerPaths)
    }

    @Test
    fun `clear empties every flow and leaves the registrations to dispose`() = runManagerTest {
        fake.seed("users/$PARENT/linkedChildren/$CHILD")
        fake.seed("users/$PARENT/linkedParents/p2")
        fake.seed("users/$PARENT/dependents/$DEP")
        manager.listenToLinkedChildren(fake.db, PARENT, {}, {}, {})
        manager.listenToLinkedParents(fake.db, PARENT, {}, {})
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        listOf("linkedChildren", "linkedParents", "dependents").forEach { fake.emit("users/$PARENT/$it") }

        manager.clear()

        assertTrue(manager.linkedChildren.value.isEmpty())
        assertTrue(manager.linkedParentsList.value.isEmpty())
        assertFalse(manager.hasLinkedParents.value)
        assertTrue(manager.dependents.value.isEmpty())
        assertNull(manager.dependentsConfirmedFor.value)
        assertTrue(fake.removedListenerPaths.isEmpty())
    }

    private fun listenToTwoChildren() {
        fake.seed("users/$PARENT/linkedChildren/$CHILD", mapOf("nickname" to "Mari"))
        fake.seed("users/$PARENT/linkedChildren/$CHILD2", mapOf("nickname" to "Jüri"))
        manager.listenToLinkedChildren(fake.db, PARENT, {}, {}, {})
        fake.emit("users/$PARENT/linkedChildren")
    }

    private fun seedDependents() {
        fake.seed("users/$PARENT/dependents/$DEP", mapOf("nickname" to "Vanaema"))
        fake.seed("users/$PARENT/dependents/dep2")
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        fake.emit("users/$PARENT/dependents")
    }

    private fun childColor(uid: String) = uid.hashCode().absoluteValue % CHILD_COLOR_COUNT
    private fun dependentColor(id: String) = id.hashCode().absoluteValue % DEPENDENT_COLOR_COUNT

    private companion object {
        const val PARENT = "parent"
        const val CHILD = "kid"
        const val CHILD2 = "kid2"
        const val DEP = "dep1"
        const val OTHER = "other"
        const val RACE_ROUNDS = 200
    }
}
