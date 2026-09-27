package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.OieMeasurement
import ee.nano.util.AppLanguage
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
            symptomMarkedDates = emptySet(),
            symptomSeverityByDate = emptyMap(),
            medicationPeriods = emptyList(),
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
}
