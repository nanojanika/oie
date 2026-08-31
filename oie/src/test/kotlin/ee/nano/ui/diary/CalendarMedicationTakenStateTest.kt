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
    fun `local taken upload uses adopted canonical identity`() {
        val adopted = entry(id = 40, remoteId = 900)

        assertEquals(900L, CalendarViewModel.canonicalMedicationEntryId(40L, listOf(adopted)))
        assertEquals(41L, CalendarViewModel.canonicalMedicationEntryId(41L, listOf(adopted)))
    }

    private fun entry(id: Long, remoteId: Long? = null) = MedicationEntry(
        id = id,
        medicationId = 1,
        startDate = "2026-08-01",
        remoteId = remoteId
    )
}
