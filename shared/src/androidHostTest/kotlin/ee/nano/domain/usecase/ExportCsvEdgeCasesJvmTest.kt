package ee.nano.domain.usecase

import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PollenMeasurement
import ee.nano.util.AppLanguage
import ee.nano.domain.enum.PollenIndicator
import ee.nano.testsupport.ExportCsv
import kotlin.test.Test
import kotlin.test.assertEquals
import java.util.Locale

class ExportCsvEdgeCasesJvmTest {

    @Test
    fun `a value under 0_5 keeps one decimal, at least 0_1, with a dot whatever the default locale`() {
        val cases = listOf(
            "0.3" to "0.3",
            "0,3" to "0.3",
            "0.04" to "0.1",
            "0.25" to "0.3",
            "0.35" to "0.4",
            "0.45" to "0.5",
            "0.46" to "0.5",
            "0.05" to "0.1",
            "1e-7" to "0.1",
            "0.5" to "1",
            "12.4" to "12",
            "0.0" to "",
            "-0.3" to "",
            "-3" to "",
            "NaN" to "",
            "Infinity" to ""
        )
        val default = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
        try {
            cases.forEach { (value, expected) ->
                val csv = ExportCsvUseCase().invoke(
                    input = ExportInput(
                        measurements = listOf(
                            PollenMeasurement(measured = "2026-06-21T08:00:00Z", value = value, station = 1, indicator = PollenIndicator.BIRCH.id)
                        ),
                        selectedIndicatorIds = setOf(PollenIndicator.BIRCH.id),
                        people = emptyList(),
                        dateRange = DateRange.of("2026-06-21", "2026-06-21")
                    ),
                    lang = AppLanguage.EN
                )
                assertEquals(expected, ExportCsv.parse(csv).cell("2026-06-21", "Birch"), "value \"$value\"")
                assertEquals("21.06.2026,,Measured,$expected", csv.lines()[1], "value \"$value\"")
            }
        } finally {
            Locale.setDefault(default)
        }
    }
}
