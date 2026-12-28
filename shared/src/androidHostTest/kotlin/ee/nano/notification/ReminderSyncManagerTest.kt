package ee.nano.notification

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.FakeMedicationRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        val ended = active.copy(endDate = "2026-08-09")

        assertTrue(active.isReminderCandidate("2026-08-10"))
        assertFalse(disabled.isReminderCandidate("2026-08-10"))
        assertFalse(completed.isReminderCandidate("2026-08-10"))
        assertFalse(ended.isReminderCandidate("2026-08-10"))
    }

    @Test
    fun `the reminder's room course is the subject's own when two persons share a remote id`() = runBlocking {
        val own = MedicationEntry(id = 1L, medicationId = 3L, startDate = START, remoteId = 900L)
        val childs = MedicationEntry(id = 2L, medicationId = 3L, startDate = START, remoteId = 900L, targetUid = "child")
        val medications = FakeMedicationRepository(records = listOf(MedicationRecord(id = 3L, name = "Zyrtec")), entries = listOf(childs, own))
        val remote = MedicationEntry(id = 900L, medicationId = 3L, startDate = START)

        val forChild = medications.localReminderCourse(ScopedMedicationEntryId(MedicationSubjectKind.CHILD, "child", 900L), remote)
        val forOwner = medications.localReminderCourse(ScopedMedicationEntryId(MedicationSubjectKind.OWN, "parent", 900L), remote)
        val forOther = medications.localReminderCourse(ScopedMedicationEntryId(MedicationSubjectKind.DEPENDENT, "dep", 900L), remote)

        assertEquals(2L, forChild?.id)
        assertEquals(1L, forOwner?.id)
        assertNull(forOther)
    }

    @Test
    fun `a course adopted by medication and start is found and keeps the synced alarm identity`() = runBlocking {
        val adopted = MedicationEntry(id = 5L, medicationId = 3L, startDate = START, remoteId = 77L, targetUid = "child", reminderTime = "07:30")
        val medications = FakeMedicationRepository(records = listOf(MedicationRecord(id = 3L, name = "Zyrtec")), entries = listOf(adopted))
        val key = ScopedMedicationEntryId(MedicationSubjectKind.CHILD, "child", 900L)

        val found = medications.localReminderCourse(key, MedicationEntry(id = 900L, medicationId = 3L, startDate = START))
        val otherStart = medications.localReminderCourse(key, MedicationEntry(id = 900L, medicationId = 3L, startDate = "2026-08-02"))

        assertEquals(adopted.copy(remoteId = 900L), found)
        assertNull(otherStart)
    }

    @Test
    fun `the medication and start fallback is for synced alarms only, needs both and re-keys to the remote id`() = runBlocking {
        val adopted = MedicationEntry(id = 5L, medicationId = 3L, startDate = START, remoteId = 77L)
        val medications = FakeMedicationRepository(records = listOf(MedicationRecord(id = 3L, name = "Zyrtec")), entries = listOf(adopted))

        assertEquals(adopted.copy(remoteId = 900L), medications.findCourseByMatch(ReminderCourseRef(1L, 900L, 3L, START), null))
        assertNull("a local alarm whose course is gone borrows no other course", medications.findCourseByMatch(ReminderCourseRef(906L, null, 3L, START), null))
        assertNull(medications.findCourseByMatch(ReminderCourseRef(1L, 900L, -1L, START), null))
        assertNull(medications.findCourseByMatch(ReminderCourseRef(1L, 900L, 3L, null), null))
        assertNull(medications.findCourseByMatch(ReminderCourseRef(1L, 900L, 3L, START), "child"))
    }

    @Test
    fun `a custom medication adopted by name is resolved to its room id before the medication and start match`() = runBlocking {
        val localMixed = MedicationRecord(id = 42L, name = "Mixed", isCustom = true, targetUid = "child")
        val adopted = MedicationEntry(id = 5L, medicationId = 42L, startDate = START, remoteId = 77L, targetUid = "child")
        val medications = FakeMedicationRepository(records = listOf(localMixed), entries = listOf(adopted))
        val synced = MedicationRecord(id = 5000L, name = "Mixed", isCustom = true)
        val key = ScopedMedicationEntryId(MedicationSubjectKind.CHILD, "child", 900L)

        val bySync = medications.localReminderCourse(key, MedicationEntry(id = 900L, medicationId = 5000L, startDate = START), synced)
        val byAlarm = medications.findCourseByMatch(
            ReminderCourseRef(900L, 900L, 5000L, START, medicationName = "Mixed", isCustom = true),
            "child"
        )

        assertEquals(adopted.copy(remoteId = 900L), bySync)
        assertEquals(adopted.copy(remoteId = 900L), byAlarm)
        assertNull(
            "without the synced name the raw id resolves nothing",
            medications.findCourseByMatch(ReminderCourseRef(900L, 900L, 5000L, START, isCustom = true), "child")
        )
    }

    @Test
    fun `without the synced record a custom medication stored under its synced id is still matched`() = runBlocking {
        val childsCustom = MedicationRecord(id = 5000L, name = "Mixed", isCustom = true, targetUid = "child")
        val adopted = MedicationEntry(id = 5L, medicationId = 5000L, startDate = START, remoteId = 77L, targetUid = "child")
        val medications = FakeMedicationRepository(records = listOf(childsCustom), entries = listOf(adopted))
        val remote = MedicationEntry(id = 900L, medicationId = 5000L, startDate = START)

        val forChild = medications.localReminderCourse(ScopedMedicationEntryId(MedicationSubjectKind.CHILD, "child", 900L), remote)
        val forOwner = medications.localReminderCourse(ScopedMedicationEntryId(MedicationSubjectKind.OWN, "parent", 900L), remote)

        assertEquals(adopted.copy(remoteId = 900L), forChild)
        assertNull(forOwner)
    }

    @Test
    fun `an unrelated medication sharing the raw id is skipped`() = runBlocking {
        val othersCustom = MedicationRecord(id = 5000L, name = "Other", isCustom = true, targetUid = "dep")
        val othersCourse = MedicationEntry(id = 6L, medicationId = 5000L, startDate = START, remoteId = 78L, targetUid = "child")
        val medications = FakeMedicationRepository(records = listOf(othersCustom), entries = listOf(othersCourse))
        val ref = ReminderCourseRef(900L, 900L, 5000L, START, medicationName = "Mixed", isCustom = true)

        assertNull(medications.findCourseByMatch(ref, "child"))
        assertNull(
            medications.localReminderCourse(
                ScopedMedicationEntryId(MedicationSubjectKind.CHILD, "child", 900L),
                MedicationEntry(id = 900L, medicationId = 5000L, startDate = START),
                MedicationRecord(id = 5000L, name = "Mixed", isCustom = true)
            )
        )
    }

    private companion object {
        const val START = "2026-08-01"
    }
}
