package ee.nano.domain.enum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThresholdsTest {

    @Test
    fun `each species returns its named low and high cut-offs`() {
        val expected = mapOf(
            OieIndicator.JUNIPER to Thresholds(low = 10f, high = 80f),
            OieIndicator.HAZEL to Thresholds(low = 10f, high = 80f),
            OieIndicator.BIRCH to Thresholds(low = 10f, high = 100f),
            OieIndicator.ALDER to Thresholds(low = 10f, high = 100f),
            OieIndicator.GRASS to Thresholds(low = 10f, high = 30f),
            OieIndicator.MUGWORT to Thresholds(low = 10f, high = 30f),
            OieIndicator.GOOSEFOOT to Thresholds(low = 7f, high = 10f),
            OieIndicator.ALTERNARIA to Thresholds(low = 20f, high = 100f)
        )

        assertEquals(OieIndicator.entries.toSet(), expected.keys)
        expected.forEach { (indicator, thresholds) -> assertEquals(indicator.name, thresholds, indicator.getThresholds()) }
    }

    @Test
    fun `low is below high on every scale`() {
        (OieIndicator.entries.map { it.getThresholds() } + OieSeverity.GENERIC_THRESHOLDS).forEach {
            assertTrue("$it", it.low < it.high)
        }
    }

    @Test
    fun `the generic scale is 10 to 100 and destructures as low then high`() {
        val (low, high) = OieSeverity.GENERIC_THRESHOLDS

        assertEquals(10f, low)
        assertEquals(100f, high)
    }

    @Test
    fun `the classifier cuts exactly at the named values`() {
        OieIndicator.entries.forEach { indicator ->
            val t = indicator.getThresholds()
            assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured(t.low, indicator))
            assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured(t.high, indicator))
            assertEquals(OieSeverity.LOW, OieSeverity.fromForecast(Math.nextDown(t.low), indicator))
            assertEquals(OieSeverity.HIGH, OieSeverity.fromForecast(Math.nextUp(t.high), indicator))
        }
    }
}
