package ee.nano.sync

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountDeletionDocumentsTest {

    private val docs = AccountDeletionDocuments()

    @Test
    fun `own and dependent mark documents are recorded per person, nothing else`() {
        docs.deleting(
            listOf(
                "marks/u1/symptomMarks/1",
                "marks/u1/dependents/dep/medicationEntries/2",
                "users/u1/messages/3",
                "users/u1/dependents/dep",
                "roleChangeRequests/u1",
                "marks/u1/quickMarks/not-a-number",
            )
        )

        assertTrue(docs.has("u1", "symptomMarks", 1L))
        assertTrue(docs.has("dep", "medicationEntries", 2L))
        assertFalse("another person's document under the same id", docs.has("dep", "symptomMarks", 1L))
        assertFalse("another collection", docs.has("u1", "quickMarks", 1L))
        assertFalse("not a mark", docs.has("u1", "messages", 3L))
        assertFalse(docs.has("u1", "medicationEntries", 2L))
    }

    @Test
    fun `a document under a non-numeric id is recorded under its canonical id too, once its batch is`() {
        val docPath = "marks/u1/medicationEntries/legacy"
        val ref = mockk<DocumentReference> { every { path } returns docPath }
        val doc = mockk<DocumentSnapshot> {
            every { id } returns "legacy"
            every { getLong("id") } returns 42L
            every { reference } returns ref
        }
        docs.read(doc)
        assertFalse("read, not yet deleted", docs.has("u1", "medicationEntries", 42L))

        docs.deleting(listOf(docPath))

        assertTrue(docs.has("u1", "medicationEntries", 42L))
    }

    @Test
    fun `a batch's mark documents are grouped by person and collection, a non-numeric id under its canonical one`() {
        val ref = mockk<DocumentReference> { every { path } returns "marks/u1/medicationEntries/legacy" }
        docs.read(mockk { every { id } returns "legacy"; every { getLong("id") } returns 42L; every { reference } returns ref })

        val marks = docs.marksOf(
            listOf(
                "marks/u1/symptomMarks/1", "marks/u1/symptomMarks/2", "marks/u1/medicationEntries/legacy",
                "marks/u1/dependents/dep/symptomMarks/1", "marks/u1/quickMarks/no-canonical", "users/u1/messages/3",
            )
        )

        assertEquals(
            mapOf(("u1" to "symptomMarks") to setOf(1L, 2L), ("u1" to "medicationEntries") to setOf(42L), ("dep" to "symptomMarks") to setOf(1L)),
            marks
        )
    }

    @Test
    fun `nothing is recorded before a deletion`() {
        assertFalse(docs.has("u1", "symptomMarks", 1L))
    }
}
