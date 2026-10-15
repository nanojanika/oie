package ee.nano.domain.model

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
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

    private fun reading(value: String, indicator: Int) =
        OieMeasurement(measured = "2026-10-01 01:00:00", value = value, station = 23, indicator = indicator)

    @Test
    fun `the dominant reading is the highest concentration, the first one on a tie`() {
        val birch = reading("12,5", OieIndicator.BIRCH.id)
        val grass = reading("40", OieIndicator.GRASS.id)
        val alder = reading("40", OieIndicator.ALDER.id)

        assertEquals(grass, listOf(birch, grass, alder).dominantReading())
        assertEquals(alder, listOf(alder, grass, birch).dominantReading())
    }

    @Test
    fun `a row without a number counts as 0 and an empty day has no dominant reading`() {
        val missing = reading("Ei tuvastatud", OieIndicator.BIRCH.id)
        val zero = reading("0", OieIndicator.GRASS.id)

        assertEquals(missing, listOf(missing, zero).dominantReading())
        assertEquals(zero, listOf(zero, missing).dominantReading())
        assertNull(emptyList<OieMeasurement>().dominantReading())
    }

    @Test
    fun `the dominant severity is the dominant reading's on its own species' scale`() {
        val birch = reading("90", OieIndicator.BIRCH.id)
        val grass = reading("60", OieIndicator.GRASS.id)

        assertEquals(OieSeverity.MODERATE, listOf(grass, birch).dominantSeverity())
        assertEquals(OieSeverity.NONE, listOf(reading("Ei tuvastatud", OieIndicator.BIRCH.id)).dominantSeverity())
        assertEquals(OieSeverity.NONE, emptyList<OieMeasurement>().dominantSeverity())
    }

    @Test
    fun `the day total takes the Kokku scale, not the dominant species'`() {
        val grass = reading("35", OieIndicator.GRASS.id)
        assertEquals(OieSeverity.HIGH, listOf(grass).dominantSeverity())
        assertEquals(35, listOf(grass).dayTotal())
        assertEquals(OieSeverity.MODERATE, listOf(grass).totalSeverity())

        assertEquals(OieSeverity.HIGH, listOf(reading("60", OieIndicator.BIRCH.id), reading("50", OieIndicator.ALDER.id)).totalSeverity())
        assertEquals(OieSeverity.LOW, listOf(reading("4", OieIndicator.BIRCH.id), reading("3", OieIndicator.GRASS.id)).totalSeverity())
        val birch1004 = listOf(reading("100.4", OieIndicator.BIRCH.id))
        assertEquals(100, birch1004.dayTotal())
        assertEquals(OieSeverity.MODERATE, birch1004.totalSeverity())
        assertEquals(OieSeverity.HIGH, listOf(reading("100.6", OieIndicator.BIRCH.id)).totalSeverity())
        assertEquals(OieSeverity.MODERATE, listOf(reading("9.5", OieIndicator.BIRCH.id)).totalSeverity())
        assertEquals(OieSeverity.LOW, listOf(reading("9,4", OieIndicator.BIRCH.id)).totalSeverity())
        assertEquals(1, listOf(reading("0.4", OieIndicator.BIRCH.id)).dayTotal())

        assertEquals(5, listOf(reading("-3", OieIndicator.BIRCH.id), reading("5", OieIndicator.GRASS.id)).dayTotal())
        assertEquals(OieSeverity.LOW, listOf(reading("Ei tuvastatud", OieIndicator.BIRCH.id), reading("5", OieIndicator.GRASS.id)).totalSeverity())
        assertEquals(OieSeverity.NONE, listOf(reading("Ei tuvastatud", OieIndicator.BIRCH.id), reading("0", OieIndicator.GRASS.id)).totalSeverity())
        assertEquals(OieSeverity.NONE, emptyList<OieMeasurement>().totalSeverity())
    }
}
