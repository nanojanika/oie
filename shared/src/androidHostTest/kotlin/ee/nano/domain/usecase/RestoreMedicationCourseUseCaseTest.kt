package ee.nano.domain.usecase

import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.RemovedMedicationCourse
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationReminderScheduler.Call
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.medicationEntriesDeleted
import ee.nano.testsupport.medicationEntriesUploaded
import ee.nano.testsupport.remoteCleanupFlusher
import ee.nano.testsupport.remoteWriteRouter
import ee.nano.testsupport.takenLogsUploaded
import ee.nano.testsupport.targetsOf
import ee.nano.testsupport.virtualTimeAppScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RestoreMedicationCourseUseCaseTest {

    private val cetirizine = MedicationRecord(id = 3L, name = "Tsetirisiin")
    private val reminders = FakeMedicationReminderScheduler()
    private val profiles = FakeUserProfileRepository()
    private val sync = FakeSyncRoles().apply {
        currentUid.value = "me"
        dependents.value = listOf(DependentPerson(id = DEP, nickname = "Vanaisa", avatar = "👴", colorIndex = 0))
    }
    private val cleanups = FakePendingCleanupRepository()
    private val router = remoteWriteRouter(
        sync,
        profiles,
        remoteDeletes = remoteCleanupFlusher(sync, profiles, pendingCleanups = cleanups, scope = virtualTimeAppScope()).remoteDeletes
    )

    private val course = MedicationEntry(
        id = 9L,
        medicationId = 3L,
        startDate = "2026-06-01",
        endDate = "2026-06-20",
        createdAt = 111L,
        reminderEnabled = true,
        reminderType = ReminderType.DAYS,
        reminderTime = "08:00"
    )
    private val logs = listOf(
        MedicationTakenLog(id = 1L, medicationEntryId = 9L, date = "2026-06-02", takenAt = 1_000L, takenByUid = "me"),
        MedicationTakenLog(id = 2L, medicationEntryId = 9L, date = "2026-06-03", takenAt = 2_000L, takenByUid = "mom"),
    )

    private fun medications(entry: MedicationEntry = course, takenLogs: List<MedicationTakenLog> = logs) =
        FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(entry), takenLogs = takenLogs)

    private fun delete(medications: IMedicationRepository, entry: MedicationEntry = course, targetUid: String? = null) = runBlocking {
        DeleteMedicationCourseUseCase(medications, reminders, router).deleteRestorably(entry, targetUid)
    }

    private fun restore(medications: IMedicationRepository, removed: RemovedMedicationCourse) = runBlocking {
        RestoreMedicationCourseUseCase(medications, reminders, router)(removed) { "Mari" }
    }

    @Test
    fun `a deleted course keeps a copy of itself and of every taken dose`() {
        val medications = medications()

        val removed = requireNotNull(delete(medications))

        assertTrue(medications.entries.isEmpty())
        assertTrue(medications.takenLogs.isEmpty())
        assertEquals(course.id, removed.course.id)
        assertEquals(listOf("2026-06-02", "2026-06-03"), removed.takenLogs.map { it.date })
    }

    @Test
    fun `a restored course comes back with its id, creation time and taken doses, locally and remotely`() {
        val medications = medications()
        val removed = requireNotNull(delete(medications))
        sync.calls.clear()
        reminders.calls.clear()

        assertTrue(restore(medications, removed))

        val restored = medications.entries.single()
        assertEquals(9L to 111L, restored.id to restored.createdAt)
        assertEquals(listOf("2026-06-02", "2026-06-03"), medications.takenLogs.map { it.date })
        assertTrue(medications.takenLogs.all { it.medicationEntryId == 9L })
        assertEquals(listOf(9L), sync.medicationEntriesUploaded.map { it.id })
        val facts = sync.takenLogsUploaded
        assertEquals(listOf(medicationTakenFactId(9L, "2026-06-02"), medicationTakenFactId(9L, "2026-06-03")), facts.map { it.id })
        assertEquals(listOf("me" to 1_000L, "mom" to 2_000L), facts.map { it.takenByUid to it.takenAt })
        assertEquals(listOf(Call.Schedule(restored, "Tsetirisiin", "Mari", isCustom = false)), reminders.calls)
    }

    @Test
    fun `a restore while signed out drops the delete's tombstone, so the course is not deleted later`() {
        sync.currentUid.value = null
        val medications = medications()
        val removed = requireNotNull(delete(medications))
        assertEquals(1, cleanups.cleanups.size)

        assertTrue(restore(medications, removed))

        assertTrue("the queued delete is forgotten: ${cleanups.cleanups}", cleanups.cleanups.isEmpty())
        assertTrue(sync.medicationEntriesDeleted.isEmpty())
        assertEquals(1, medications.entries.size)
    }

    @Test
    fun `a synced course is restored under its remote id for its person`() {
        val synced = course.copy(remoteId = 900L, targetUid = DEP)
        val medications = medications(synced, logs.map { it.copy(medicationEntryId = synced.id) })
        val removed = requireNotNull(delete(medications, synced, DEP))
        assertEquals(listOf(900L), sync.medicationEntriesDeleted)
        sync.calls.clear()

        assertTrue(restore(medications, removed))

        assertEquals(DEP, medications.entries.single().targetUid)
        assertEquals(listOf(DEP), sync.targetsOf("uploadMedicationEntry"))
        assertEquals(listOf(900L), sync.medicationEntriesUploaded.map { it.remoteId })
        assertEquals(listOf(medicationTakenFactId(900L, "2026-06-02"), medicationTakenFactId(900L, "2026-06-03")), sync.takenLogsUploaded.map { it.id })
        assertEquals(listOf(DEP, DEP), sync.targetsOf("uploadMedicationTakenLog"))
    }

    @Test
    fun `a course whose id came back meanwhile is not restored over it`() {
        val medications = medications()
        val removed = requireNotNull(delete(medications))
        runBlocking { medications.insertMedicationEntryWithFreshId(course.copy(endDate = "2026-07-01")) }
        sync.calls.clear()

        assertFalse(restore(medications, removed))

        assertEquals("2026-07-01", medications.entries.single().endDate)
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a course whose medication was deleted meanwhile is not restored`() {
        val medications = medications()
        val removed = requireNotNull(delete(medications))
        runBlocking { medications.deleteMedication(cetirizine) }
        sync.calls.clear()

        assertFalse(restore(medications, removed))

        assertTrue(medications.entries.isEmpty())
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a course with no local row is deleted with nothing to restore`() {
        val medications = FakeMedicationRepository(records = listOf(cetirizine))

        assertNull(delete(medications))
    }

    private companion object {
        const val DEP = "dep-1"
    }
}
