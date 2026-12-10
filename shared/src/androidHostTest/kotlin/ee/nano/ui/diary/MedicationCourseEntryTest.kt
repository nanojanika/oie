package ee.nano.ui.diary

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.testsupport.TestClock
import org.junit.Assert.assertEquals
import org.junit.Test

class MedicationCourseEntryTest {

    private val clock = TestClock("2026-05-15T09:00:00Z")

    private val existing = MedicationEntry(
        id = 41L,
        medicationId = 7L,
        startDate = "2026-05-01",
        endDate = "2026-05-30",
        status = MedicationStatus.ACTIVE,
        notes = "1 tablett",
        reminderEnabled = true,
        reminderIntervalDays = 2,
        reminderTime = "08:30",
        reminderType = ReminderType.DAYS,
        targetUid = "mari",
        remoteId = 900L
    )

    private val cases: List<Pair<String, MedicationPickerState>> by lazy {
        listOf(
            "a new course with A's defaults" to pickerState(clock, 3L, "2026-05-04", "2026-05-20"),
            "a new course without an end" to pickerState(clock, 3L, "2026-05-04", null),
            "a planned course" to pickerState(clock, 3L, "2026-06-01", "2026-06-10"),
            "a past course asks for a reminder it cannot have" to pickerState(clock, 3L, "2026-04-01", "2026-04-10", reminderEnabled = true),
            "a single day" to pickerState(clock, 3L, "2026-05-15", "2026-05-15", isSingleDay = true),
            "an edited course keeps its ids and person" to pickerState(clock, 7L, existing.startDate, existing.endDate, initialEntry = existing),
            "an edited course marked completed" to pickerState(clock, 7L, existing.startDate, existing.endDate, initialEntry = existing, status = MedicationStatus.COMPLETED),
            "weekday schedule" to pickerState(clock, 3L, "2026-05-04", null, reminderEnabled = true, reminderType = ReminderType.WEEKDAYS, weekdays = setOf(1, 3, 5)),
            "an interval below one" to pickerState(clock, 3L, "2026-05-04", null, reminderInterval = "0"),
            "an interval that is no number" to pickerState(clock, 3L, "2026-05-04", null, reminderInterval = "x"),
            "a dosage note and an odd time" to pickerState(clock, 3L, "2026-05-04", null, dosage = "2 tilka", reminderTime = "7:5")
        )
    }

    private fun initialOf(state: MedicationPickerState): MedicationEntry? = existing.takeIf { state.selectedMedicationId.value == existing.medicationId }

    @Test
    fun `the moved builder gives what the inline code gave in every case`() {
        cases.forEach { (name, state) ->
            assertEquals(
                name,
                inlineCourseEntry(state, initialOf(state)).copy(createdAt = 0L),
                MedicationCourseEntry.build(state.courseInput(), initialOf(state), state.today()).copy(createdAt = 0L)
            )
        }
    }

    @Test
    fun `the moved builder matches the inline code field by field`() {
        cases.forEach { (name, state) ->
            val inline = inlineCourseEntry(state, initialOf(state))
            val moved = MedicationCourseEntry.build(state.courseInput(), initialOf(state), state.today())
            listOf<Pair<String, (MedicationEntry) -> Any?>>(
                "id" to { it.id }, "medicationId" to { it.medicationId }, "startDate" to { it.startDate },
                "endDate" to { it.endDate }, "status" to { it.status }, "notes" to { it.notes },
                "reminderEnabled" to { it.reminderEnabled }, "reminderIntervalDays" to { it.reminderIntervalDays },
                "reminderTime" to { it.reminderTime }, "reminderType" to { it.reminderType },
                "reminderWeekdays" to { it.reminderWeekdays }, "targetUid" to { it.targetUid }, "remoteId" to { it.remoteId }
            ).forEach { (field, read) -> assertEquals("$name: $field", read(inline), read(moved)) }
        }
    }

    @Test
    fun `form B's new course equals the course A's picker saves with its defaults`() {
        listOf("2026-05-04" to "2026-05-20", "2026-05-04" to null, "2026-06-01" to "2026-06-10", "2026-04-01" to "2026-04-10").forEach { (start, end) ->
            val a = pickerState(clock, 3L, start, end)
            val b = MedicationCourseEntry.build(newCourseInput(3L, start, end, a.today()), initialEntry = null, today = a.today())
            assertEquals("$start..$end", inlineCourseEntry(a, null).copy(createdAt = 0L), b.copy(createdAt = 0L))
        }
    }

    @Test
    fun `an edited course keeps the time it was first created`() {
        val created = existing.copy(createdAt = 1_780_000_000_000L)
        val state = pickerState(clock, 7L, created.startDate, "2026-06-10", initialEntry = created)

        assertEquals(1_780_000_000_000L, MedicationCourseEntry.build(state.courseInput(), created, state.today()).createdAt)
    }
}
