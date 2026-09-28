package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.OieMeasurement
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportCsvUseCaseTest {

    private val useCase = ExportCsvUseCase()

    @Test
    fun `export includes data source column and correct labels`() {
        val dateMeasured = "2026-07-20"
        val dateForecast = "2026-07-21"
        
        val measurements = listOf(
            OieMeasurement(measured = "$dateMeasured 00:00:00", value = "10", station = 23, indicator = 48, isForecast = false),
            OieMeasurement(measured = "$dateForecast 00:00:00", value = "20", station = 23, indicator = 48, isForecast = true)
        )

        val input = ExportInput(
            measurements = measurements,
            selectedIndicatorIds = setOf(48),
            people = listOf(PersonExportBlock(displayName = "Person")),
            dateRange = DateRange(startIso = dateMeasured, endIso = dateForecast),
            stationName = "Tallinn"
        )

        val csv = useCase(input, AppLanguage.ET)

        assertTrue(csv.contains("Andmete tüüp"))
        
        assertTrue(csv.contains("Mõõdetud"))
        assertTrue(csv.contains("Prognoositud"))
        assertFalse("Forecast rows are never labelled stale", csv.contains("aegunud"))

        val csvEn = useCase(input, AppLanguage.EN)
        assertTrue(csvEn.contains("Measured"))
        assertTrue(csvEn.contains("Forecast"))
        assertFalse(csvEn.contains("Prognosed"))
    }

    @Test
    fun `the symptom cell prints the 1-5 feeling, and Yes alone for a marked day with no rated feeling`() {
        val person = PersonExportBlock(
            displayName = "Mari",
            symptomMarkedDates = setOf("2026-07-20", "2026-07-21"),
            symptomSeverityByDate = mapOf("2026-07-20" to 4)
        )
        val csv = useCase(
            ExportInput(
                measurements = emptyList(),
                selectedIndicatorIds = emptySet(),
                people = listOf(person),
                dateRange = DateRange(startIso = "2026-07-20", endIso = "2026-07-22"),
                stationName = "Tallinn"
            ),
            AppLanguage.EN
        )

        val symptomCells = csv.lines().drop(1).filter { it.isNotBlank() }.map { it.split(",")[3] }
        assertEquals(listOf("Yes (4/5)", "Yes", "No"), symptomCells)
    }
}
