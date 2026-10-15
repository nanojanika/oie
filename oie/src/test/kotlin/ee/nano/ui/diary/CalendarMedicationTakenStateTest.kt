package ee.nano.ui.diary

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarMedicationTakenStateTest {

    @Test
    fun `canonical remote facts resolve to adopted local entry and collapse duplicates`() {
        val adopted = entry(id = 40, remoteId = 900)
        val remote = entry(id = 900)
        val logs = listOf(
            MedicationTakenLog(id = 1, medicationEntryId = 900, date = "2026-08-14"),
            MedicationTakenLog(id = 2, medicationEntryId = 900, date = "2026-08-14"),
            MedicationTakenLog(id = 3, medicationEntryId = 900, date = "2026-08-13")
        )

        assertEquals(
            setOf(40L),
            CalendarViewModel.resolveTakenEntryIds(logs, listOf(adopted, remote), "2026-08-14")
        )
    }

    @Test
    fun `unmark matching accepts canonical and legacy local identity`() {
        val adopted = entry(id = 40, remoteId = 900)

        assertTrue(
            CalendarViewModel.medicationLogMatchesEntry(
                MedicationTakenLog(medicationEntryId = 900, date = "2026-08-14"),
                adopted
            )
        )
        assertTrue(
            CalendarViewModel.medicationLogMatchesEntry(
                MedicationTakenLog(medicationEntryId = 40, date = "2026-08-14"),
                adopted
            )
        )
        assertFalse(
            CalendarViewModel.medicationLogMatchesEntry(
                MedicationTakenLog(medicationEntryId = 901, date = "2026-08-14"),
                adopted
            )
        )
    }

    @Test
    fun `a course's taken facts of a day are all its facts under either id`() {
        val logs = listOf(
            MedicationTakenLog(id = 1, medicationEntryId = 900, date = "2026-08-14"),
            MedicationTakenLog(id = 2, medicationEntryId = 900, date = "2026-08-14"),
            MedicationTakenLog(id = 3, medicationEntryId = 40, date = "2026-08-14"),
            MedicationTakenLog(id = 4, medicationEntryId = 900, date = "2026-08-13"),
            MedicationTakenLog(id = 5, medicationEntryId = 901, date = "2026-08-14")
        )

        assertEquals(listOf(1L, 2L, 3L), courseTakenFacts(logs, entryId = 40, remoteId = 900, date = "2026-08-14").map { it.id })
        assertEquals(listOf(1L, 2L), courseTakenFacts(logs, entryId = 900, remoteId = null, date = "2026-08-14").map { it.id })
    }

    private fun entry(id: Long, remoteId: Long? = null) = MedicationEntry(
        id = id,
        medicationId = 1,
        startDate = "2026-08-01",
        remoteId = remoteId
    )
}
