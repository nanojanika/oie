package ee.nano.domain.usecase

import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.OieMeasurement
import ee.nano.util.AppLanguage
import ee.nano.domain.enum.OieIndicator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportCsvEdgeCasesTest {

    @Test
    fun `zero and placeholder measurement values are rendered as empty cells`() {
        val csv = ExportCsvUseCase().invoke(
            input = ExportInput(
                measurements = listOf(
                    OieMeasurement(measured = "2026-06-21T08:00:00Z", value = "0", station = 1, indicator = OieIndicator.BIRCH.id),
                    OieMeasurement(measured = "2026-06-21T08:00:00Z", value = "Ei tuvastatud", station = 1, indicator = OieIndicator.ALTERNARIA.id)
                ),
                selectedIndicatorIds = setOf(OieIndicator.BIRCH.id, OieIndicator.ALTERNARIA.id),
                symptomMarkedDates = emptySet(),
                symptomSeverityByDate = emptyMap(),
                medicationPeriods = emptyList(),
                dateRange = DateRange.of("2026-06-21", "2026-06-21")
            ),
            lang = AppLanguage.EN
        )

        val header = csv.lineSequence().first()
        val row = csv.lineSequence().drop(1).first()
        assertTrue("data row should contain consecutive commas for empty indicator values", row.contains(",,") )
        assertEquals(
            "header and data row must have the same number of columns",
            header.split(",").size,
            row.split(",").size
        )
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
                symptomMarkedDates = emptySet(),
                symptomSeverityByDate = emptyMap(),
                medicationPeriods = emptyList(),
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
