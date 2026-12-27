package ee.nano.sync

import android.util.Log
import ee.nano.testsupport.AppLogRule
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FirebaseFirestore as NativeFirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.DocumentSnapshot as NativeDocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration as NativeListenerRegistration
import com.google.firebase.firestore.MetadataChanges as NativeMetadataChanges
import com.google.firebase.firestore.QuerySnapshot as NativeQuerySnapshot
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.android
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.commonFirestore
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
import org.junit.Rule
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class FirestoreListenerManagerTest {

    @get:Rule
    val appLog = AppLogRule()

    private val nativeDb = mockk<NativeFirebaseFirestore>(relaxed = true)
    private val db = commonFirestore(nativeDb)
    private val registration = mockk<NativeListenerRegistration>(relaxed = true)
    private lateinit var manager: FirestoreListenerManager

    @Before
    fun setup() {
        manager = FirestoreListenerManager()
        stubAndroidLog()
    }

    @After
    fun tearDown() = unstubAndroidLog()

    private fun documentMock(): DocumentReference =
        mockk<DocumentReference>(relaxed = true).also { every { it.firestore } returns nativeDb }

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
            onSnapshot = { _, _ -> delivery.cleared++ }
        )
        return delivery
    }

    private fun seedQuickMarks(fake: FakeFirestore) {
        fake.seed("marks/u1/quickMarks/a", mapOf("emoji" to "A"))
        fake.seed("marks/u1/quickMarks/b", mapOf("emoji" to 42L))
        fake.seed("marks/u1/quickMarks/c", mapOf("emoji" to "C"))
    }

    private val strictMapper: (DocumentSnapshot) -> String? = { doc ->
        doc.android.get("emoji") as? String ?: throw IllegalArgumentException("emoji is not a String")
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
        val delivery = listenToQuickMarks(fake) { doc -> doc.android.get("emoji") as? String }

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
        val requestDoc = documentMock()
        val racer = AtomicReference<Thread?>(null)
        val racerFailure = AtomicReference<Throwable?>(null)
        every { nativeDb.collection(collection) } returns requests
        every { requests.document("child1") } returns requestDoc
        every { requestDoc.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeDocumentSnapshot>>()) } answers {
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
        verify(exactly = 1) { requestDoc.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeDocumentSnapshot>>()) }
    }

    @Test
    fun `listenToCollection for Self uses correct path`() {
        val uid = "user123"
        val marks = mockk<CollectionReference>(relaxed = true)
        val userDoc = mockk<DocumentReference>(relaxed = true)
        val collection = mockk<CollectionReference>(relaxed = true)

        every { nativeDb.collection("marks") } returns marks
        every { marks.document(uid) } returns userDoc
        every { userDoc.collection("quickMarks") } returns collection
        every { collection.firestore } returns nativeDb
        every { collection.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeQuerySnapshot>>()) } returns registration

        manager.listenToCollection(
            db = db,
            currentUid = uid,
            target = SyncTarget.Self,
            collection = "quickMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onSnapshot = { _, _ -> }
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

        every { nativeDb.collection("marks") } returns marks
        every { marks.document(childUid) } returns childDoc
        every { childDoc.collection("quickMarks") } returns collection
        every { collection.firestore } returns nativeDb
        every { collection.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeQuerySnapshot>>()) } returns registration

        manager.listenToCollection(
            db = db,
            currentUid = uid,
            target = SyncTarget.Child(childUid),
            collection = "quickMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onSnapshot = { _, _ -> }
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

        every { nativeDb.collection("marks") } returns marks
        every { marks.document(uid) } returns userDoc
        every { userDoc.collection("dependents") } returns dependents
        every { dependents.document(depId) } returns depDoc
        every { depDoc.collection("quickMarks") } returns collection
        every { collection.firestore } returns nativeDb
        every { collection.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeQuerySnapshot>>()) } returns registration

        manager.listenToCollection(
            db = db,
            currentUid = uid,
            target = SyncTarget.Dependent(depId),
            collection = "quickMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onSnapshot = { _, _ -> }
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

        every { nativeDb.collection("marks") } returns marks
        every { marks.document(uid) } returns userDoc
        every { userDoc.collection("quickMarks") } returns collection
        every { collection.firestore } returns nativeDb
        every { collection.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeQuerySnapshot>>()) } returns registration

        manager.listenToCollection(
            db = db,
            currentUid = uid,
            target = SyncTarget.Self,
            collection = "quickMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onSnapshot = { _, _ -> }
        )
        manager.listenToCollection(
            db = db,
            currentUid = uid,
            target = SyncTarget.Self,
            collection = "quickMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onSnapshot = { _, _ -> }
        )

        verify(exactly = 1) { collection.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeQuerySnapshot>>()) }
    }

    @Test
    fun `removeChildAndDependentListeners remove the matching registrations`() {
        val parentUid = "parent123"
        val childUid = "child456"
        val dependentId = "dep789"
        val childRegistration = mockk<NativeListenerRegistration>(relaxed = true)
        val dependentRegistration = mockk<NativeListenerRegistration>(relaxed = true)
        val marks = mockk<CollectionReference>(relaxed = true)
        val childDoc = mockk<DocumentReference>(relaxed = true)
        val childCollection = mockk<CollectionReference>(relaxed = true)
        val parentDoc = mockk<DocumentReference>(relaxed = true)
        val dependents = mockk<CollectionReference>(relaxed = true)
        val depDoc = mockk<DocumentReference>(relaxed = true)
        val depCollection = mockk<CollectionReference>(relaxed = true)

        every { nativeDb.collection("marks") } returns marks
        every { marks.document(childUid) } returns childDoc
        every { childDoc.collection("quickMarks") } returns childCollection
        every { childCollection.firestore } returns nativeDb
        every { childCollection.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeQuerySnapshot>>()) } returns childRegistration
        every { marks.document(parentUid) } returns parentDoc
        every { parentDoc.collection("dependents") } returns dependents
        every { dependents.document(dependentId) } returns depDoc
        every { depDoc.collection("symptomMarks") } returns depCollection
        every { depCollection.firestore } returns nativeDb
        every { depCollection.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeQuerySnapshot>>()) } returns dependentRegistration

        manager.listenToCollection(
            db = db,
            currentUid = parentUid,
            target = SyncTarget.Child(childUid),
            collection = "quickMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onSnapshot = { _, _ -> }
        )
        manager.listenToCollection(
            db = db,
            currentUid = parentUid,
            target = SyncTarget.Dependent(dependentId),
            collection = "symptomMarks",
            mapper = { null },
            onError = {},
            onUpdate = {},
            onSnapshot = { _, _ -> }
        )

        manager.removeChildListeners(childUid)
        manager.removeDependentListeners(dependentId)

        verify(exactly = 1) { childRegistration.remove() }
        verify(exactly = 1) { dependentRegistration.remove() }
    }

    @Test
    fun `role change request listener uses the child's request document and ignores duplicates`() {
        val requests = mockk<CollectionReference>(relaxed = true)
        val requestDoc = documentMock()
        every { nativeDb.collection("roleChangeRequests") } returns requests
        every { requests.document("child1") } returns requestDoc
        every { requestDoc.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeDocumentSnapshot>>()) } returns registration

        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }
        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }

        verify(exactly = 1) { requestDoc.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeDocumentSnapshot>>()) }
        verify(exactly = 0) { requests.addSnapshotListener(any<EventListener<NativeQuerySnapshot>>()) }
        verify(exactly = 0) { requests.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeQuerySnapshot>>()) }
    }

    @Test
    fun `removeRoleChangeRequestListener removes only that child's registration`() {
        val requests = mockk<CollectionReference>(relaxed = true)
        val doc1 = documentMock()
        val doc2 = documentMock()
        val reg1 = mockk<NativeListenerRegistration>(relaxed = true)
        val reg2 = mockk<NativeListenerRegistration>(relaxed = true)
        every { nativeDb.collection("roleChangeRequests") } returns requests
        every { requests.document("child1") } returns doc1
        every { requests.document("child2") } returns doc2
        every { doc1.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeDocumentSnapshot>>()) } returns reg1
        every { doc2.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeDocumentSnapshot>>()) } returns reg2

        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }
        manager.listenToRoleChangeRequest(db, "child2") { _, _ -> }
        manager.removeRoleChangeRequestListener("child1")
        manager.removeRoleChangeRequestListener("child1")

        verify(exactly = 1) { reg1.remove() }
        verify(exactly = 0) { reg2.remove() }

        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }
        verify(exactly = 2) { doc1.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeDocumentSnapshot>>()) }
    }

    @Test
    fun `resetAll removes all listeners`() {
        val requests = mockk<CollectionReference>(relaxed = true)
        val requestDoc = documentMock()
        val sharedRegistration = mockk<ListenerRegistration>(relaxed = true)
        every { nativeDb.collection("roleChangeRequests") } returns requests
        every { requests.document("child1") } returns requestDoc
        every { requestDoc.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeDocumentSnapshot>>()) } returns registration

        manager.setPairingCodeListener(sharedRegistration)
        manager.setMessagesListener(sharedRegistration)
        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }

        manager.resetAll()

        verify(exactly = 2) { sharedRegistration.remove() }
        verify(exactly = 1) { registration.remove() }

        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }
        verify(exactly = 2) { requestDoc.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeDocumentSnapshot>>()) }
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
            onSnapshot = { _, _ -> }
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
    fun `a listen error is also a failed key until the listener is registered again and delivers`() {
        val fake = FakeFirestore()
        listen(fake, SyncTarget.Self, "diaryEntries")
        listen(fake, SyncTarget.Self, "quickMarks")
        fake.emit("marks/u1/quickMarks")

        fake.emitError("marks/u1/diaryEntries", FakeFirestore.permissionDenied())

        assertEquals(setOf("self:diaryEntries"), manager.failedKeys.value)
        listen(fake, SyncTarget.Self, "diaryEntries")
        assertTrue(manager.failedKeys.value.isEmpty())
        assertEquals(setOf("self:quickMarks"), manager.settledKeys.value)
        fake.emit("marks/u1/diaryEntries")
        assertEquals(setOf("self:quickMarks", "self:diaryEntries"), manager.settledKeys.value)
        assertTrue(manager.failedKeys.value.isEmpty())

        fake.emitError("marks/u1/quickMarks", FakeFirestore.permissionDenied())
        manager.resetAll()
        assertTrue(manager.failedKeys.value.isEmpty())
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

    @Test
    fun `only a server snapshot is reported as one, after its data reached onUpdate`() {
        val fake = FakeFirestore()
        val events = mutableListOf<String>()
        manager.listenToCollection(
            db = fake.db, currentUid = "u1", target = SyncTarget.Self, collection = "quickMarks", mapper = { it.id },
            onError = {}, onUpdate = { events += "update" }, onSnapshot = { fromServer, _ -> if (fromServer) events += "server" }
        )

        fake.emit("marks/u1/quickMarks", fromCache = true)
        assertEquals(listOf("update"), events)
        fake.seed("marks/u1/quickMarks/1")
        fake.emit("marks/u1/quickMarks")
        assertEquals(listOf("update", "update", "server"), events)
    }

    @Test
    fun `a collection listen error drops the registration, stays settled, and the next listen registers again unsettled`() {
        val fake = FakeFirestore()
        val errors = mutableListOf<Throwable>()
        repeat(2) {
            manager.listenToCollection(fake.db, "u1", SyncTarget.Child("kid"), "quickMarks", { it.id }, { errors += it }, {}, { _, _ -> })
        }

        fake.emitError("marks/kid/quickMarks", FakeFirestore.permissionDenied())

        assertEquals(1, errors.size)
        assertTrue(fake.activeListenerPaths.isEmpty())
        assertTrue(fake.removedListenerPaths.isEmpty())
        assertEquals(setOf("child:kid:quickMarks"), manager.settledKeys.value)

        listen(fake, SyncTarget.Child("kid"), "quickMarks")

        assertEquals(listOf("marks/kid/quickMarks"), fake.removedListenerPaths)
        assertEquals(listOf("marks/kid/quickMarks"), fake.activeListenerPaths)
        assertTrue(manager.settledKeys.value.isEmpty())
        fake.emit("marks/kid/quickMarks")
        assertEquals(setOf("child:kid:quickMarks"), manager.settledKeys.value)
    }

    @Test
    fun `request document listen errors drop the registration before the listener sees them`() {
        val fake = FakeFirestore()
        val registeredWhenNotified = mutableListOf<List<String>>()
        val record: (DocumentSnapshot?, FirebaseFirestoreException?) -> Unit = { _, err ->
            if (err != null) registeredWhenNotified += fake.activeListenerPaths
        }
        manager.listenToRoleChangeRequest(fake.db, "child1", record)
        manager.listenToAccountDeletionRequest(fake.db, "child1", record)
        manager.listenToOwnRoleChangeRequest(fake.db, "u1", record)

        fake.emitError("roleChangeRequests/child1")
        fake.emitError("accountDeletionRequests/child1")
        fake.emitError("roleChangeRequests/u1")

        assertEquals(
            listOf(
                listOf("accountDeletionRequests/child1", "roleChangeRequests/u1"),
                listOf("roleChangeRequests/u1"),
                emptyList()
            ),
            registeredWhenNotified
        )
        manager.listenToRoleChangeRequest(fake.db, "child1", record)
        manager.listenToAccountDeletionRequest(fake.db, "child1", record)
        manager.listenToOwnRoleChangeRequest(fake.db, "u1", record)
        assertEquals(
            listOf("roleChangeRequests/child1", "accountDeletionRequests/child1", "roleChangeRequests/u1"),
            fake.activeListenerPaths
        )
    }

    @Test
    fun `an error from a replaced registration leaves its successor registered`() {
        val requests = mockk<CollectionReference>(relaxed = true)
        val requestDoc = documentMock()
        val listeners = mutableListOf<EventListener<NativeDocumentSnapshot>>()
        val regs = listOf(mockk<NativeListenerRegistration>(relaxed = true), mockk<NativeListenerRegistration>(relaxed = true))
        every { nativeDb.collection("roleChangeRequests") } returns requests
        every { requests.document("child1") } returns requestDoc
        every { requestDoc.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), capture(listeners)) } answers { regs[listeners.size - 1] }

        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }
        manager.removeRoleChangeRequestListener("child1")
        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }
        listeners[0].onEvent(null, mockk(relaxed = true))

        verify(exactly = 0) { regs[1].remove() }
        manager.listenToRoleChangeRequest(db, "child1") { _, _ -> }
        verify(exactly = 2) { requestDoc.addSnapshotListener(any<Executor>(), any<NativeMetadataChanges>(), any<EventListener<NativeDocumentSnapshot>>()) }
    }

    @Test
    fun `onError may register the stopped collection listener again`() {
        val fake = FakeFirestore()
        var relistened = false
        lateinit var register: () -> Unit
        register = {
            manager.listenToCollection(fake.db, "u1", SyncTarget.Self, "quickMarks", { it.id }, {
                if (!relistened) { relistened = true; register() }
            }, {}, { _, _ -> })
        }
        register()

        fake.emitError("marks/u1/quickMarks")

        assertEquals(listOf("marks/u1/quickMarks"), fake.activeListenerPaths)
    }

    @Test
    fun `clearing the pairing-code or messages listener removes only the current registration`() {
        val old = mockk<ListenerRegistration>(relaxed = true)
        val current = mockk<ListenerRegistration>(relaxed = true)

        manager.setPairingCodeListener(old)
        manager.setPairingCodeListener(current)
        manager.clearPairingCodeListenerIf(old)
        verify(exactly = 1) { old.remove() }
        verify(exactly = 0) { current.remove() }
        manager.clearPairingCodeListenerIf(current)
        verify(exactly = 1) { current.remove() }

        val oldMessages = mockk<ListenerRegistration>(relaxed = true)
        val messages = mockk<ListenerRegistration>(relaxed = true)
        assertFalse(manager.hasMessagesListener())
        manager.setMessagesListener(oldMessages)
        manager.setMessagesListener(messages)
        manager.clearMessagesListenerIf(oldMessages)
        assertTrue(manager.hasMessagesListener())
        verify(exactly = 0) { messages.remove() }
        manager.clearMessagesListenerIf(messages)
        assertFalse(manager.hasMessagesListener())
        verify(exactly = 1) { messages.remove() }
    }

    @Test
    fun `concurrent setters remove every replaced registration exactly once`() {
        val threads = 8
        val perThread = 200
        val removed = AtomicInteger()
        val all = Collections.synchronizedList(mutableListOf<ListenerRegistration>())
        val start = CountDownLatch(1)
        val workers = (1..threads).map {
            Thread {
                start.await()
                repeat(perThread) {
                    val reg = mockk<ListenerRegistration>()
                    every { reg.remove() } answers { removed.incrementAndGet() }
                    all += reg
                    manager.setMessagesListener(reg)
                    manager.setPairingCodeListener(reg)
                }
            }.apply { start() }
        }
        start.countDown()
        workers.forEach { it.join(10_000) }
        assertTrue("a setter thread did not finish", workers.none { it.isAlive })

        assertEquals(2 * threads * perThread - 2, removed.get())
        manager.resetAll()
        assertEquals(2 * threads * perThread, removed.get())
        assertFalse(manager.hasMessagesListener())
    }
}
