package ee.nano.ui.diary

import ee.nano.domain.model.MedicationEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MedicationTakenLogManagementOverlayTest {

    @Test
    fun `course month intersection is inclusive for finite one day and ongoing courses`() {
        assertEquals(
            InclusiveDateRange("2026-09-10", "2026-09-20"),
            medicationCourseMonthIntersection(entry("2026-09-10", "2026-09-20"), SEPTEMBER_START, SEPTEMBER_END)
        )
        assertEquals(
            InclusiveDateRange("2026-09-12", "2026-09-12"),
            medicationCourseMonthIntersection(entry("2026-09-12", "2026-09-12"), SEPTEMBER_START, SEPTEMBER_END)
        )
        assertEquals(
            InclusiveDateRange("2026-09-25", SEPTEMBER_END),
            medicationCourseMonthIntersection(entry("2026-09-25", null), SEPTEMBER_START, SEPTEMBER_END)
        )
        assertTrue("2026-09-10" in InclusiveDateRange("2026-09-10", "2026-09-20"))
        assertTrue("2026-09-20" in InclusiveDateRange("2026-09-10", "2026-09-20"))
    }

    @Test
    fun `intersection clamps partial courses and rejects non overlapping courses`() {
        assertEquals(
            InclusiveDateRange(SEPTEMBER_START, "2026-09-05"),
            medicationCourseMonthIntersection(entry("2026-08-01", "2026-09-05"), SEPTEMBER_START, SEPTEMBER_END)
        )
        assertNull(medicationCourseMonthIntersection(entry("2026-08-01", "2026-08-31"), SEPTEMBER_START, SEPTEMBER_END))
        assertNull(medicationCourseMonthIntersection(entry("2026-10-01", null), SEPTEMBER_START, SEPTEMBER_END))
    }

    @Test
    fun `selection is preserved when present and otherwise reconciled deterministically`() {
        val first = entry("2026-09-01", null, id = 10)
        val second = entry("2026-09-01", null, id = 20)

        assertEquals(20L, reconciledMedicationEntryId(20L, listOf(first, second)))
        assertEquals(10L, reconciledMedicationEntryId(99L, listOf(first, second)))
        assertEquals(10L, reconciledMedicationEntryId(null, listOf(first, second)))
        assertNull(reconciledMedicationEntryId(10L, emptyList()))
    }

    @Test
    fun `the course period shows both ends or an open end`() {
        assertEquals("10.09.2026 – 20.09.2026", coursePeriodLabel(entry("2026-09-10", "2026-09-20")))
        assertEquals("25.09.2026 –", coursePeriodLabel(entry("2026-09-25", null)))
    }

    private fun entry(start: String, end: String?, id: Long = 1) = MedicationEntry(
        id = id,
        medicationId = id,
        startDate = start,
        endDate = end
    )

    private companion object {
        const val SEPTEMBER_START = "2026-09-01"
        const val SEPTEMBER_END = "2026-09-30"
    }
}
