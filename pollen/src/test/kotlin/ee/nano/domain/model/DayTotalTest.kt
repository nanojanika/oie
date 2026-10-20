package ee.nano.domain.model

import ee.nano.domain.enum.PollenSeverity
import org.junit.Assert.assertEquals
import org.junit.Test

class DayTotalTest {

    @Test
    fun `no or zero readings total 0`() {
        assertEquals(0, dayTotalOf(emptyList()))
        assertEquals(0, dayTotalOf(listOf(0.0, null)))
    }

    @Test
    fun `a total below one but above zero reads 1`() {
        assertEquals(1, dayTotalOf(listOf(0.4)))
        assertEquals(1, dayTotalOf(listOf(0.01)))
        assertEquals(1, dayTotalOf(listOf(0.5)))
    }

    @Test
    fun `larger totals round to the nearest whole number`() {
        assertEquals(12, dayTotalOf(listOf(12.4)))
        assertEquals(13, dayTotalOf(listOf(12.5)))
        assertEquals(25, dayTotalOf(listOf(24.6)))
        assertEquals(3, dayTotalOf(listOf(3.0)))
        assertEquals(1, dayTotalOf(listOf(1.49)))
        assertEquals(2, dayTotalOf(listOf(1.5)))
        assertEquals(2, dayTotalOf(List(5) { 0.3 }))
    }

    @Test
    fun `a negative or NaN value counts as 0`() {
        assertEquals(5, dayTotalOf(listOf(-3.0, 5.0)))
        assertEquals(5, dayTotalOf(listOf(Double.NaN, 5.0)))
        assertEquals(0, dayTotalOf(listOf(-3.0)))
    }

    @Test
    fun `the colour classifies the shown number, so it always matches the sheet's row`() {
        val cases = listOf(
            100.4 to (100 to PollenSeverity.MODERATE),
            100.6 to (101 to PollenSeverity.HIGH),
            9.5 to (10 to PollenSeverity.MODERATE),
            9.4 to (9 to PollenSeverity.LOW),
            0.4 to (1 to PollenSeverity.LOW),
            0.0 to (0 to PollenSeverity.NONE),
        )
        cases.forEach { (sum, expected) ->
            val shown = dayTotalOf(listOf(sum))
            assertEquals("Σ of $sum", expected.first, shown)
            assertEquals("level of Σ $shown", expected.second, PollenSeverity.fromDayTotal(shown))
        }
    }
}
