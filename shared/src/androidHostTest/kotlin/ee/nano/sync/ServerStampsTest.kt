package ee.nano.sync

import ee.nano.domain.model.ServerCopy
import ee.nano.domain.sync.SyncedCollection
import ee.nano.testsupport.FakeFirestore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class ServerStampsTest {

    private val fake = FakeFirestore()

    @Test
    fun `the stamp comes from the server, 0 without one and null without a document`() = runTest {
        fake.seed("marks/me/symptomMarks/9", mapOf("updatedAt" to 2_000L))
        fake.seed("marks/me/symptomMarks/8", mapOf("notes" to "tuul"))

        assertEquals(2_000L, readServerUpdatedAt(fake.db.marksRoot("me", "me", isDependent = false), SyncedCollection.SYMPTOM_MARKS, 9L))
        assertEquals(0L, readServerUpdatedAt(fake.db.marksRoot("me", "me", isDependent = false), SyncedCollection.SYMPTOM_MARKS, 8L))
        assertNull(readServerUpdatedAt(fake.db.marksRoot("me", "me", isDependent = false), SyncedCollection.SYMPTOM_MARKS, 7L))
        fake.verifyServerRead("marks/me/symptomMarks/9")
    }

    @Test
    fun `a dependent's record is read under the parent, a child's under the child`() = runTest {
        fake.seed("marks/me/dependents/dep1/medicationTakenLogs/5", mapOf("updatedAt" to 3L))
        fake.seed("marks/kid/diaryEntries/6", mapOf("updatedAt" to 4L))

        assertEquals(3L, readServerUpdatedAt(fake.db.marksRoot("me", "dep1", isDependent = true), SyncedCollection.MEDICATION_TAKEN_LOGS, 5L))
        assertEquals(4L, readServerUpdatedAt(fake.db.marksRoot("me", "kid", isDependent = false), SyncedCollection.DIARY_ENTRIES, 6L))
    }

    @Test
    fun `every collection names the subcollection its writer uses`() {
        assertEquals(
            listOf("symptomMarks", "diaryEntries", "medicationRecords", "medicationEntries", "medicationTakenLogs"),
            SyncedCollection.entries.map { it.firestoreName }
        )
    }

    @Test
    fun `the server copy is read by the mappers, unreadable with its stamp, null without a document`() = runTest {
        fake.seed("marks/me/symptomMarks/9", mapOf("date" to "2026-06-15", "notes" to "tuul", "updatedAt" to 2_000L))
        fake.seed("marks/me/symptomMarks/8", mapOf("notes" to "tuul", "updatedAt" to 3_000L))
        fake.seed(
            "marks/me/diaryEntries/6",
            mapOf(
                "date" to "2026-06-15",
                "notes" to "kevad",
                "updatedAt" to 4_000L,
                "symptoms" to listOf(mapOf("symptomId" to 900L, "nameEt" to "Oma", "isCustom" to true))
            )
        )
        fake.seed("marks/me/medicationTakenLogs/5", mapOf("medicationEntryId" to 77L, "date" to "2026-06-15", "takenAt" to 1_500L, "updatedAt" to 5_000L))
        val root = fake.db.marksRoot("me", "me", isDependent = false)

        val mark = readServerCopy(root, SyncedCollection.SYMPTOM_MARKS, 9L) as ServerCopy.Symptom
        assertEquals("tuul" to 2_000L, mark.mark.notes to mark.updatedAt)
        assertEquals(ServerCopy.Unreadable(3_000L), readServerCopy(root, SyncedCollection.SYMPTOM_MARKS, 8L))
        assertNull(readServerCopy(root, SyncedCollection.SYMPTOM_MARKS, 7L))
        val diary = readServerCopy(root, SyncedCollection.DIARY_ENTRIES, 6L) as ServerCopy.Diary
        assertEquals(listOf(900L), diary.details.symptomRecords.map { it.id })
        assertEquals(4_000L, diary.updatedAt)
        val taken = readServerCopy(root, SyncedCollection.MEDICATION_TAKEN_LOGS, 5L) as ServerCopy.Taken
        assertEquals(Triple(77L, 1_500L, 5_000L), Triple(taken.log.medicationEntryId, taken.log.takenAt, taken.updatedAt))
        fake.verifyServerRead("marks/me/diaryEntries/6")
    }

    @Test
    fun `day marks, records and courses map to their copies, and a document missing a field or a fact its time reads as unreadable`() = runTest {
        fake.seed("marks/me/symptomMarks/1", mapOf("date" to "2026-06-15", "notes" to "uus", "updatedAt" to 10L))
        fake.seed("marks/me/medicationRecords/2", mapOf("name" to "Oma", "updatedAt" to 20L))
        fake.seed("marks/me/medicationEntries/3", mapOf("medicationId" to 2L, "startDate" to "2026-06-15", "updatedAt" to 30L))
        fake.seed("marks/me/medicationEntries/4", mapOf("medicationId" to 2L, "updatedAt" to 40L))
        fake.seed("marks/me/medicationTakenLogs/5", mapOf("medicationEntryId" to 3L, "date" to "2026-06-15", "updatedAt" to 50L))
        val root = fake.db.marksRoot("me", "me", isDependent = false)

        assertEquals("uus", (readServerCopy(root, SyncedCollection.SYMPTOM_MARKS, 1L) as ServerCopy.Symptom).mark.notes)
        assertEquals("Oma", (readServerCopy(root, SyncedCollection.MEDICATION_RECORDS, 2L) as ServerCopy.Record).record.name)
        assertEquals(30L, (readServerCopy(root, SyncedCollection.MEDICATION_ENTRIES, 3L) as ServerCopy.Course).updatedAt)
        assertEquals(ServerCopy.Unreadable(40L), readServerCopy(root, SyncedCollection.MEDICATION_ENTRIES, 4L))
        assertEquals("a fact without its time", ServerCopy.Unreadable(50L), readServerCopy(root, SyncedCollection.MEDICATION_TAKEN_LOGS, 5L))
    }

    @Test
    fun `a taken fact whose takenAt is null reads as unreadable, as pollen requires a value`() = runTest {
        fake.seed("marks/me/medicationTakenLogs/5", mapOf("medicationEntryId" to 3L, "date" to "2026-06-15", "takenAt" to null, "updatedAt" to 50L))
        val root = fake.db.marksRoot("me", "me", isDependent = false)

        assertEquals(ServerCopy.Unreadable(50L), readServerCopy(root, SyncedCollection.MEDICATION_TAKEN_LOGS, 5L))
        fake.seed("marks/me/medicationTakenLogs/6", mapOf("medicationEntryId" to 3L, "date" to "2026-06-15", "takenAt" to "eile", "updatedAt" to 60L))
        assertEquals("a takenAt that is no time", ServerCopy.Unreadable(60L), readServerCopy(root, SyncedCollection.MEDICATION_TAKEN_LOGS, 6L))
    }

    @Test
    fun `an unreadable server throws`() = runTest {
        fake.fail("marks/me/symptomMarks/1")
        try {
            readServerUpdatedAt(fake.db.marksRoot("me", "me", isDependent = false), SyncedCollection.SYMPTOM_MARKS, 1L)
            fail("expected the read to throw")
        } catch (e: RuntimeException) {
            assertEquals("offline", e.message)
        }
    }
}
