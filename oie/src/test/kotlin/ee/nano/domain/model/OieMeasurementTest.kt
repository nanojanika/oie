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

    @Test
    fun `the day and the number are derived once from the row and follow a copy`() {
        val reading = OieMeasurement(measured = "2026-10-01 01:00:00", value = "12.5", station = 23, indicator = 44)

        assertEquals("2026-10-01", reading.date)
        assertEquals(12.5f, reading.concentration)
        assertEquals(3f, reading.copy(value = "3").concentration)
        assertEquals("2026-10-02", reading.copy(measured = "2026-10-02 00:00:00").date)
        assertEquals(1.5f, row("2026-10-01", " 1,5 ").concentration)
        assertNull(row("2026-10-01", "Ei tuvastatud").concentration)
        assertNull(row("2026-10-01", "").concentration)
        assertNull(row("2026-10-01", "-Infinity").concentration)
    }

    @Test
    fun `a forecast row built from a number reads the same number back`() {
        val forecast = 12.345678
        val row = OieMeasurement(measured = "2026-10-08 00:00:00", value = forecast.toString(), station = 23, indicator = 44, isForecast = true)

        assertEquals(forecast.toFloat(), row.concentration)
    }
}
