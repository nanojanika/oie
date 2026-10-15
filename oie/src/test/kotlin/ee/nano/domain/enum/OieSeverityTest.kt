package ee.nano.domain.enum

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class OieSeverityTest(private val case: Case) {

    enum class Source { MEASURED, FORECAST, DAY_TOTAL }

    data class Case(val source: Source, val value: Float?, val indicator: OieIndicator?, val expected: OieSeverity) {
        override fun toString() = "${source.name.lowercase()} ${indicator?.name ?: "generic"} $value is $expected"
    }

    @Test
    fun `the value falls in its band`() {
        val value = case.value
        val actual = when (case.source) {
            Source.MEASURED -> OieSeverity.fromMeasured(value, case.indicator)
            Source.FORECAST -> OieSeverity.fromForecast(requireNotNull(value), case.indicator)
            Source.DAY_TOTAL -> OieSeverity.fromDayTotal(requireNotNull(value).toInt())
        }
        assertEquals(case.expected, actual)
    }

    companion object {
        private fun measured(indicator: OieIndicator?, vararg rows: Pair<Float?, OieSeverity>) =
            rows.map { (value, expected) -> Case(Source.MEASURED, value, indicator, expected) }

        private fun total(vararg rows: Pair<Float?, OieSeverity>) =
            rows.map { (value, expected) -> Case(Source.DAY_TOTAL, value, null, expected) }

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Case> = listOf(
            measured(OieIndicator.JUNIPER, 0f to OieSeverity.NONE, 9.9f to OieSeverity.LOW, 10.0f to OieSeverity.MODERATE,
                80.0f to OieSeverity.MODERATE, 80.1f to OieSeverity.HIGH),
            measured(OieIndicator.BIRCH, -1f to OieSeverity.NONE, 9.9f to OieSeverity.LOW, 10.0f to OieSeverity.MODERATE,
                100.0f to OieSeverity.MODERATE, 100.1f to OieSeverity.HIGH),
            measured(OieIndicator.GRASS, 5.0f to OieSeverity.LOW, 10.0f to OieSeverity.MODERATE,
                30.0f to OieSeverity.MODERATE, 30.1f to OieSeverity.HIGH),
            measured(OieIndicator.GOOSEFOOT, 6.9f to OieSeverity.LOW, 7.0f to OieSeverity.MODERATE,
                10.0f to OieSeverity.MODERATE, 10.1f to OieSeverity.HIGH),
            measured(OieIndicator.ALTERNARIA, 19.9f to OieSeverity.LOW, 20.0f to OieSeverity.MODERATE,
                100.0f to OieSeverity.MODERATE, 100.1f to OieSeverity.HIGH),
            measured(null, null to OieSeverity.NONE, 0f to OieSeverity.NONE, 9.9f to OieSeverity.LOW,
                15f to OieSeverity.MODERATE, 100.0f to OieSeverity.MODERATE, 100.1f to OieSeverity.HIGH),
            listOf(
                Case(Source.FORECAST, 45f, OieIndicator.GRASS, OieSeverity.HIGH),
                Case(Source.FORECAST, 15f, OieIndicator.GOOSEFOOT, OieSeverity.HIGH),
                Case(Source.FORECAST, 15f, null, OieSeverity.MODERATE),
            ),
            listOf(0f to OieSeverity.NONE, 9.9f to OieSeverity.LOW, 100f to OieSeverity.MODERATE,
                100.1f to OieSeverity.HIGH).map { (value, expected) -> Case(Source.FORECAST, value, null, expected) },
            total(0f to OieSeverity.NONE, 5f to OieSeverity.LOW, 9f to OieSeverity.LOW, 10f to OieSeverity.MODERATE,
                31f to OieSeverity.MODERATE, 100f to OieSeverity.MODERATE, 101f to OieSeverity.HIGH,
                150f to OieSeverity.HIGH, 10000f to OieSeverity.HIGH, -5f to OieSeverity.NONE),
        ).flatten()
    }
}

@RunWith(Parameterized::class)
class OieSeverityForecastParityTest(private val indicator: OieIndicator, private val value: Float) {

    @Test
    fun `a forecast value takes the measured band`() {
        assertEquals(OieSeverity.fromMeasured(value, indicator), OieSeverity.fromForecast(value, indicator))
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0} {1}")
        fun cases(): List<Array<Any>> = OieIndicator.entries.flatMap { indicator ->
            listOf(0f, 6.9f, 9.9f, 15f, 30f, 80.1f, 100.1f, 500f).map { arrayOf<Any>(indicator, it) }
        }
    }
}
