package ee.nano.domain.model

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.MedicationStatus.ACTIVE
import ee.nano.domain.enum.MedicationStatus.COMPLETED
import ee.nano.domain.enum.MedicationStatus.PLANNED
import ee.nano.testsupport.assertEachRow
import kotlin.test.Test
import kotlin.test.assertEquals

class MedicationStatusRuleTest {

    private data class Case(
        val case: String,
        val stored: MedicationStatus,
        val startDate: String,
        val endDate: String?,
        val expected: MedicationStatus,
    )

    @Test
    fun `the course's status on today follows the rule`() {
        assertEachRow(cases(), { it.case }) { (_, stored, startDate, endDate, expected) ->
            val course = MedicationEntry(medicationId = 1, startDate = startDate, endDate = endDate, status = stored, createdAt = 1L)
            assertEquals(expected, course.statusOn(TODAY), "statusOn")
            assertEquals(expected, medicationStatusOn(startDate, endDate, TODAY, explicitlyCompleted = stored == COMPLETED), "medicationStatusOn")
        }
    }

    private companion object {
        const val TODAY = "2026-06-15"

        fun cases(): List<Case> = listOf(
            Case("explicitly completed, running", COMPLETED, "2026-06-15", "2026-06-15", COMPLETED),
            Case("explicitly completed, not started", COMPLETED, "2026-06-20", null, COMPLETED),
            Case("ended yesterday", ACTIVE, "2026-06-01", "2026-06-14", COMPLETED),
            Case("ends today", ACTIVE, "2026-06-01", "2026-06-15", ACTIVE),
            Case("ends tomorrow", ACTIVE, "2026-06-01", "2026-06-16", ACTIVE),
            Case("stored planned, ended", PLANNED, "2026-06-01", "2026-06-14", COMPLETED),
            Case("started yesterday", PLANNED, "2026-06-14", "2026-06-30", ACTIVE),
            Case("starts today", PLANNED, "2026-06-15", "2026-06-30", ACTIVE),
            Case("starts tomorrow", ACTIVE, "2026-06-16", "2026-06-30", PLANNED),
            Case("open-ended, started", ACTIVE, "2026-01-01", null, ACTIVE),
            Case("open-ended, not started", ACTIVE, "2026-07-01", null, PLANNED),
        )
    }
}
