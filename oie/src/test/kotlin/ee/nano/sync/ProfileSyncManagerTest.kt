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
import ee.nano.domain.model.CHILD_PALETTE
import ee.nano.domain.model.DEPENDENT_PALETTE
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeFirestore.Op
import ee.nano.testsupport.FakeFirestore.Write
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.absoluteValue

class ProfileSyncManagerTest {

    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val db = mockk<FirebaseFirestore>()

    @Before
    fun setup() {
        stubAndroidLog()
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
            nickname = "Mari", avatar = "🦊", role = UserProfile.ROLE_PARENT,
            pairingCode = "ABCD1234", isInactive = true, pendingDeletion = true
        )

        manager.uploadProfile(fake.db, CHILD)

        assertEquals(
            listOf(Write(Op.SET, "users/$CHILD/profile/data", mapOf("nickname" to "Mari", "avatar" to "🦊", "role" to UserProfile.ROLE_PARENT), merge = true)),
            fake.writes
        )
    }

    @Test
    fun `once the remote profile has a role the upload no longer writes it`() = runManagerTest {
        every { profileStore.isSetupComplete() } returns true
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🦊", role = UserProfile.ROLE_CHILD)
        fake.seed(
            "users/$CHILD/profile/data",
            mapOf("nickname" to "Old", "role" to UserProfile.ROLE_PARENT, "pairingCode" to "ABCD1234", "isInactive" to true)
        )

        manager.uploadProfile(fake.db, CHILD)

        assertEquals(
            listOf(Write(Op.SET, "users/$CHILD/profile/data", mapOf("nickname" to "Mari", "avatar" to "🦊"), merge = true)),
            fake.writes
        )
        assertEquals(
            mapOf("nickname" to "Mari", "avatar" to "🦊", "role" to UserProfile.ROLE_PARENT, "pairingCode" to "ABCD1234", "isInactive" to true),
            fake.data("users/$CHILD/profile/data")
        )
    }

    @Test
    fun `an unreadable remote profile is uploaded without the role`() = runManagerTest {
        every { profileStore.isSetupComplete() } returns true
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🦊", role = UserProfile.ROLE_CHILD)
        fake.fail("users/$CHILD/profile/data", on = FakeFirestore.On.READ)

        manager.uploadProfile(fake.db, CHILD)

        assertEquals(mapOf("nickname" to "Mari", "avatar" to "🦊"), fake.data("users/$CHILD/profile/data"))
        verify { Log.w("ProfileSyncManager", "Profile read before upload failed: offline") }
    }

    @Test
    fun `the sign-in upload before setup leaves the role to the upload that completes setup`() = runManagerTest {
        var setupComplete = false
        var local = UserProfile()
        every { profileStore.isSetupComplete() } answers { setupComplete }
        every { profileStore.get() } answers { local }

        manager.uploadProfile(fake.db, CHILD)
        assertEquals(mapOf("nickname" to "", "avatar" to "🦊"), fake.data("users/$CHILD/profile/data"))

        local = UserProfile(nickname = "Ema", avatar = "🌷", role = UserProfile.ROLE_PARENT)
        setupComplete = true
        manager.uploadProfile(fake.db, CHILD)

        assertEquals(
            mapOf("nickname" to "Ema", "avatar" to "🌷", "role" to UserProfile.ROLE_PARENT),
            fake.data("users/$CHILD/profile/data")
        )
    }

    @Test
    fun `uploadProfile copies nickname and avatar to each linked child's linkedParents entry`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Ema", avatar = "🌷", role = UserProfile.ROLE_PARENT)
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
        every { profileStore.get() } returns UserProfile(nickname = "Ema", avatar = "🌷", role = UserProfile.ROLE_PARENT)
        fake.seed("users/$PARENT/linkedChildren/$CHILD")
        fake.seed("users/$PARENT/linkedChildren/$CHILD2")
        fake.fail("users/$CHILD/linkedParents/$PARENT")

        manager.uploadProfile(fake.db, PARENT)

        assertEquals(listOf("users/$PARENT/profile/data", "users/$CHILD2/linkedParents/$PARENT"), fake.writes.map { it.path })
        assertEquals(mapOf("nickname" to "Ema", "avatar" to "🌷"), fake.data("users/$CHILD2/linkedParents/$PARENT"))
        verify { Log.w("ProfileSyncManager", "Linked profile copy for $CHILD failed: offline") }
    }

    @Test
    fun `a failed linked-children read skips the copies after the profile upload`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Ema", avatar = "🌷", role = UserProfile.ROLE_PARENT)
        fake.fail("users/$PARENT/linkedChildren", on = FakeFirestore.On.READ)

        manager.uploadProfile(fake.db, PARENT)

        assertEquals(listOf("users/$PARENT/profile/data"), fake.writes.map { it.path })
        verify { Log.w("ProfileSyncManager", "Linked profile copy update failed: offline") }
    }

    @Test
    fun `the linked-parent copy merges and keeps the entry's pairing code`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Ema", avatar = "🌷", role = UserProfile.ROLE_PARENT)
        fake.seed("users/$PARENT/linkedChildren/$CHILD")
        fake.seed("users/$CHILD/linkedParents/$PARENT", mapOf("nickname" to "Old", "avatar" to "👤", "pairingCode" to "ABCD1234"))

        manager.uploadProfile(fake.db, PARENT)

        assertEquals(
            mapOf("nickname" to "Ema", "avatar" to "🌷", "pairingCode" to "ABCD1234"),
            fake.data("users/$CHILD/linkedParents/$PARENT")
        )
    }

    @Test
    fun `loadProfileFromFirestore reads the profile doc and defaults missing fields`() = runManagerTest {
        fake.seed("users/$CHILD/profile/data", mapOf("nickname" to "Mari", "role" to UserProfile.ROLE_PARENT))

        assertEquals(
            UserProfile(nickname = "Mari", avatar = "🦊", role = UserProfile.ROLE_PARENT),
            manager.loadProfileFromFirestore(fake.db, CHILD)
        )
    }

    @Test
    fun `loadProfileFromFirestore returns null for a missing doc or a failed read`() = runManagerTest {
        assertNull(manager.loadProfileFromFirestore(fake.db, CHILD))

        fake.seed("users/$CHILD/profile/data", mapOf("nickname" to "Mari"))
        fake.fail("users/$CHILD/profile/data")
        assertNull(manager.loadProfileFromFirestore(fake.db, CHILD))
        verify(exactly = 1) { Log.w("ProfileSyncManager", "loadProfileFromFirestore failed: offline") }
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
                LinkedChild(CHILD2, "Laps", "🦊", childColor(CHILD2), isInactive = true)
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
        verify(exactly = 1) { Log.w("ProfileSyncManager", match<String> { it.startsWith("linkedChildProfile $CHILD:") }) }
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
        verify(exactly = 1) { Log.w("ProfileSyncManager", match<String> { it.startsWith("linkedChildren:") }) }
    }

    @Test
    fun `removeLinkedChild drops the child and removes its profile listener`() = runManagerTest {
        listenToTwoChildren()

        manager.removeLinkedChild(CHILD)

        assertEquals(listOf(CHILD2), manager.linkedChildren.value.map { it.uid })
        assertEquals(listOf("users/$CHILD/profile/data"), fake.removedListenerPaths)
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
        assertEquals(listOf(LinkedParent("p2", "Vanem", "👤"), LinkedParent(PARENT, "Ema", "🌷")), manager.linkedParentsList.value)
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
        verify(exactly = 1) { Log.w("ProfileSyncManager", match<String> { it.startsWith("linkedParents:") }) }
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
        assertFalse(manager.dependentsLoaded.value)

        manager.clear()
        assertFalse(manager.linkedParentsSettled.value)
        assertFalse(manager.dependentsSettled.value)
        fake.emit("users/$CHILD/linkedParents")
        fake.emit("users/$PARENT/dependents")
        assertTrue(manager.linkedParentsSettled.value)
        assertTrue(manager.dependentsSettled.value)
    }

    @Test
    fun `a remote promotion to parent is saved and reported once`() = runManagerTest {
        var local = UserProfile(nickname = "Mari", role = UserProfile.ROLE_CHILD)
        every { profileStore.get() } answers { local }
        every { profileStore.save(any()) } answers { local = firstArg() }
        val roleChanges = mutableListOf<Boolean>()
        fake.seed("users/$CHILD/profile/data", mapOf("role" to UserProfile.ROLE_PARENT))
        manager.listenToOwnProfile(fake.db, CHILD) { roleChanges += it }

        fake.emit("users/$CHILD/profile/data")
        fake.emit("users/$CHILD/profile/data")

        verify(exactly = 1) { profileStore.save(UserProfile(nickname = "Mari", role = UserProfile.ROLE_PARENT)) }
        assertEquals(listOf(false), roleChanges)
    }

    @Test
    fun `a profile doc the server no longer has clears the stored deletion flags and keeps the role`() = runManagerTest {
        var local = UserProfile(nickname = "Mari", role = UserProfile.ROLE_PARENT, isInactive = true, pendingDeletion = true)
        every { profileStore.get() } answers { local }
        every { profileStore.save(any()) } answers { local = firstArg() }
        manager.listenToOwnProfile(fake.db, CHILD) {}

        fake.emit("users/$CHILD/profile/data")
        fake.emit("users/$CHILD/profile/data")

        verify(exactly = 1) { profileStore.save(UserProfile(nickname = "Mari", role = UserProfile.ROLE_PARENT)) }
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
        var local = UserProfile(nickname = "Mari", role = UserProfile.ROLE_PARENT)
        every { profileStore.get() } answers { local }
        every { profileStore.save(any()) } answers { local = firstArg() }
        fake.seed("users/$CHILD/profile/data", mapOf("nickname" to "Mari", "isInactive" to true))
        manager.listenToOwnProfile(fake.db, CHILD) {}

        fake.emit("users/$CHILD/profile/data")

        verify(exactly = 1) { profileStore.save(UserProfile(nickname = "Mari", role = UserProfile.ROLE_PARENT, isInactive = true)) }
    }

    @Test
    fun `an own-profile error or missing doc saves nothing`() = runManagerTest {
        var roleChanges = 0
        manager.listenToOwnProfile(fake.db, CHILD) { roleChanges++ }

        fake.emitError("users/$CHILD/profile/data")
        fake.emit("users/$CHILD/profile/data")

        verify(exactly = 0) { profileStore.save(any()) }
        assertEquals(0, roleChanges)
        verify(exactly = 1) { Log.w("ProfileSyncManager", match<String> { it.startsWith("ownProfileListener:") }) }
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
                DependentPerson("dep2", "Isik", "👤", dependentColor("dep2"))
            ),
            manager.dependents.value
        )
        assertTrue(manager.dependentsLoaded.value)
        assertEquals(listOf(PARENT to DEP, PARENT to "dep2"), added)
    }

    @Test
    fun `a dependents listener error leaves them unloaded`() = runManagerTest {
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }

        fake.emitError("users/$PARENT/dependents")

        assertTrue(manager.dependents.value.isEmpty())
        assertFalse(manager.dependentsLoaded.value)
        verify(exactly = 1) { Log.w("ProfileSyncManager", match<String> { it.startsWith("dependents:") }) }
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
    fun `updateDependent sets the dependent doc and reports a failure`() = runManagerTest {
        val errors = mutableListOf<String>()
        manager.updateDependent(fake.db, PARENT, DEP, "Vanaisa", "👴") { errors += it }
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "users/$PARENT/dependents/$DEP", mapOf("nickname" to "Vanaisa", "avatar" to "👴"))), fake.writes)

        fake.fail("users/$PARENT/dependents/$DEP")
        manager.updateDependent(fake.db, PARENT, DEP, "Vanaisa", "👴") { errors += it }
        advanceUntilIdle()

        assertEquals(listOf("Isiku muutmine ebaõnnestus: offline"), errors)
    }

    @Test
    fun `deleteDependent batch-deletes all six mark collections, then the dependent doc, then reports removal`() = runManagerTest {
        val removed = mutableListOf<String>()
        MARK_COLLECTIONS.forEach { fake.seed("marks/$PARENT/dependents/$DEP/$it/x-$it") }
        seedDependents()

        assertTrue(manager.deleteDependent(fake.db, PARENT, DEP, { error(it) }, { removed += it }))

        assertEquals(
            MARK_COLLECTIONS.map { Write(Op.DELETE, "marks/$PARENT/dependents/$DEP/$it/x-$it", batched = true) } +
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
        fake.seed("marks/$PARENT/dependents/$DEP/quickMarks/q1")
        seedDependents()
        fake.fail("users/$PARENT/dependents/$DEP")

        assertFalse(manager.deleteDependent(fake.db, PARENT, DEP, { errors += it }, { removed++ }))

        assertTrue(fake.writes.isEmpty())
        assertEquals(0, removed)
        assertEquals(listOf("Isiku kustutamine ebaõnnestus: offline"), errors)
        assertEquals(listOf(DEP, "dep2"), manager.dependents.value.map { it.id })
    }

    @Test
    fun `a dependent with more than 500 marks is deleted in chunks and a failed second chunk keeps the dependent`() = runManagerTest {
        val errors = mutableListOf<String>()
        var removed = 0
        val marks = (0 until 501).map { "marks/$PARENT/dependents/$DEP/quickMarks/q%03d".format(it) }
        marks.forEach { fake.seed(it) }
        seedDependents()
        fake.fail("users/$PARENT/dependents/$DEP")

        assertFalse(manager.deleteDependent(fake.db, PARENT, DEP, { errors += it }, { removed++ }))

        assertEquals(marks.take(500).map { Write(Op.DELETE, it, batched = true) }, fake.writes)
        assertEquals(0, removed)
        assertEquals(listOf("Isiku kustutamine ebaõnnestus: offline"), errors)
        assertEquals(listOf(DEP, "dep2"), manager.dependents.value.map { it.id })
    }

    @Test
    fun `a failed server read of the dependent's marks deletes nothing`() = runManagerTest {
        val errors = mutableListOf<String>()
        fake.seed("marks/$PARENT/dependents/$DEP/quickMarks/q1")
        seedDependents()
        fake.fail("marks/$PARENT/dependents/$DEP/medicationRecords", on = FakeFirestore.On.READ)

        assertFalse(manager.deleteDependent(fake.db, PARENT, DEP, { errors += it }, { error("removed") }))

        assertTrue(fake.writes.isEmpty())
        assertEquals(listOf("Isiku kustutamine ebaõnnestus: offline"), errors)
        assertEquals(listOf(DEP, "dep2"), manager.dependents.value.map { it.id })
    }

    @Test
    fun `a dependent delete commit that never completes times out after 30 seconds`() = runManagerTest {
        val errors = mutableListOf<String>()
        seedDependents()
        fake.hang("users/$PARENT/dependents/$DEP", on = FakeFirestore.On.WRITE)

        assertFalse(manager.deleteDependent(fake.db, PARENT, DEP, { errors += it }, { error("removed") }))

        assertEquals(DELETE_BATCH_TIMEOUT_MS, currentTime)
        assertEquals(listOf("Isiku kustutamine ebaõnnestus: Delete batch timed out"), errors)
        assertEquals(listOf(DEP, "dep2"), manager.dependents.value.map { it.id })
    }

    @Test
    fun `a cancellation during dependent deletion is rethrown, not reported`() = runManagerTest {
        seedDependents()
        fake.fail("marks/$PARENT/dependents/$DEP/quickMarks", CancellationException("left the screen"), on = FakeFirestore.On.READ)

        val thrown = runCatching {
            manager.deleteDependent(fake.db, PARENT, DEP, { error("reported: $it") }, { error("removed") })
        }.exceptionOrNull()

        assertTrue(thrown.toString(), thrown is CancellationException)
        assertEquals(listOf(DEP, "dep2"), manager.dependents.value.map { it.id })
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
        assertFalse(manager.dependentsLoaded.value)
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

    private fun childColor(uid: String) = uid.hashCode().absoluteValue % CHILD_PALETTE.size
    private fun dependentColor(id: String) = id.hashCode().absoluteValue % DEPENDENT_PALETTE.size

    private companion object {
        const val PARENT = "parent"
        const val CHILD = "kid"
        const val CHILD2 = "kid2"
        const val DEP = "dep1"
    }
}
