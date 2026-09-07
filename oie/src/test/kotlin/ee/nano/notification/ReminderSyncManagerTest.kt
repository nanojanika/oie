package ee.nano.notification

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderSyncManagerTest {

    @Test
    fun `taken identities remain scoped across self child and managed person`() {
        val cache = DateScopedTakenCache("2026-08-14")
        val self = ScopedMedicationEntryId(MedicationSubjectKind.OWN, "self", 7)
        val child = ScopedMedicationEntryId(MedicationSubjectKind.CHILD, "child", 7)
        val managed = ScopedMedicationEntryId(MedicationSubjectKind.DEPENDENT, "managed", 7)

        val change = cache.update("2026-08-14", setOf(self, child, managed))

        assertEquals(setOf(self, child, managed), change.newlyMarked)
        assertTrue(change.newlyUnmarked.isEmpty())
        assertTrue(cache.contains(self))
        assertTrue(cache.contains(child))
        assertTrue(cache.contains(managed))
    }

    @Test
    fun `rollover forgets yesterday without treating history as unmarked`() {
        val cache = DateScopedTakenCache("2026-08-14")
        val yesterday = ScopedMedicationEntryId(MedicationSubjectKind.CHILD, "child", 11)
        val today = ScopedMedicationEntryId(MedicationSubjectKind.DEPENDENT, "managed", 12)
        cache.update("2026-08-14", setOf(yesterday))

        val change = cache.update("2026-08-15", setOf(today))

        assertTrue(change.dayChanged)
        assertEquals(setOf(today), change.newlyMarked)
        assertTrue(change.newlyUnmarked.isEmpty())
        assertFalse(cache.contains(yesterday))
    }

    @Test
    fun `same-day duplicate collapses and unmark is reported once`() {
        val cache = DateScopedTakenCache("2026-08-14")
        val id = ScopedMedicationEntryId(MedicationSubjectKind.CHILD, "child", 23)
        cache.update("2026-08-14", setOf(id, id))

        val unchanged = cache.update("2026-08-14", setOf(id))
        assertTrue(unchanged.newlyMarked.isEmpty())
        assertTrue(unchanged.newlyUnmarked.isEmpty())

        val unmarked = cache.update("2026-08-14", emptySet())
        assertEquals(setOf(id), unmarked.newlyUnmarked)
    }

    @Test
    fun `child-created remote entry receives child alarm scope on parent device`() {
        val childCreated = MedicationEntry(
            id = 44,
            medicationId = 1,
            startDate = "2026-08-01",
            targetUid = null
        )

        assertEquals("child-uid", childCreated.withReminderTarget("child-uid").targetUid)
        assertEquals(null, childCreated.withReminderTarget(null).targetUid)
    }

    @Test
    fun `same textual subject remains isolated by namespace kind`() {
        val cache = DateScopedTakenCache("2026-08-14")
        val child = ScopedMedicationEntryId(MedicationSubjectKind.CHILD, "same-id", 7)
        val dependent = ScopedMedicationEntryId(MedicationSubjectKind.DEPENDENT, "same-id", 7)

        val change = cache.update("2026-08-14", setOf(child, dependent))

        assertEquals(setOf(child, dependent), change.newlyMarked)
    }

    @Test
    fun `invalid medication reminders are not considered eligible for scheduling`() {
        val active = MedicationEntry(
            id = 100,
            medicationId = 1,
            startDate = "2026-08-01",
            reminderEnabled = true,
            status = MedicationStatus.ACTIVE
        )
        val disabled = active.copy(reminderEnabled = false)
        val completed = active.copy(status = MedicationStatus.COMPLETED)

        assertTrue(active.isReminderCandidate())
        assertFalse(disabled.isReminderCandidate())
        assertFalse(completed.isReminderCandidate())
    }
}
