package ee.nano.domain.usecase

import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.PollenMeasurement
import ee.nano.util.AppLanguage
import ee.nano.domain.enum.PollenIndicator
import ee.nano.testsupport.ExportCsv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ExportCsvEdgeCasesTest {

    @Test
    fun `zero and placeholder measurement values are rendered as empty cells`() {
        val csv = ExportCsvUseCase().invoke(
            input = ExportInput(
                measurements = listOf(
                    PollenMeasurement(measured = "2026-06-21T08:00:00Z", value = "0", station = 1, indicator = PollenIndicator.BIRCH.id),
                    PollenMeasurement(measured = "2026-06-21T08:00:00Z", value = "Ei tuvastatud", station = 1, indicator = PollenIndicator.ALTERNARIA.id)
                ),
                selectedIndicatorIds = setOf(PollenIndicator.BIRCH.id, PollenIndicator.ALTERNARIA.id),
                people = listOf(PersonExportBlock(displayName = "Person")),
                dateRange = DateRange.of("2026-06-21", "2026-06-21")
            ),
            lang = AppLanguage.EN
        )

        val parsed = ExportCsv.parse(csv)
        val row = parsed.rows.single()
        assertEquals("header and data row must have the same number of columns", parsed.header.size, row.size)
        assertEquals("", row[parsed.header.indexOf("Birch")])
        assertEquals("", row[parsed.header.indexOf("Alternaria")])
    }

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
                assertEquals("value \"$value\"", expected, ExportCsv.parse(csv).cell("2026-06-21", "Birch"))
                assertEquals("value \"$value\"", "21.06.2026,,Measured,$expected", csv.lines()[1])
            }
        } finally {
            Locale.setDefault(default)
        }
    }

    @Test
    fun `allergens are deduplicated and formatted`() {
        val person = PersonExportBlock(
            displayName = "Test",
            allergensByDate = mapOf("2026-06-21" to listOf(
                AllergenEvent("Cat", 4),
                AllergenEvent("Cat", 4),
                AllergenEvent("Dog", 2)
            ))
        )

        val csv = ExportCsvUseCase().invoke(
            input = ExportInput(
                measurements = emptyList(),
                selectedIndicatorIds = emptySet(),
                people = listOf(person),
                dateRange = DateRange.of("2026-06-21", "2026-06-21")
            ),
            lang = AppLanguage.EN
        )

        assertTrue(csv.contains("Cat (4/5)"))
        assertTrue(csv.contains("Dog (2/5)"))
        val occurrences = csv.split("Cat (4/5)").size - 1
        assertTrue("Cat allergen should appear only once", occurrences == 1)
    }
}
