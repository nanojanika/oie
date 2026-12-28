package ee.nano.domain.enum

import ee.nano.testsupport.assertEachRow
import kotlin.test.Test
import kotlin.test.assertEquals

class PollenSeverityTest {

    enum class Source { MEASURED, FORECAST, DAY_TOTAL }

    data class Case(val source: Source, val value: Float?, val indicator: PollenIndicator?, val expected: PollenSeverity) {
        override fun toString() = "${source.name.lowercase()} ${indicator?.name ?: "generic"} $value is $expected"
    }

    @Test
    fun `the value falls in its band`() {
        assertEachRow(cases(), { it.toString() }) { case ->
            val value = case.value
            val actual = when (case.source) {
                Source.MEASURED -> PollenSeverity.fromMeasured(value, case.indicator)
                Source.FORECAST -> PollenSeverity.fromForecast(requireNotNull(value), case.indicator)
                Source.DAY_TOTAL -> PollenSeverity.fromDayTotal(requireNotNull(value).toInt())
            }
            assertEquals(case.expected, actual)
        }
    }

    companion object {
        private fun measured(indicator: PollenIndicator?, vararg rows: Pair<Float?, PollenSeverity>) =
            rows.map { (value, expected) -> Case(Source.MEASURED, value, indicator, expected) }

        private fun total(vararg rows: Pair<Float?, PollenSeverity>) =
            rows.map { (value, expected) -> Case(Source.DAY_TOTAL, value, null, expected) }

        fun cases(): List<Case> = listOf(
            measured(
                PollenIndicator.JUNIPER,
                0f to PollenSeverity.NONE,
                9.9f to PollenSeverity.LOW,
                10.0f to PollenSeverity.MODERATE,
                80.0f to PollenSeverity.MODERATE,
                80.1f to PollenSeverity.HIGH
            ),
            measured(
                PollenIndicator.BIRCH,
                -1f to PollenSeverity.NONE,
                9.9f to PollenSeverity.LOW,
                10.0f to PollenSeverity.MODERATE,
                100.0f to PollenSeverity.MODERATE,
                100.1f to PollenSeverity.HIGH
            ),
            measured(
                PollenIndicator.GRASS,
                5.0f to PollenSeverity.LOW,
                10.0f to PollenSeverity.MODERATE,
                30.0f to PollenSeverity.MODERATE,
                30.1f to PollenSeverity.HIGH
            ),
            measured(
                PollenIndicator.GOOSEFOOT,
                6.9f to PollenSeverity.LOW,
                7.0f to PollenSeverity.MODERATE,
                10.0f to PollenSeverity.MODERATE,
                10.1f to PollenSeverity.HIGH
            ),
            measured(
                PollenIndicator.ALTERNARIA,
                19.9f to PollenSeverity.LOW,
                20.0f to PollenSeverity.MODERATE,
                100.0f to PollenSeverity.MODERATE,
                100.1f to PollenSeverity.HIGH
            ),
            measured(
                null,
                null to PollenSeverity.NONE,
                0f to PollenSeverity.NONE,
                9.9f to PollenSeverity.LOW,
                15f to PollenSeverity.MODERATE,
                100.0f to PollenSeverity.MODERATE,
                100.1f to PollenSeverity.HIGH
            ),
            listOf(
                Case(Source.FORECAST, 45f, PollenIndicator.GRASS, PollenSeverity.HIGH),
                Case(Source.FORECAST, 15f, PollenIndicator.GOOSEFOOT, PollenSeverity.HIGH),
                Case(Source.FORECAST, 15f, null, PollenSeverity.MODERATE),
            ),
            listOf(
                0f to PollenSeverity.NONE,
                9.9f to PollenSeverity.LOW,
                100f to PollenSeverity.MODERATE,
                100.1f to PollenSeverity.HIGH
            ).map { (value, expected) -> Case(Source.FORECAST, value, null, expected) },
            total(
                0f to PollenSeverity.NONE, 5f to PollenSeverity.LOW, 9f to PollenSeverity.LOW, 10f to PollenSeverity.MODERATE,
                31f to PollenSeverity.MODERATE, 100f to PollenSeverity.MODERATE, 101f to PollenSeverity.HIGH,
                150f to PollenSeverity.HIGH, 10000f to PollenSeverity.HIGH, -5f to PollenSeverity.NONE
            ),
        ).flatten()
    }
}

class PollenSeverityForecastParityTest {

    @Test
    fun `a forecast value takes the measured band`() {
        assertEachRow(cases(), { (indicator, value) -> "$indicator $value" }) { (indicator, value) ->
            assertEquals(PollenSeverity.fromMeasured(value, indicator), PollenSeverity.fromForecast(value, indicator))
        }
    }

    companion object {
        fun cases(): List<Pair<PollenIndicator, Float>> = PollenIndicator.entries.flatMap { indicator ->
            listOf(0f, 6.9f, 9.9f, 15f, 30f, 80.1f, 100.1f, 500f).map { indicator to it }
        }
    }
}
