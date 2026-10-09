package ee.nano.domain.enum

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class OieSeverityTest(private val case: Case) {

    data class Case(val forecast: Boolean, val value: String, val indicator: OieIndicator?, val expected: OieSeverity) {
        override fun toString() = "${if (forecast) "forecast" else "measured"} ${indicator?.name ?: "generic"} $value is $expected"
    }

    @Test
    fun `the value falls in its band`() {
        val actual = if (case.forecast) OieSeverity.fromForecast(case.value, case.indicator)
        else OieSeverity.fromMeasured(case.value, case.indicator)
        assertEquals(case.expected, actual)
    }

    companion object {
        private fun measured(indicator: OieIndicator?, vararg rows: Pair<String, OieSeverity>) =
            rows.map { (value, expected) -> Case(forecast = false, value, indicator, expected) }

        private fun total(vararg rows: Pair<String, OieSeverity>) =
            rows.map { (value, expected) -> Case(forecast = true, value, null, expected) }

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Case> = listOf(
            measured(OieIndicator.JUNIPER, "0" to OieSeverity.NONE, "9.9" to OieSeverity.LOW, "10.0" to OieSeverity.MODERATE,
                "80.0" to OieSeverity.MODERATE, "80.1" to OieSeverity.HIGH),
            measured(OieIndicator.BIRCH, "-1" to OieSeverity.NONE, "9.9" to OieSeverity.LOW, "10.0" to OieSeverity.MODERATE,
                "100.0" to OieSeverity.MODERATE, "100.1" to OieSeverity.HIGH),
            measured(OieIndicator.GRASS, "5.0" to OieSeverity.LOW, "10.0" to OieSeverity.MODERATE,
                "30.0" to OieSeverity.MODERATE, "30.1" to OieSeverity.HIGH),
            measured(OieIndicator.GOOSEFOOT, "6.9" to OieSeverity.LOW, "7.0" to OieSeverity.MODERATE,
                "10.0" to OieSeverity.MODERATE, "10.1" to OieSeverity.HIGH),
            measured(OieIndicator.ALTERNARIA, "19.9" to OieSeverity.LOW, "20.0" to OieSeverity.MODERATE,
                "100.0" to OieSeverity.MODERATE, "100.1" to OieSeverity.HIGH),
            measured(null, "not a number" to OieSeverity.NONE, "0" to OieSeverity.NONE, "9.9" to OieSeverity.LOW,
                "15" to OieSeverity.MODERATE, "100.0" to OieSeverity.MODERATE, "100.1" to OieSeverity.HIGH),
            listOf(
                Case(forecast = true, "45", OieIndicator.GRASS, OieSeverity.HIGH),
                Case(forecast = true, "15", OieIndicator.GOOSEFOOT, OieSeverity.HIGH),
                Case(forecast = true, "15", null, OieSeverity.MODERATE),
            ),
            total("0" to OieSeverity.NONE, "5" to OieSeverity.LOW, "9.9" to OieSeverity.LOW, "10" to OieSeverity.MODERATE,
                "30.1" to OieSeverity.MODERATE, "100" to OieSeverity.MODERATE, "100.1" to OieSeverity.HIGH,
                "150" to OieSeverity.HIGH, "10000" to OieSeverity.HIGH, "-5" to OieSeverity.NONE,
                "abc" to OieSeverity.NONE, "NaN" to OieSeverity.NONE),
        ).flatten()
    }
}

@RunWith(Parameterized::class)
class OieSeverityForecastParityTest(private val indicator: OieIndicator, private val value: String) {

    @Test
    fun `a forecast value takes the measured band`() {
        assertEquals(OieSeverity.fromMeasured(value, indicator), OieSeverity.fromForecast(value, indicator))
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0} {1}")
        fun cases(): List<Array<Any>> = OieIndicator.entries.flatMap { indicator ->
            listOf("0", "6.9", "9.9", "15", "30", "80.1", "100.1", "500").map { arrayOf<Any>(indicator, it) }
        }
    }
}
