package ee.nano.testsupport

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import ee.nano.sync.isPermissionDenied
import ee.nano.testsupport.FakeFirestore.On
import ee.nano.testsupport.FakeFirestore.Op
import ee.nano.testsupport.FakeFirestore.Write
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeFirestoreTest {

    private val fake = FakeFirestore()

    private val db = fake.nativeDb

    @Test
    fun `writes are recorded with path, payload and merge flag and change the stored document`() {
        val doc = db.collection("users").document("u").collection("profile").document("data")

        doc.set(mapOf("a" to 1, "b" to 2))
        doc.set(mapOf("b" to 3), SetOptions.merge())
        doc.update("c", 4)
        doc.update(mapOf("d" to 5))

        val path = "users/u/profile/data"
        assertEquals(
            listOf(
                Write(Op.SET, path, mapOf("a" to 1, "b" to 2)),
                Write(Op.SET, path, mapOf("b" to 3), merge = true),
                Write(Op.UPDATE, path, mapOf("c" to 4)),
                Write(Op.UPDATE, path, mapOf("d" to 5))
            ),
            fake.writes
        )
        assertEquals(mapOf("a" to 1, "b" to 3, "c" to 4, "d" to 5), fake.data(path))

        doc.delete()
        assertNull(fake.data(path))
        assertEquals(Write(Op.DELETE, path), fake.writes.last())
    }

    @Test
    fun `payloads are copied, so a caller mutating its map changes nothing recorded or stored`() {
        val nested = mutableListOf("x")
        val payload = mutableMapOf<String, Any?>("list" to nested)
        db.collection("c").document("d").set(payload)

        payload["extra"] = 1
        nested += "y"

        assertEquals(mapOf("list" to listOf("x")), fake.writes.single().data)
        assertEquals(mapOf("list" to listOf("x")), fake.data("c/d"))
    }

    @Test
    fun `update of a missing document fails with NOT_FOUND and records nothing`() {
        val task = db.collection("users").document("u").update("x", 1)

        assertEquals(FirebaseFirestoreException.Code.NOT_FOUND, (task.exception as FirebaseFirestoreException).code)
        assertTrue(fake.writes.isEmpty())
    }

    @Test
    fun `reads return seeded documents and a collection's direct children sorted by id`() {
        fake.seed("users/u/linkedChildren/b")
        fake.seed("users/u/linkedChildren/a", mapOf("nickname" to "A", "isInactive" to true))
        fake.seed("users/u/linkedChildren/a/deeper/x")

        val doc = db.collection("users").document("u").collection("linkedChildren").document("a").get().result
        val coll = db.collection("users").document("u").collection("linkedChildren").get(Source.SERVER).result

        assertTrue(doc.exists())
        assertEquals("A", doc.getString("nickname"))
        assertEquals(true, doc.getBoolean("isInactive"))
        assertEquals(listOf("a", "b"), coll.documents.map { it.id })
        assertEquals("users/u/linkedChildren/b", coll.documents[1].reference.path)
        assertFalse(db.collection("users").document("none").get().result.exists())
    }

    @Test
    fun `a batch is recorded on commit only and a failing path fails it atomically`() {
        fake.seed("users/u/profile/data")
        fake.fail("roleChangeRequests/u")
        val batch = db.batch()
        batch.update(db.collection("users").document("u").collection("profile").document("data"), "role", "parent")
        batch.delete(db.collection("roleChangeRequests").document("u"))
        assertTrue(fake.writes.isEmpty())

        val failed = batch.commit()

        assertFalse(failed.isSuccessful)
        assertTrue(fake.writes.isEmpty())
        assertEquals(emptyMap<String, Any?>(), fake.data("users/u/profile/data"))

        val ok = db.batch()
        ok.set(db.collection("users").document("p").collection("messages").document(), mapOf("type" to "t"))
        ok.commit()
        assertEquals(listOf(Write(Op.SET, "users/p/messages/auto-1", mapOf("type" to "t"), batched = true)), fake.writes)
    }

    @Test
    fun `a batch above 500 writes fails and a committed batch cannot be reused`() {
        val big = db.batch()
        repeat(501) { big.delete(db.collection("c").document("d$it")) }
        val small = db.batch()
        small.delete(db.collection("c").document("d"))
        small.commit()

        val tooBig = big.commit()

        assertEquals(FirebaseFirestoreException.Code.INVALID_ARGUMENT, (tooBig.exception as FirebaseFirestoreException).code)
        assertEquals(listOf(Write(Op.DELETE, "c/d", batched = true)), fake.writes)
        assertTrue(runCatching { small.delete(db.collection("c").document("e")) }.exceptionOrNull() is IllegalStateException)
        assertTrue(runCatching { small.commit() }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `injected failures reach reads and writes and permissionDenied is a rules rejection`() {
        val denied = FakeFirestore.permissionDenied()
        fake.fail("marks/u/symptomMarks/1", denied)
        fake.fail("users/u/messages")
        val doc = db.collection("marks").document("u").collection("symptomMarks").document("1")

        val write: Task<Void> = doc.set(mapOf("x" to 1))

        assertTrue(write.exception!!.isPermissionDenied())
        assertFalse(doc.get().isSuccessful)
        assertFalse(db.collection("users").document("u").collection("messages").get().isSuccessful)
        assertFalse(RuntimeException("offline").isPermissionDenied())
    }

    @Test
    fun `a failure can target reads, writes, one kind of write or every document of a collection`() {
        fake.seed("a/1")
        fake.seed("a/2")
        fake.fail("a/1", on = On.READ)
        fake.fail("a/2", on = On.UPDATE)
        val one = db.collection("a").document("1")
        val two = db.collection("a").document("2")

        assertFalse(one.get().isSuccessful)
        assertTrue(one.update("x", 1).isSuccessful)
        assertTrue(two.get().isSuccessful)
        assertFalse(two.update("x", 1).isSuccessful)
        assertTrue(two.set(mapOf("y" to 2)).isSuccessful)

        fake.fail("a/1", on = On.WRITE)
        assertTrue(one.get().isSuccessful)
        assertFalse(one.delete().isSuccessful)

        fake.fail("b/*")
        assertFalse(db.collection("b").document().set(mapOf("z" to 1)).isSuccessful)
        assertTrue(db.collection("b").document("x").collection("c").document("y").set(mapOf("z" to 1)).isSuccessful)
    }

    @Test
    fun `a hung path never completes its reads, writes or batch`() {
        fake.hang("a/1")
        val doc = db.collection("a").document("1")
        val batch = db.batch()
        batch.set(doc, mapOf("x" to 1))

        listOf(doc.get(), doc.set(mapOf("x" to 1)), batch.commit()).forEach { assertFalse(it.isComplete) }
        assertTrue(fake.writes.isEmpty())
    }

    @Test
    fun `listeners get emitted state and errors until removed`() {
        val docEvents = mutableListOf<DocumentSnapshot?>()
        val collEvents = mutableListOf<QuerySnapshot?>()
        var errors = 0
        fake.seed("users/u/profile/data", mapOf("role" to "child"))
        val docReg = db.collection("users").document("u").collection("profile").document("data")
            .addSnapshotListener { snap, err -> if (err != null) errors++ else docEvents += snap }
        db.collection("users").document("u").collection("dependents")
            .addSnapshotListener { snap, err -> if (err != null) errors++ else collEvents += snap }

        fake.emit("users/u/profile/data")
        fake.emit("users/u/dependents")
        fake.emitError("users/u/dependents")
        docReg.remove()

        assertEquals("child", docEvents.single()!!.getString("role"))
        assertTrue(collEvents.single()!!.documents.isEmpty())
        assertEquals(1, errors)
        assertEquals(listOf("users/u/dependents"), fake.activeListenerPaths)
        assertEquals(listOf("users/u/profile/data"), fake.removedListenerPaths)
    }

    @Test
    fun `a listener removed during an emit gets no event from it`() {
        val coll = db.collection("users").document("u").collection("dependents")
        var second: ListenerRegistration? = null
        var secondEvents = 0
        coll.addSnapshotListener { _, _ -> second?.remove() }
        second = coll.addSnapshotListener { _, _ -> secondEvents++ }

        fake.emit("users/u/dependents")

        assertEquals(0, secondEvents)
    }

    @Test
    fun `an emitted snapshot says whether it came from the cache`() {
        val docCache = mutableListOf<Boolean>()
        val collCache = mutableListOf<Boolean>()
        db.collection("users").document("u").collection("profile").document("data")
            .addSnapshotListener { snap, _ -> docCache += snap!!.metadata.isFromCache }
        db.collection("users").document("u").collection("dependents")
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, _ -> collCache += snap!!.metadata.isFromCache }

        fake.emit("users/u/profile/data", fromCache = true)
        fake.emit("users/u/profile/data")
        fake.emit("users/u/dependents", fromCache = true)
        fake.emit("users/u/dependents")

        assertEquals(listOf(true, false), docCache)
        assertEquals(listOf(true, false), collCache)
    }

    @Test
    fun `a query snapshot's document changes compare it with the listener's last one`() {
        val coll = db.collection("users").document("u").collection("dependents")
        val events = mutableListOf<List<Pair<DocumentChange.Type, String>>>()
        coll.addSnapshotListener(MetadataChanges.INCLUDE) { snap, _ ->
            events += snap!!.documentChanges.map { it.type to it.document.id }
        }
        fake.seed("users/u/dependents/a")
        fake.seed("users/u/dependents/b")

        fake.emit("users/u/dependents", fromCache = true)
        fake.emit("users/u/dependents")
        fake.seed("users/u/dependents/a", mapOf("nickname" to "Mari"))
        fake.remove("users/u/dependents/b")
        fake.seed("users/u/dependents/c")
        fake.emit("users/u/dependents")

        assertEquals(
            listOf(
                listOf(DocumentChange.Type.ADDED to "a", DocumentChange.Type.ADDED to "b"),
                emptyList(),
                listOf(DocumentChange.Type.MODIFIED to "a", DocumentChange.Type.REMOVED to "b", DocumentChange.Type.ADDED to "c")
            ),
            events
        )
    }

    @Test
    fun `a query listener without metadata changes gets no event that changes no document`() {
        val coll = db.collection("users").document("u").collection("dependents")
        val plain = mutableListOf<Int>()
        val withMetadata = mutableListOf<Int>()
        coll.addSnapshotListener { snap, _ -> plain += snap!!.size() }
        coll.addSnapshotListener(MetadataChanges.EXCLUDE) { snap, _ -> plain += snap!!.size() }
        coll.addSnapshotListener(MetadataChanges.INCLUDE) { snap, _ -> withMetadata += snap!!.size() }

        fake.emit("users/u/dependents", fromCache = true)
        fake.emit("users/u/dependents")
        fake.seed("users/u/dependents/a")
        fake.emit("users/u/dependents")

        assertEquals(listOf(0, 0, 1, 1), plain)
        assertEquals(listOf(0, 0, 1), withMetadata)
    }
}
