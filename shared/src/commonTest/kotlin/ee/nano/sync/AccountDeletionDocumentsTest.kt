package ee.nano.sync

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountDeletionDocumentsTest {

    private val docs = AccountDeletionDocuments()

    @Test
    fun `own and dependent mark documents are recorded per person - nothing else`() {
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
        assertFalse(docs.has("dep", "symptomMarks", 1L), "another person's document under the same id")
        assertFalse(docs.has("u1", "quickMarks", 1L), "another collection")
        assertFalse(docs.has("u1", "messages", 3L), "not a mark")
        assertFalse(docs.has("u1", "medicationEntries", 2L))
    }

    @Test
    fun `a document under a non-numeric id is recorded under its canonical id too - once its batch is`() {
        val docPath = "marks/u1/medicationEntries/legacy"
        docs.read(docPath) { 42L }
        assertFalse(docs.has("u1", "medicationEntries", 42L), "read, not yet deleted")

        docs.deleting(listOf(docPath))

        assertTrue(docs.has("u1", "medicationEntries", 42L))
    }

    @Test
    fun `a numeric id needs no canonical read`() {
        docs.read("marks/u1/medicationEntries/7") { error("a numeric id reads no `id` field") }
        docs.deleting(listOf("marks/u1/medicationEntries/7"))

        assertTrue(docs.has("u1", "medicationEntries", 7L))
    }

    @Test
    fun `nothing is recorded before a deletion`() {
        assertFalse(docs.has("u1", "symptomMarks", 1L))
    }
}
