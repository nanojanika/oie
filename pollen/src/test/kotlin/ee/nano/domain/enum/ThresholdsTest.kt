package ee.nano.domain.enum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThresholdsTest {

    @Test
    fun `each species returns its named low and high cut-offs`() {
        val expected = mapOf(
            PollenIndicator.JUNIPER to Thresholds(low = 10f, high = 80f),
            PollenIndicator.HAZEL to Thresholds(low = 10f, high = 80f),
            PollenIndicator.BIRCH to Thresholds(low = 10f, high = 100f),
            PollenIndicator.ALDER to Thresholds(low = 10f, high = 100f),
            PollenIndicator.GRASS to Thresholds(low = 10f, high = 30f),
            PollenIndicator.MUGWORT to Thresholds(low = 10f, high = 30f),
            PollenIndicator.GOOSEFOOT to Thresholds(low = 7f, high = 10f),
            PollenIndicator.ALTERNARIA to Thresholds(low = 20f, high = 100f)
        )

        assertEquals(PollenIndicator.entries.toSet(), expected.keys)
        expected.forEach { (indicator, thresholds) -> assertEquals(indicator.name, thresholds, indicator.getThresholds()) }
    }

    @Test
    fun `low is below high on every scale`() {
        (PollenIndicator.entries.map { it.getThresholds() } + PollenSeverity.GENERIC_THRESHOLDS).forEach {
            assertTrue("$it", it.low < it.high)
        }
    }

    @Test
    fun `the generic scale is 10 to 100 and destructures as low then high`() {
        val (low, high) = PollenSeverity.GENERIC_THRESHOLDS

        assertEquals(10f, low)
        assertEquals(100f, high)
    }

    @Test
    fun `the classifier cuts exactly at the named values`() {
        PollenIndicator.entries.forEach { indicator ->
            val t = indicator.getThresholds()
            assertEquals(PollenSeverity.MODERATE, PollenSeverity.fromMeasured(t.low, indicator))
            assertEquals(PollenSeverity.MODERATE, PollenSeverity.fromMeasured(t.high, indicator))
            assertEquals(PollenSeverity.LOW, PollenSeverity.fromForecast(Math.nextDown(t.low), indicator))
            assertEquals(PollenSeverity.HIGH, PollenSeverity.fromForecast(Math.nextUp(t.high), indicator))
        }
    }
}
