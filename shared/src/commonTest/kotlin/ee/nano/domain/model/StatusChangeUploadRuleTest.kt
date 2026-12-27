package ee.nano.domain.model

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.MedicationStatus.ACTIVE
import ee.nano.domain.enum.MedicationStatus.COMPLETED
import ee.nano.domain.enum.MedicationStatus.PLANNED
import kotlin.test.Test
import kotlin.test.assertEquals

class StatusChangeUploadRuleTest {

    private fun course(stored: MedicationStatus, syncState: SyncState = SyncState.SYNCED) =
        MedicationEntry(id = 1, medicationId = 1, startDate = "2026-06-01", status = stored, syncState = syncState)

    @Test
    fun `only a move forward is uploaded`() {
        val moves = listOf(PLANNED, ACTIVE, COMPLETED).flatMap { from -> listOf(PLANNED, ACTIVE, COMPLETED).map { from to it } }

        assertEquals(
            listOf(PLANNED to ACTIVE, PLANNED to COMPLETED, ACTIVE to COMPLETED),
            moves.filter { (from, to) -> uploadsStatusChange(course(from), to) }
        )
    }

    @Test
    fun `a course with an unsent edit is left to that edit's upload`() {
        assertEquals(false, uploadsStatusChange(course(PLANNED, SyncState.PENDING), ACTIVE))
        assertEquals(false, uploadsStatusChange(course(ACTIVE, SyncState.PENDING), COMPLETED))
    }
}
