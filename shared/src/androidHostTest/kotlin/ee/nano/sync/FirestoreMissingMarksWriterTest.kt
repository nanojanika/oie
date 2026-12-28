package ee.nano.sync

import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Transaction
import ee.nano.testsupport.FakeFirebaseProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class FirestoreMissingMarksWriterTest {

    private val db = mockk<FirebaseFirestore>()
    private val tx = mockk<Transaction>()
    private val existing = mutableMapOf<String, Boolean>()
    private val set = mutableListOf<String>()
    private val setData = mutableMapOf<String, Any?>()
    private val refs = mutableMapOf<String, DocumentReference>()

    private fun ref(path: String): DocumentReference = refs.getOrPut(path) {
        mockk {
            every { this@mockk.path } returns path
            every { id } returns path.substringAfterLast('/')
            every { collection(any()) } answers { coll("$path/${firstArg<String>()}") }
        }
    }

    private fun coll(path: String): CollectionReference = mockk { every { document(any()) } answers { ref("$path/${firstArg<String>()}") } }

    private fun writer(): FirestoreMissingMarksWriter {
        every { db.collection(any()) } answers { coll(firstArg()) }
        every { db.document(any()) } answers { ref(firstArg()) }
        every { tx.get(any()) } answers {
            val path = firstArg<DocumentReference>().path
            mockk<DocumentSnapshot> {
                every { exists() } returns (path in existing)
                every { get(any<String>(), any<DocumentSnapshot.ServerTimestampBehavior>()) } answers {
                    if (firstArg<String>() == ProfileSyncManager.DELETING) existing[path] else null
                }
            }
        }
        every { tx.set(any(), any()) } answers {
            set += firstArg<DocumentReference>().path
            setData[firstArg<DocumentReference>().path] = secondArg()
            tx
        }
        val body = slot<Transaction.Function<Any?>>()
        every { db.runTransaction(capture(body)) } answers { Tasks.forResult(body.captured.apply(tx)) }
        return FirestoreMissingMarksWriter(FakeFirebaseProvider.online(mockk(relaxed = true), db))
    }

    @Test
    fun `only the missing marks of the account and of a listed dependent are created`() = runTest {
        existing["users/u/profile/data"] = false
        existing["users/u/dependents/listed"] = false
        existing["users/u/dependents/deleting"] = true
        existing["marks/u/symptomMarks/1"] = false
        val docs = listOf(
            "marks/u/symptomMarks/1", "marks/u/symptomMarks/2",
            "marks/u/dependents/listed/symptomMarks/3", "marks/u/dependents/gone/symptomMarks/4", "marks/u/dependents/deleting/symptomMarks/5",
        ).associateWith { mapOf<String, Any?>("i" to it, "at" to KeptTimestamp(1L, 2)) }

        val outcome = writer().createMissing("u", docs)

        assertEquals(listOf("marks/u/symptomMarks/2", "marks/u/dependents/listed/symptomMarks/3"), set)
        assertEquals(WriteBackOutcome(2, setOf("marks/u/dependents/gone/symptomMarks/4", "marks/u/dependents/deleting/symptomMarks/5")), outcome)
        assertEquals("the SDK's own values", mapOf("i" to "marks/u/symptomMarks/2", "at" to Timestamp(1L, 2)), setData["marks/u/symptomMarks/2"])
    }

    @Test
    fun `nothing is created once the account's profile is gone`() = runTest {
        val outcome = writer().createMissing("u", mapOf("marks/u/symptomMarks/2" to emptyMap()))

        assertEquals(WriteBackOutcome(0, accountGone = true), outcome)
        assertEquals(emptyList<String>(), set)
    }
}
