package ee.nano.sync

import ee.nano.domain.model.SymptomMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfMarkReconcileTest {

    @Test
    fun `remote marks sharing a date with a local mark are folded into it and deleted`() {
        val local = listOf(
            SymptomMark(id = 1, date = "2026-05-01", notes = "hommik", createdAt = 100, stationId = 25),
            SymptomMark(id = 2, date = "2026-05-02", notes = "")
        )
        val remote = listOf(
            SymptomMark(id = 1, date = "2026-05-01", notes = "hommik"),
            SymptomMark(id = 8, date = "2026-05-01", notes = "õhtu", createdAt = 300),
            SymptomMark(id = 9, date = "2026-05-01", notes = "hommik", createdAt = 200),
            SymptomMark(id = 5, date = "2026-05-03", notes = "ainult serveris")
        )

        val plan = planSelfMarkReconcile(local, remote)

        assertEquals(listOf(SymptomMark(id = 1, date = "2026-05-01", notes = "hommik\nõhtu", createdAt = 100, stationId = 25)), plan.survivors)
        assertEquals(setOf(8L, 9L), plan.loserIds.toSet())
    }

    @Test
    fun `nothing to do when every remote mark is a local one or on another date`() {
        val plan = planSelfMarkReconcile(
            local = listOf(SymptomMark(id = 1, date = "2026-05-01")),
            remote = listOf(SymptomMark(id = 1, date = "2026-05-01"), SymptomMark(id = 2, date = "2026-05-02"))
        )
        assertTrue(plan.survivors.isEmpty())
        assertTrue(plan.loserIds.isEmpty())
    }
}
