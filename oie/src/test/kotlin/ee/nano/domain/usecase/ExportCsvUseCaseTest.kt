package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.OieMeasurement
import ee.nano.util.AppLanguage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportCsvUseCaseTest {

    @Test
    fun `csv export remains measured only and excludes forecast fields`() {
        val csv = ExportCsvUseCase().invoke(
            input = ExportCsvUseCase.Input(
                measurements = listOf(
                    OieMeasurement(
                        measured = "2026-06-21T08:00:00Z",
                        value = "42",
                        station = 23,
                        indicator = OieIndicator.BIRCH.id
                    )
                ),
                selectedIndicatorIds = setOf(OieIndicator.BIRCH.id),
                symptomMarkedDates = emptySet(),
                symptomSeverityByDate = emptyMap(),
                medicationPeriods = emptyList()
            ),
            lang = AppLanguage.EN
        )

        assertTrue(csv.contains("Birch"))
        assertFalse(csv.contains("SILAM"))
        assertFalse(csv.contains("source"))
        assertFalse(csv.contains("generatedAt"))
        assertFalse(csv.contains("modelRunAt"))
        assertFalse(csv.contains("validFrom"))
        assertFalse(csv.contains("validTo"))
        assertFalse(csv.contains("thresholdVersion"))
        assertFalse(csv.contains("locationId"))
    }
}
