package ee.nano.domain.model

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.MedicationStatus.ACTIVE
import ee.nano.domain.enum.MedicationStatus.COMPLETED
import ee.nano.domain.enum.MedicationStatus.PLANNED
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class MedicationStatusRuleTest(
    @Suppress("unused") private val case: String,
    private val stored: MedicationStatus,
    private val startDate: String,
    private val endDate: String?,
    private val expected: MedicationStatus,
) {

    @Test
    fun `the course's status on today follows the rule`() {
        val course = MedicationEntry(medicationId = 1, startDate = startDate, endDate = endDate, status = stored, createdAt = 1L)
        assertEquals(expected, course.statusOn(TODAY))
        assertEquals(expected, medicationStatusOn(startDate, endDate, TODAY, explicitlyCompleted = stored == COMPLETED))
    }

    companion object {
        private const val TODAY = "2026-06-15"

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any?>> = listOf(
            arrayOf("explicitly completed, running", COMPLETED, "2026-06-15", "2026-06-15", COMPLETED),
            arrayOf("explicitly completed, not started", COMPLETED, "2026-06-20", null, COMPLETED),
            arrayOf("ended yesterday", ACTIVE, "2026-06-01", "2026-06-14", COMPLETED),
            arrayOf("ends today", ACTIVE, "2026-06-01", "2026-06-15", ACTIVE),
            arrayOf("ends tomorrow", ACTIVE, "2026-06-01", "2026-06-16", ACTIVE),
            arrayOf("stored planned, ended", PLANNED, "2026-06-01", "2026-06-14", COMPLETED),
            arrayOf("started yesterday", PLANNED, "2026-06-14", "2026-06-30", ACTIVE),
            arrayOf("starts today", PLANNED, "2026-06-15", "2026-06-30", ACTIVE),
            arrayOf("starts tomorrow", ACTIVE, "2026-06-16", "2026-06-30", PLANNED),
            arrayOf("open-ended, started", ACTIVE, "2026-01-01", null, ACTIVE),
            arrayOf("open-ended, not started", ACTIVE, "2026-07-01", null, PLANNED),
        )
    }
}
