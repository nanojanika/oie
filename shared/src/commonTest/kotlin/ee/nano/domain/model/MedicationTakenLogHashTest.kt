package ee.nano.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class MedicationTakenLogHashTest {

    @Test
    fun `the fact id of an entry and a day is the golden computed independently from pollen's algorithm`() {
        assertEquals(1983923992244007326L, medicationTakenFactId(900L, "2026-05-04"))
        assertEquals(4594447784976745828L, medicationTakenFactId(42L, "2026-08-14"))
        assertEquals(7861598833618863306L, medicationTakenFactId(51L, "2026-05-04"))
        assertEquals(2508483767539263638L, medicationTakenFactId(77L, "2026-06-03"))
        assertEquals(8679098059194285786L, medicationTakenFactId(9L, "2026-06-02"))
        assertEquals(5229096987878176298L, medicationTakenFactId(3L, "2026-05-01"))
        assertEquals(1198224230165081093L, medicationTakenFactId(7L, "2026-05-01"))
    }

    @Test
    fun `the sign bit is cleared and the value is not made absolute`() {
        assertEquals(0x6d1a027c947a44caL, medicationTakenFactId(51L, "2026-05-04"))
        assertEquals(0x1b88505c1314319eL, medicationTakenFactId(900L, "2026-05-04"))
    }

    @Test
    fun `the id hashes the decimal text of the entry id and the date whatever their size`() {
        assertEquals(8192069246860715480L, medicationTakenFactId(Long.MAX_VALUE, "2026-12-31"))
        assertEquals(4949787319486922089L, medicationTakenFactId(-1L, "2026-05-04"))
        assertEquals("4594447784976745828", medicationTakenFactId(42L, "2026-08-14").toString())
    }

    @Test
    fun `the id is stable and positive and distinct per entry and per day`() {
        val id = medicationTakenFactId(9L, "2026-06-02")

        assertEquals(id, medicationTakenFactId(9L, "2026-06-02"))
        assertTrue(id > 0L, "id must be positive but was $id")
        assertNotEquals(id, medicationTakenFactId(9L, "2026-06-03"))
        assertNotEquals(id, medicationTakenFactId(90L, "2026-06-02"))
    }
}
