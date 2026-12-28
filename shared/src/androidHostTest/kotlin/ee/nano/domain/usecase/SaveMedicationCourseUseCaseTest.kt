package ee.nano.domain.usecase

import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationCourseProblem
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationReminderScheduler.Call
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.remoteWriteRouter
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

    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val router = remoteWriteRouter(sync, FakeUserProfileRepository())
    private val clock = TestClock("2026-06-15T08:00:00Z")
    private var uploadsSeen = 0

    private fun noteUploads() {
        sync.calls.drop(uploadsSeen).forEach { call ->
            val entry = call.args[1] as MedicationEntry
            events += "uploaded ${entry.id} to ${call.args[0]}"
        }
        uploadsSeen = sync.calls.size
    }

    private fun recording(medications: FakeMedicationRepository) = object : IMedicationRepository by medications {
        override suspend fun insertMedicationEntryWithFreshId(entry: MedicationEntry): MedicationEntry =
            medications.insertMedicationEntryWithFreshId(entry).also {
                noteUploads()
                events += "insert ${it.id}"
            }
    }

    private val recordingReminders = object : IMedicationReminderScheduler by reminders {
        override fun scheduleReminder(entry: MedicationEntry, medicationName: String, personName: String?, isCustom: Boolean) {
            noteUploads()
            events += "schedule ${entry.id}"
            reminders.scheduleReminder(entry, medicationName, personName, isCustom)
        }

        override fun cancelReminder(entry: MedicationEntry) {
            noteUploads()
            events += "cancel ${entry.id}"
            reminders.cancelReminder(entry)
        }
    }

    private fun save(
        medications: FakeMedicationRepository,
        requested: MedicationEntry,
        record: MedicationRecord? = null,
        targetUid: () -> String? = { null },
    ): Set<MedicationCourseProblem> = runBlocking {
        SaveMedicationCourseUseCase(recording(medications), recordingReminders, router, clock)(
            requested,
            record,
            targetUid,
            personName = {
                personNameReads++
                "Mari"
            },
        ).also { noteUploads() }
    }

    @Test
    fun `a new course gets a minted id, is uploaded and plans no reminder when reminders are off`() {
        val medications = FakeMedicationRepository(records = listOf(cetirizine))

        save(medications, MedicationEntry(medicationId = 3L, startDate = DAY))

        val stored = medications.entries.single()
        assertNotEquals(0L, stored.id)
        assertEquals("a new course is recorded at the clock's time", clock.nowMillis(), stored.createdAt)
        assertEquals(listOf("insert ${stored.id}", "uploaded ${stored.id} to me"), events)
        assertTrue(reminders.calls.isEmpty())
        assertEquals(0, personNameReads)
    }

    @Test
    fun `a course that breaks the course rule is refused with its problems and nothing is written`() {
        val medications = FakeMedicationRepository(records = listOf(cetirizine))

        val problems = save(
            medications,
            MedicationEntry(
                medicationId = 3L,
                startDate = DAY,
                endDate = "2026-05-01",
                reminderEnabled = true,
                reminderType = ReminderType.DAYS,
                reminderIntervalDays = 0,
            ),
        )

        assertEquals(setOf(MedicationCourseProblem.END_BEFORE_START, MedicationCourseProblem.INTERVAL), problems)
        assertTrue(medications.entries.isEmpty())
        assertTrue(events.isEmpty())
        assertTrue(reminders.calls.isEmpty())
    }

    @Test
    fun `a course for a remote-only record passes the rule under the adopted record's id`() {
        val medications = FakeMedicationRepository()

        val problems = save(medications, MedicationEntry(medicationId = 700L, startDate = DAY), MedicationRecord(id = 700L, name = "Nasonex", isCustom = true))

        assertEquals(emptySet<MedicationCourseProblem>(), problems)
        assertEquals(1, medications.entries.size)
    }

    @Test
    fun `a requested course that carries an id keeps it`() {
        val medications = FakeMedicationRepository(records = listOf(cetirizine))

        save(medications, MedicationEntry(id = 77L, medicationId = 3L, startDate = DAY))

        assertEquals(77L, medications.entries.single().id)
    }

    @Test
    fun `a new course with reminders on is scheduled after the insert with the record's name and the person's name`() {
        val custom = MedicationRecord(id = 4L, name = "Oma tilgad", isCustom = true)
        val medications = FakeMedicationRepository(records = listOf(custom))

        save(medications, MedicationEntry(medicationId = 4L, startDate = DAY, reminderEnabled = true))

        val stored = medications.entries.single()
        assertEquals(listOf("insert ${stored.id}", "uploaded ${stored.id} to me", "schedule ${stored.id}"), events)
        assertEquals(listOf(Call.Schedule(stored, "Oma tilgad", "Mari", isCustom = true)), reminders.calls)
        assertEquals(1, personNameReads)
    }

    @Test
    fun `a course with the same medication, start date and person as a stored one is a second course and the stored one is unchanged`() {
        val stored = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, reminderEnabled = true, remoteId = 900L, notes = "old")
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(stored))

        save(medications, MedicationEntry(medicationId = 3L, startDate = DAY, endDate = DAY, notes = "new", reminderEnabled = false))

        assertEquals(2, medications.entries.size)
        assertEquals(stored, medications.entries.single { it.id == 9L })
        val added = medications.entries.single { it.id != 9L }
        assertEquals(listOf(DAY, DAY, "new", null), listOf(added.startDate, added.endDate, added.notes, added.remoteId))
        assertEquals("nothing is cancelled and only the new course is uploaded", listOf("insert ${added.id}", "uploaded ${added.id} to me"), events)
        assertTrue(reminders.calls.isEmpty())
    }

    @Test
    fun `a second course with reminders on plans its own alarm and leaves the stored course's alarm`() {
        val stored = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, reminderEnabled = true, reminderTime = "08:00")
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(stored))

        save(medications, MedicationEntry(medicationId = 3L, startDate = DAY, reminderEnabled = true, reminderTime = "20:00"))

        val added = medications.entries.single { it.id != 9L }
        assertEquals(listOf("insert ${added.id}", "uploaded ${added.id} to me", "schedule ${added.id}"), events)
        assertEquals(listOf<Call>(Call.Schedule(added, "Tsetirisiin", "Mari", isCustom = false)), reminders.calls)
        assertEquals("08:00", medications.entries.single { it.id == 9L }.reminderTime)
    }

    @Test
    fun `a requested id that is already stored gets a fresh id instead of overwriting the stored course`() {
        val stored = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-05-01", notes = "old")
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(stored))

        save(medications, MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, notes = "new"))

        assertEquals(stored, medications.entries.single { it.id == 9L })
        assertEquals("new", medications.entries.single { it.id != 9L }.notes)
    }

    @Test
    fun `a picked record known only remotely is adopted for the person before the course is saved`() {
        val remoteCustom = MedicationRecord(id = 50L, name = "Lapse siirup", isCustom = true, targetUid = "child")
        val medications = FakeMedicationRepository()

        save(
            medications,
            MedicationEntry(medicationId = 50L, startDate = DAY, targetUid = "child", reminderEnabled = true),
            record = remoteCustom,
            targetUid = { "child" }
        )

        val adopted = medications.records.single()
        assertEquals("Lapse siirup" to "child", adopted.name to adopted.targetUid)
        val course = medications.entries.single()
        assertEquals(adopted.id, course.medicationId)
        assertEquals("child", course.targetUid)
        assertEquals(listOf(Call.Schedule(course, "Lapse siirup", "Mari", isCustom = true)), reminders.calls)
        assertEquals(
            "the course goes to its person with the adopted record",
            FakeSyncRoles.Call("uploadMedicationEntry", listOf("child", course, adopted)),
            sync.calls.single()
        )
    }

    @Test
    fun `a picked record already in room is used as it is`() {
        val medications = FakeMedicationRepository(records = listOf(cetirizine))

        save(medications, MedicationEntry(medicationId = 3L, startDate = DAY), record = cetirizine)

        assertEquals(listOf(cetirizine), medications.records)
        assertEquals(3L, medications.entries.single().medicationId)
    }

    @Test
    fun `the reminder is named by the course's own record`() {
        val childsOwn = MedicationRecord(id = 6L, name = "Lapse oma", isCustom = true, targetUid = "child")

        save(
            FakeMedicationRepository(records = listOf(childsOwn)),
            MedicationEntry(medicationId = 6L, startDate = DAY, targetUid = "child", reminderEnabled = true),
            targetUid = { "child" }
        )
        assertEquals("Lapse oma", (reminders.calls.single() as Call.Schedule).medicationName)

        reminders.calls.clear()
        save(FakeMedicationRepository(records = listOf(childsOwn)), MedicationEntry(medicationId = 6L, startDate = DAY, reminderEnabled = true))
        assertEquals("Lapse oma", (reminders.calls.single() as Call.Schedule).medicationName)
    }

    @Test
    fun `the person is read once, at the adoption`() {
        val remoteCustom = MedicationRecord(id = 50L, name = "Siirup", isCustom = true, targetUid = "child")
        val medications = FakeMedicationRepository()
        val reads = mutableListOf<String?>()
        var person: String? = "child"

        save(
            medications,
            MedicationEntry(medicationId = 50L, startDate = DAY, targetUid = "child", reminderEnabled = true),
            record = remoteCustom,
            targetUid = {
                person.also {
                    reads += it
                    person = null
                }
            },
        )

        assertEquals(listOf("child"), reads)
        assertEquals("Siirup", (reminders.calls.single() as Call.Schedule).medicationName)
    }

    private companion object {
        const val DAY = "2026-05-04"
    }
}
