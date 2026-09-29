package ee.nano.sync

import android.util.Log
import ee.nano.testsupport.AppLogRule
import com.google.firebase.firestore.*
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import io.mockk.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class FirestoreListenerManagerTest {

    @get:org.junit.Rule
    val appLog = AppLogRule()

    private val db = mockk<FirebaseFirestore>(relaxed = true)
    private val registration = mockk<ListenerRegistration>(relaxed = true)
    private lateinit var manager: FirestoreListenerManager

    @Before
    fun setup() {
        manager = FirestoreListenerManager()
        stubAndroidLog()
    }

    @After
    fun tearDown() = unstubAndroidLog()

    private class Delivery {
        val updates = mutableListOf<List<String>>()
        val errors = mutableListOf<Throwable>()
        var cleared = 0
    }

    private fun listenToQuickMarks(fake: FakeFirestore, mapper: (DocumentSnapshot) -> String?): Delivery {
        val delivery = Delivery()
        manager.listenToCollection(
            db = fake.db,
            currentUid = "u1",
            target = SyncTarget.Self,
            collection = "quickMarks",
            mapper = mapper,
            onError = { delivery.errors += it },
            onUpdate = { delivery.updates += it },
            onClearError = { delivery.cleared++ }
        )
        return delivery
    }

    private fun seedQuickMarks(fake: FakeFirestore) {
        fake.seed("marks/u1/quickMarks/a", mapOf("emoji" to "A"))
        fake.seed("marks/u1/quickMarks/b", mapOf("emoji" to 42L))
        fake.seed("marks/u1/quickMarks/c", mapOf("emoji" to "C"))
    }

    private val strictMapper: (DocumentSnapshot) -> String? = { doc ->
        doc.get("emoji") as? String ?: throw IllegalArgumentException("emoji is not a String")
    }

    @Test
    fun `a throwing mapper skips only that document and the rest still reaches onUpdate`() {
        val fake = FakeFirestore()
        seedQuickMarks(fake)
        val delivery = listenToQuickMarks(fake, strictMapper)

        fake.emit("marks/u1/quickMarks")

        assertEquals(listOf(listOf("A", "C")), delivery.updates)
        assertEquals(1, delivery.cleared)
        assertTrue(delivery.errors.isEmpty())
        assertEquals(1, appLog.lines.count { it.tag == "FirestoreListenerManager" && "self:quickMarks/b" in it.message && it.error is IllegalArgumentException })
    }

    @Test
    fun `a mapper returning null skips the document without logging`() {
        val fake = FakeFirestore()
        seedQuickMarks(fake)
        val delivery = listenToQuickMarks(fake) { doc -> doc.get("emoji") as? String }

        fake.emit("marks/u1/quickMarks")

        assertEquals(listOf(listOf("A", "C")), delivery.updates)
        assertEquals(0, appLog.lines.count { it.priority == Log.WARN })
        assertEquals(1, delivery.cleared)
    }

    @Test
    fun `when every document is malformed onUpdate receives an empty list`() {
        val fake = FakeFirestore()
        seedQuickMarks(fake)
        val delivery = listenToQuickMarks(fake) { throw IllegalStateException("broken") }

        fake.emit("marks/u1/quickMarks")

        assertEquals(listOf(emptyList<String>()), delivery.updates)
        assertEquals(1, delivery.cleared)
        assertEquals(3, appLog.lines.count { it.tag == "FirestoreListenerManager" && it.error != null })
    }

    @Test
    fun `a listen error still reaches onError and not onUpdate`() {
        val fake = FakeFirestore()
        seedQuickMarks(fake)
        val delivery = listenToQuickMarks(fake, strictMapper)

        fake.emitError("marks/u1/quickMarks")

        assertEquals(1, delivery.errors.size)
        assertTrue(delivery.updates.isEmpty())
        assertEquals(0, delivery.cleared)
    }

    @Test
    fun `double registration of role change and account deletion listeners adds one listener each`() {
        val fake = FakeFirestore()

        repeat(2) {
            manager.listenToRoleChangeRequest(fake.db, "child1") { _, _ -> }
            manager.listenToAccountDeletionRequest(fake.db, "child1") { _, _ -> }
        }

        assertEquals(
            listOf("roleChangeRequests/child1", "accountDeletionRequests/child1"),
            fake.activeListenerPaths
        )

        manager.removeRoleChangeRequestListener("child1")
        manager.removeAccountDeletionListener("child1")
        assertTrue(fake.activeListenerPaths.isEmpty())

        manager.listenToRoleChangeRequest(fake.db, "child1") { _, _ -> }
        manager.listenToAccountDeletionRequest(fake.db, "child1") { _, _ -> }
        assertEquals(
            listOf("roleChangeRequests/child1", "accountDeletionRequests/child1"),
            fake.activeListenerPaths
        )
    }

    @Test
    fun `the own role change request listener registers once, apart from a parent's child listeners, until reset`() {
        val fake = FakeFirestore()

        repeat(2) { manager.listenToOwnRoleChangeRequest(fake.db, "u1") { _, _ -> } }
        manager.listenToRoleChangeRequest(fake.db, "child1") { _, _ -> }
        assertEquals(listOf("roleChangeRequests/u1", "roleChangeRequests/child1"), fake.activeListenerPaths)

        manager.removeRoleChangeRequestListener("u1")
        assertEquals(listOf("roleChangeRequests/u1", "roleChangeRequests/child1"), fake.activeListenerPaths)
        manager.removeOwnRoleChangeRequestListener("u1")
        assertEquals(listOf("roleChangeRequests/child1"), fake.activeListenerPaths)

        manager.listenToOwnRoleChangeRequest(fake.db, "u1") { _, _ -> }
        manager.resetAll()
        assertTrue(fake.activeListenerPaths.isEmpty())
        manager.listenToOwnRoleChangeRequest(fake.db, "u1") { _, _ -> }
        assertEquals(listOf("roleChangeRequests/u1"), fake.activeListenerPaths)
    }

    @Test
    fun `a registration racing an in-flight one for the same child does not add a second listener`() {
        assertRacingRegistrationAddsOneListener("roleChangeRequests") { manager.listenToRoleChangeRequest(db, "child1") { _, _ -> } }
        assertRacingRegistrationAddsOneListener("accountDeletionRequests") { manager.listenToAccountDeletionRequest(db, "child1") { _, _ -> } }
    }

    private fun assertRacingRegistrationAddsOneListener(collection: String, listen: () -> Unit) {
        val requests = mockk<CollectionReference>(relaxed = true)
        val requestDoc = mockk<DocumentReference>(relaxed = true)
        val racer = AtomicReference<Thread?>(null)
        val racerFailure = AtomicReference<Throwable?>(null)
        every { db.collection(collection) } returns requests
        every { requests.document("child1") } returns requestDoc
        every { requestDoc.addSnapshotListener(any<EventListener<DocumentSnapshot>>()) } answers {
            if (racer.get() == null) {
                val t = Thread { try { listen() } catch (e: Throwable) { racerFailure.set(e) } }
                racer.set(t)
                t.start()
                val deadline = System.currentTimeMillis() + 5_000
                while (t.state != Thread.State.BLOCKED && t.state != Thread.State.TERMINATED &&
                    System.currentTimeMillis() < deadline
                ) Thread.sleep(1)
            }
            registration
        }

        listen()
        val t = racer.get()
        assertNotNull("the first registration never reached addSnapshotListener", t)
        t!!.join(5_000)

        assertFalse("racer thread still running", t.isAlive)
        assertNull(racerFailure.get())
        verify(exactly = 1) { requestDoc.addSnapshotListener(any<EventListener<DocumentSnapshot>>()) }
    }

    @Test
    fun `listenToCollection for Self uses correct path`() {
        val uid = "user123"
        val marks = mockk<CollectionReference>(relaxed = true)
        val userDoc = mockk<DocumentReference>(relaxed = true)
        val collection = mockk<CollectionReference>(relaxed = true)

        every { db.collection("marks") } returns marks
        every { marks.document(uid) } returns userDoc
        every { userDoc.collection("quickMarks") } returns collection
        every { collection.addSnapshotListener(any()) } returns registration

        manager.listenToCollection(
            db = db,
            currentUid = uid,
            target = SyncTarget.Self,
            collection = "quickMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onClearError = {}
        )

        verify { userDoc.collection("quickMarks") }
    }

    @Test
    fun `listenToCollection for Child uses correct path`() {
        val uid = "parent123"
        val childUid = "child456"
        val marks = mockk<CollectionReference>(relaxed = true)
        val childDoc = mockk<DocumentReference>(relaxed = true)
        val collection = mockk<CollectionReference>(relaxed = true)

        every { db.collection("marks") } returns marks
        every { marks.document(childUid) } returns childDoc
        every { childDoc.collection("quickMarks") } returns collection
        every { collection.addSnapshotListener(any()) } returns registration

        manager.listenToCollection(
            db = db,
            currentUid = uid,
            target = SyncTarget.Child(childUid),
            collection = "quickMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onClearError = {}
        )

        verify { marks.document(childUid) }
        verify { childDoc.collection("quickMarks") }
    }

    @Test
    fun `listenToCollection for Dependent uses correct nested path`() {
        val uid = "parent123"
        val depId = "dep789"
        val marks = mockk<CollectionReference>(relaxed = true)
        val userDoc = mockk<DocumentReference>(relaxed = true)
        val dependents = mockk<CollectionReference>(relaxed = true)
        val depDoc = mockk<DocumentReference>(relaxed = true)
        val collection = mockk<CollectionReference>(relaxed = true)

        every { db.collection("marks") } returns marks
        every { marks.document(uid) } returns userDoc
        every { userDoc.collection("dependents") } returns dependents
        every { dependents.document(depId) } returns depDoc
        every { depDoc.collection("quickMarks") } returns collection
        every { collection.addSnapshotListener(any()) } returns registration

        manager.listenToCollection(
            db = db,
            currentUid = uid,
            target = SyncTarget.Dependent(depId),
            collection = "quickMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onClearError = {}
        )

        verify { userDoc.collection("dependents") }
        verify { depDoc.collection("quickMarks") }
    }

    @Test
    fun `duplicate collection listeners are ignored`() {
        val uid = "user123"
        val marks = mockk<CollectionReference>(relaxed = true)
        val userDoc = mockk<DocumentReference>(relaxed = true)
        val collection = mockk<CollectionReference>(relaxed = true)

        every { db.collection("marks") } returns marks
        every { marks.document(uid) } returns userDoc
        every { userDoc.collection("quickMarks") } returns collection
        every { collection.addSnapshotListener(any()) } returns registration

        manager.listenToCollection(
            db = db,
            currentUid = uid,
            target = SyncTarget.Self,
            collection = "quickMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onClearError = {}
        )
        manager.listenToCollection(
            db = db,
            currentUid = uid,
            target = SyncTarget.Self,
            collection = "quickMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onClearError = {}
        )

        verify(exactly = 1) { collection.addSnapshotListener(any()) }
    }

    @Test
    fun `removeChildAndDependentListeners remove the matching registrations`() {
        val parentUid = "parent123"
        val childUid = "child456"
        val dependentId = "dep789"
        val childRegistration = mockk<ListenerRegistration>(relaxed = true)
        val dependentRegistration = mockk<ListenerRegistration>(relaxed = true)
        val marks = mockk<CollectionReference>(relaxed = true)
        val childDoc = mockk<DocumentReference>(relaxed = true)
        val childCollection = mockk<CollectionReference>(relaxed = true)
        val parentDoc = mockk<DocumentReference>(relaxed = true)
        val dependents = mockk<CollectionReference>(relaxed = true)
        val depDoc = mockk<DocumentReference>(relaxed = true)
        val depCollection = mockk<CollectionReference>(relaxed = true)

        every { db.collection("marks") } returns marks
        every { marks.document(childUid) } returns childDoc
        every { childDoc.collection("quickMarks") } returns childCollection
        every { childCollection.addSnapshotListener(any()) } returns childRegistration
        every { marks.document(parentUid) } returns parentDoc
        every { parentDoc.collection("dependents") } returns dependents
        every { dependents.document(dependentId) } returns depDoc
        every { depDoc.collection("symptomMarks") } returns depCollection
        every { depCollection.addSnapshotListener(any()) } returns dependentRegistration

        manager.listenToCollection(
            db = db,
            currentUid = parentUid,
            target = SyncTarget.Child(childUid),
            collection = "quickMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onClearError = {}
        )
        manager.listenToCollection(
            db = db,
            currentUid = parentUid,
            target = SyncTarget.Dependent(dependentId),
            collection = "symptomMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onClearError = {}
        )

        manager.removeChildListeners(childUid)
        manager.removeDependentListeners(dependentId)

        verify(exactly = 1) { childRegistration.remove() }
        verify(exactly = 1) { dependentRegistration.remove() }
    }

    @Test
    fun `role change request listener uses the child's request document and ignores duplicates`() {
        val requests = mockk<CollectionReference>(relaxed = true)
        val requestDoc = mockk<DocumentReference>(relaxed = true)
        every { db.collection("roleChangeRequests") } returns requests
        every { requests.document("child1") } returns requestDoc
        every { requestDoc.addSnapshotListener(any<EventListener<DocumentSnapshot>>()) } returns registration

        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }
        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }

        verify(exactly = 1) { requestDoc.addSnapshotListener(any<EventListener<DocumentSnapshot>>()) }
        verify(exactly = 0) { requests.addSnapshotListener(any<EventListener<QuerySnapshot>>()) }
    }

    @Test
    fun `removeRoleChangeRequestListener removes only that child's registration`() {
        val requests = mockk<CollectionReference>(relaxed = true)
        val doc1 = mockk<DocumentReference>(relaxed = true)
        val doc2 = mockk<DocumentReference>(relaxed = true)
        val reg1 = mockk<ListenerRegistration>(relaxed = true)
        val reg2 = mockk<ListenerRegistration>(relaxed = true)
        every { db.collection("roleChangeRequests") } returns requests
        every { requests.document("child1") } returns doc1
        every { requests.document("child2") } returns doc2
        every { doc1.addSnapshotListener(any<EventListener<DocumentSnapshot>>()) } returns reg1
        every { doc2.addSnapshotListener(any<EventListener<DocumentSnapshot>>()) } returns reg2

        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }
        manager.listenToRoleChangeRequest(db, "child2") { _, _ -> }
        manager.removeRoleChangeRequestListener("child1")
        manager.removeRoleChangeRequestListener("child1")

        verify(exactly = 1) { reg1.remove() }
        verify(exactly = 0) { reg2.remove() }

        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }
        verify(exactly = 2) { doc1.addSnapshotListener(any<EventListener<DocumentSnapshot>>()) }
    }

    @Test
    fun `resetAll removes all listeners`() {
        val requests = mockk<CollectionReference>(relaxed = true)
        val requestDoc = mockk<DocumentReference>(relaxed = true)
        every { db.collection("roleChangeRequests") } returns requests
        every { requests.document("child1") } returns requestDoc
        every { requestDoc.addSnapshotListener(any<EventListener<DocumentSnapshot>>()) } returns registration

        manager.setPairingCodeListener(registration)
        manager.setMessagesListener(registration)
        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }

        manager.resetAll()

        verify(exactly = 3) { registration.remove() }

        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }
        verify(exactly = 2) { requestDoc.addSnapshotListener(any<EventListener<DocumentSnapshot>>()) }
    }

    private fun listen(fake: FakeFirestore, target: SyncTarget, collection: String, onUpdate: (List<String>) -> Unit = {}) =
        manager.listenToCollection(
            db = fake.db,
            currentUid = "u1",
            target = target,
            collection = collection,
            mapper = { it.id },
            onError = {},
            onUpdate = onUpdate,
            onClearError = {}
        )

    @Test
    fun `a collection listener settles on its first snapshot, after its data reached onUpdate`() {
        val fake = FakeFirestore()
        fake.seed("marks/kid/quickMarks/a")
        var settledWhenUpdated: Boolean? = null
        listen(fake, SyncTarget.Child("kid"), "quickMarks") {
            settledWhenUpdated = "child:kid:quickMarks" in manager.settledKeys.value
        }
        assertTrue(manager.settledKeys.value.isEmpty())

        fake.emit("marks/kid/quickMarks", fromCache = true)

        assertEquals(false, settledWhenUpdated)
        assertEquals(setOf("child:kid:quickMarks"), manager.settledKeys.value)
    }

    @Test
    fun `a listen error settles the listener too, so a denied collection never blocks the export`() {
        val fake = FakeFirestore()
        listen(fake, SyncTarget.Self, "diaryEntries")

        fake.emitError("marks/u1/diaryEntries", FakeFirestore.permissionDenied())

        assertEquals(setOf("self:diaryEntries"), manager.settledKeys.value)
    }

    @Test
    fun `removing a person's listeners forgets only their settled keys, and reset forgets all`() {
        val fake = FakeFirestore()
        listen(fake, SyncTarget.Self, "quickMarks")
        listen(fake, SyncTarget.Child("kid"), "quickMarks")
        listen(fake, SyncTarget.Dependent("d1"), "quickMarks")
        fake.emit("marks/u1/quickMarks")
        fake.emit("marks/kid/quickMarks")
        fake.emit("marks/u1/dependents/d1/quickMarks")
        assertEquals(setOf("self:quickMarks", "child:kid:quickMarks", "dependent:d1:quickMarks"), manager.settledKeys.value)

        manager.removeChildListeners("kid")
        assertEquals(setOf("self:quickMarks", "dependent:d1:quickMarks"), manager.settledKeys.value)
        manager.removeDependentListeners("d1")
        assertEquals(setOf("self:quickMarks"), manager.settledKeys.value)
        manager.removeOwnRemoteDataListeners()
        assertTrue(manager.settledKeys.value.isEmpty())

        listen(fake, SyncTarget.Child("kid"), "quickMarks")
        assertTrue(manager.settledKeys.value.isEmpty())
        fake.emit("marks/kid/quickMarks")
        assertEquals(setOf("child:kid:quickMarks"), manager.settledKeys.value)
        manager.resetAll()
        assertTrue(manager.settledKeys.value.isEmpty())
    }
}
