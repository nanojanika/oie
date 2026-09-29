package ee.nano.ui.forecast

import org.junit.Assert.assertEquals
import org.junit.Test

class ForecastDayTotalTest {

    @Test
    fun `no or zero readings total 0`() {
        assertEquals(0, forecastDayTotal(0.0))
    }

    @Test
    fun `a total below one but above zero reads 1`() {
        assertEquals(1, forecastDayTotal(0.4))
        assertEquals(1, forecastDayTotal(0.01))
        assertEquals(1, forecastDayTotal(0.5))
    }

    @Test
    fun `larger totals round to the nearest whole number`() {
        assertEquals(12, forecastDayTotal(12.4))
        assertEquals(13, forecastDayTotal(12.5))
        assertEquals(25, forecastDayTotal(24.6))
        assertEquals(3, forecastDayTotal(3.0))
        assertEquals(1, forecastDayTotal(1.49))
        assertEquals(2, forecastDayTotal(1.5))
        assertEquals(2, forecastDayTotal(0.3 * 5))
    }
}
