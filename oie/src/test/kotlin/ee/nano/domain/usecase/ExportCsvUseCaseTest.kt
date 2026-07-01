package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.OieMeasurement
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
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

    @Test
    fun `csv headers are measured indicator display names and selected measured ids only`() {
        val csv = ExportCsvUseCase().invoke(
            input = ExportCsvUseCase.Input(
                measurements = listOf(
                    OieMeasurement(
                        measured = "2026-06-21T08:00:00Z",
                        value = "12",
                        station = 23,
                        indicator = OieIndicator.ALTERNARIA.id
                    )
                ),
                selectedIndicatorIds = setOf(OieIndicator.ALTERNARIA.id, OieIndicator.GOOSEFOOT.id),
                symptomMarkedDates = setOf("2026-06-21"),
                symptomSeverityByDate = mapOf("2026-06-21" to 7),
                medicationPeriods = emptyList()
            ),
            lang = AppLanguage.EN
        )

        val header = csv.lineSequence().first()
        assertEquals("Date,Alternaria,Goosefoot,Symptom,Well-being,Symptoms,Allergens,Medication", header)
        assertFalse(header.contains("Ragweed"))
        assertFalse(header.contains("Olive"))
        assertFalse(header.contains("Forecast"))
    }
}
