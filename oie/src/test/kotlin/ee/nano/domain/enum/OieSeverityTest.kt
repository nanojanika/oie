package ee.nano.domain.enum

import org.junit.Assert.assertEquals
import org.junit.Test

class OieSeverityTest {

    @Test
    fun testMeasuredJuniperBoundaries() {
        assertEquals(OieSeverity.NONE, OieSeverity.fromMeasured("0", OieIndicator.JUNIPER))
        assertEquals(OieSeverity.LOW, OieSeverity.fromMeasured("9.9", OieIndicator.JUNIPER))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured("10.0", OieIndicator.JUNIPER))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured("80.0", OieIndicator.JUNIPER))
        assertEquals(OieSeverity.HIGH, OieSeverity.fromMeasured("80.1", OieIndicator.JUNIPER))
    }

    @Test
    fun testMeasuredBirchBoundaries() {
        assertEquals(OieSeverity.NONE, OieSeverity.fromMeasured("-1", OieIndicator.BIRCH))
        assertEquals(OieSeverity.LOW, OieSeverity.fromMeasured("9.9", OieIndicator.BIRCH))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured("10.0", OieIndicator.BIRCH))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured("100.0", OieIndicator.BIRCH))
        assertEquals(OieSeverity.HIGH, OieSeverity.fromMeasured("100.1", OieIndicator.BIRCH))
    }

    @Test
    fun testMeasuredGrassBoundaries() {
        assertEquals(OieSeverity.LOW, OieSeverity.fromMeasured("5.0", OieIndicator.GRASS))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured("10.0", OieIndicator.GRASS))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured("30.0", OieIndicator.GRASS))
        assertEquals(OieSeverity.HIGH, OieSeverity.fromMeasured("30.1", OieIndicator.GRASS))
    }

    @Test
    fun testMeasuredGoosefootBoundaries() {
        assertEquals(OieSeverity.LOW, OieSeverity.fromMeasured("6.9", OieIndicator.GOOSEFOOT))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured("7.0", OieIndicator.GOOSEFOOT))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured("10.0", OieIndicator.GOOSEFOOT))
        assertEquals(OieSeverity.HIGH, OieSeverity.fromMeasured("10.1", OieIndicator.GOOSEFOOT))
    }

    @Test
    fun testMeasuredAlternariaBoundaries() {
        assertEquals(OieSeverity.LOW, OieSeverity.fromMeasured("19.9", OieIndicator.ALTERNARIA))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured("20.0", OieIndicator.ALTERNARIA))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured("100.0", OieIndicator.ALTERNARIA))
        assertEquals(OieSeverity.HIGH, OieSeverity.fromMeasured("100.1", OieIndicator.ALTERNARIA))
    }

    @Test
    fun testMeasuredUnknownSpeciesFallsBackToGenericBands() {
        assertEquals(OieSeverity.NONE, OieSeverity.fromMeasured("not a number", null))
        assertEquals(OieSeverity.NONE, OieSeverity.fromMeasured("0", null))
        assertEquals(OieSeverity.LOW, OieSeverity.fromMeasured("9.9", null))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured("15", null))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromMeasured("100.0", null))
        assertEquals(OieSeverity.HIGH, OieSeverity.fromMeasured("100.1", null))
    }

    @Test
    fun testForecastWithIndicatorMatchesMeasured() {
        OieIndicator.entries.forEach { indicator ->
            listOf("0", "6.9", "9.9", "15", "30", "80.1", "100.1", "500").forEach { value ->
                assertEquals(
                    OieSeverity.fromMeasured(value, indicator),
                    OieSeverity.fromForecast(value, indicator)
                )
            }
        }
        assertEquals(OieSeverity.HIGH, OieSeverity.fromForecast("45", OieIndicator.GRASS))
        assertEquals(OieSeverity.HIGH, OieSeverity.fromForecast("15", OieIndicator.GOOSEFOOT))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromForecast("15", null))
    }

    @Test
    fun testForecastTotalUsesGenericThreeLevelScale() {
        assertEquals(OieSeverity.NONE, OieSeverity.fromForecast("0"))
        assertEquals(OieSeverity.LOW, OieSeverity.fromForecast("5"))
        assertEquals(OieSeverity.LOW, OieSeverity.fromForecast("9.9"))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromForecast("10"))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromForecast("30.1"))
        assertEquals(OieSeverity.MODERATE, OieSeverity.fromForecast("100"))
        assertEquals(OieSeverity.HIGH, OieSeverity.fromForecast("100.1"))
        assertEquals(OieSeverity.HIGH, OieSeverity.fromForecast("150"))
        assertEquals(OieSeverity.HIGH, OieSeverity.fromForecast("10000"))
        assertEquals(OieSeverity.NONE, OieSeverity.fromForecast("-5"))
        assertEquals(OieSeverity.NONE, OieSeverity.fromForecast("abc"))
        assertEquals(OieSeverity.NONE, OieSeverity.fromForecast("NaN"))
    }
}
