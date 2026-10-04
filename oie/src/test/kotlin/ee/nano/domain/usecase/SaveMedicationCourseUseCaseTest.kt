package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationReminderScheduler.Call
import ee.nano.testsupport.FakeMedicationRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveMedicationCourseUseCaseTest {

    private val cetirizine = MedicationRecord(id = 3L, name = "Tsetirisiin")
    private val reminders = FakeMedicationReminderScheduler()
    private val events = mutableListOf<String>()
    private var personNameReads = 0

    private fun save(
        medications: FakeMedicationRepository,
        requested: MedicationEntry,
        record: MedicationRecord? = null,
        targetUid: String? = null,
    ) = runBlocking {
        SaveMedicationCourseUseCase(medications, reminders)(
            requested,
            record,
            targetUid,
            personName = { personNameReads++; "Mari" },
            onUpdated = { events += "updated ${it.id}" },
            onInserted = { events += "inserted ${it.id}" },
        )
    }

    @Test
    fun `a new course gets a minted id, is reported as inserted and plans no reminder when reminders are off`() {
        val medications = FakeMedicationRepository(records = listOf(cetirizine))

        save(medications, MedicationEntry(medicationId = 3L, startDate = DAY))

        val stored = medications.entries.single()
        assertNotEquals(0L, stored.id)
        assertEquals(listOf("inserted ${stored.id}"), events)
        assertTrue(reminders.calls.isEmpty())
        assertEquals(0, personNameReads)
    }

    @Test
    fun `a new course with reminders on is scheduled after the insert with the record's name and the person's name`() {
        val custom = MedicationRecord(id = 4L, name = "Oma tilgad", isCustom = true)
        val medications = FakeMedicationRepository(records = listOf(custom))

        save(medications, MedicationEntry(medicationId = 4L, startDate = DAY, reminderEnabled = true))

        val stored = medications.entries.single()
        assertEquals(listOf(Call.Schedule(stored, "Oma tilgad", "Mari", isCustom = true)), reminders.calls)
        assertEquals(1, personNameReads)
    }

    @Test
    fun `a course matching a stored one by medication, start date and person updates it and keeps its remote id`() {
        val stored = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, reminderEnabled = true, remoteId = 900L, notes = "old")
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(stored))

        save(medications, MedicationEntry(medicationId = 3L, startDate = DAY, notes = "new", reminderEnabled = false))

        val updated = medications.entries.single()
        assertEquals(9L to 900L, updated.id to updated.remoteId)
        assertEquals("new", updated.notes)
        assertEquals(listOf("updated 9"), events)
        assertEquals("the old alarm is dropped and none is planned", listOf<Call>(Call.CancelEntry(stored)), reminders.calls)
    }

    @Test
    fun `an update of a course whose reminder was off cancels nothing and plans the new reminder`() {
        val stored = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY)
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(stored))

        save(medications, MedicationEntry(medicationId = 3L, startDate = DAY, reminderEnabled = true))

        assertEquals(listOf(Call.Schedule(medications.entries.single(), "Tsetirisiin", "Mari", isCustom = false)), reminders.calls)
    }

    @Test
    fun `a picked record known only remotely is adopted for the person before the course is saved`() {
        val remoteCustom = MedicationRecord(id = 50L, name = "Lapse siirup", isCustom = true, targetUid = "child")
        val medications = FakeMedicationRepository()

        save(medications, MedicationEntry(medicationId = 50L, startDate = DAY, targetUid = "child", reminderEnabled = true), record = remoteCustom, targetUid = "child")

        val adopted = medications.records.single()
        assertEquals("Lapse siirup" to "child", adopted.name to adopted.targetUid)
        val course = medications.entries.single()
        assertEquals(adopted.id, course.medicationId)
        assertEquals("child", course.targetUid)
        assertEquals(listOf(Call.Schedule(course, "Lapse siirup", "Mari", isCustom = true)), reminders.calls)
    }

    @Test
    fun `a picked record already in room is used as it is`() {
        val medications = FakeMedicationRepository(records = listOf(cetirizine))

        save(medications, MedicationEntry(medicationId = 3L, startDate = DAY), record = cetirizine)

        assertEquals(listOf(cetirizine), medications.records)
        assertEquals(3L, medications.entries.single().medicationId)
    }

    @Test
    fun `the reminder looks the record up among the target person's records`() {
        val childsOwn = MedicationRecord(id = 6L, name = "Lapse oma", isCustom = true, targetUid = "child")
        val medications = FakeMedicationRepository(records = listOf(childsOwn))

        save(medications, MedicationEntry(medicationId = 6L, startDate = DAY, reminderEnabled = true), targetUid = null)

        assertEquals("the owner's view has no such record", "", (reminders.calls.single() as Call.Schedule).medicationName)
    }

    private companion object {
        const val DAY = "2026-05-04"
    }
}
