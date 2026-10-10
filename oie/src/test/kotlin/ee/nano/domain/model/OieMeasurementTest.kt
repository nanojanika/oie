package ee.nano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OieMeasurementTest {

    private val today = "2026-10-07"

    private fun row(date: String, value: String) =
        OieMeasurement(measured = "$date 01:00:00", value = value, station = 23, indicator = 44)

    @Test
    fun `a past measured zero is the latest measured day`() {
        assertEquals("2026-10-01", listOf(row("2026-09-30", "4"), row("2026-10-01", "0")).lastMeasuredDay(today))
    }

    @Test
    fun `a placeholder dated today is not a reading but a value dated today is`() {
        assertEquals("2026-10-01", listOf(row("2026-10-01", "2"), row(today, "0")).lastMeasuredDay(today))
        assertEquals("2026-10-01", listOf(row("2026-10-01", "2"), row(today, "Ei tuvastatud")).lastMeasuredDay(today))
        assertEquals(today, listOf(row("2026-10-01", "2"), row(today, "1,5")).lastMeasuredDay(today))
    }

    @Test
    fun `blank and future rows are never measured days`() {
        assertEquals("2026-10-01", listOf(row("2026-10-01", "2"), row("2026-10-03", " ")).lastMeasuredDay(today))
        assertEquals("2026-10-01", listOf(row("2026-10-01", "2"), row("2026-10-08", "5")).lastMeasuredDay(today))
        assertNull(emptyList<OieMeasurement>().lastMeasuredDay(today))
    }
}
