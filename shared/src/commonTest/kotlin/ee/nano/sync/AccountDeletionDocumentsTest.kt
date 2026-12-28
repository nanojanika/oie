package ee.nano.sync

import kotlin.test.Test
import kotlin.test.assertEquals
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
                "marks/u1/diaryEntries/not-a-number",
            )
        )

        assertTrue(docs.has("u1", "symptomMarks", 1L))
        assertTrue(docs.has("dep", "medicationEntries", 2L))
        assertFalse(docs.has("dep", "symptomMarks", 1L), "another person's document under the same id")
        assertFalse(docs.has("u1", "diaryEntries", 1L), "another collection")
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
    fun `a batch's mark documents are grouped by person and collection - a non-numeric id under its canonical one`() {
        docs.read("marks/u1/medicationEntries/legacy") { 42L }

        val marks = docs.marksOf(
            listOf(
                "marks/u1/symptomMarks/1", "marks/u1/symptomMarks/2", "marks/u1/medicationEntries/legacy",
                "marks/u1/dependents/dep/symptomMarks/1", "marks/u1/diaryEntries/no-canonical", "users/u1/messages/3",
            )
        )

        assertEquals(
            mapOf(("u1" to "symptomMarks") to setOf(1L, 2L), ("u1" to "medicationEntries") to setOf(42L), ("dep" to "symptomMarks") to setOf(1L)),
            marks
        )
    }

    @Test
    fun `a document sent again is forgotten for its person only`() {
        docs.deleting(
            listOf(
                "marks/u1/symptomMarks/1", "marks/u1/dependents/dep/symptomMarks/1", "marks/u1/diaryEntries/1",
                "marks/u1/medicationTakenLogs/9", "marks/u1/dependents/dep/medicationTakenLogs/9",
            )
        )

        docs.sent("u1", "symptomMarks", 1L)
        docs.sent("u1", "medicationTakenLogs", 9L)

        assertFalse(docs.has("u1", "symptomMarks", 1L))
        assertTrue(docs.has("dep", "symptomMarks", 1L), "another person's document under the same id")
        assertTrue(docs.has("u1", "diaryEntries", 1L), "another collection")
        assertFalse(docs.has("u1", "medicationTakenLogs", 9L))
        assertTrue(docs.has("dep", "medicationTakenLogs", 9L), "a dependent's fact under the same id")

        docs.deleting(listOf("marks/u1/symptomMarks/1"))
        assertTrue(docs.has("u1", "symptomMarks", 1L), "a later deletion records it again")
    }

    @Test
    fun `a written-back document is forgotten under its path and its canonical id`() {
        docs.read("marks/u1/medicationEntries/legacy") { 42L }
        docs.deleting(listOf("marks/u1/medicationEntries/legacy", "marks/u1/symptomMarks/5", "marks/u1/symptomMarks/6"))

        docs.forget(listOf("marks/u1/medicationEntries/legacy", "marks/u1/symptomMarks/5", "users/u1/messages/3"))

        assertFalse(docs.has("u1", "medicationEntries", 42L))
        assertFalse(docs.has("u1", "symptomMarks", 5L))
        assertTrue(docs.has("u1", "symptomMarks", 6L))
    }

    @Test
    fun `nothing is recorded before a deletion`() {
        assertFalse(docs.has("u1", "symptomMarks", 1L))
    }
}
