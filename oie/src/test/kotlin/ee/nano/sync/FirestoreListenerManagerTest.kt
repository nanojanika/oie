package ee.nano.sync

import com.google.firebase.firestore.*
import io.mockk.*
import org.junit.Before
import org.junit.Test

class FirestoreListenerManagerTest {

    private val db = mockk<FirebaseFirestore>(relaxed = true)
    private val registration = mockk<ListenerRegistration>(relaxed = true)
    private lateinit var manager: FirestoreListenerManager

    @Before
    fun setup() {
        manager = FirestoreListenerManager()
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
}
