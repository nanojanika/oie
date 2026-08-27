package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationTakenFact
import ee.nano.domain.model.PersonExportBlock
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
                medicationPeriods = emptyList(),
                stationName = "Tallinn",
                defaultPersonName = "Mari"
            ),
            lang = AppLanguage.EN
        )

        assertTrue(csv.contains("Birch"))
        assertTrue(csv.lineSequence().first().contains("Mari - Symptom"))
        assertFalse(csv.contains("source"))
        assertFalse(csv.contains("generatedAt"))
        assertFalse(csv.contains("modelRunAt"))
        assertFalse(csv.contains("validFrom"))
        assertFalse(csv.contains("validTo"))
        assertFalse(csv.contains("thresholdVersion"))
        assertFalse(csv.contains("locationId"))
    }

    @Test
    fun `single person headers identify the active person and selected measured ids only`() {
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
                medicationPeriods = emptyList(),
                stationName = "Tallinn",
                people = listOf(PersonExportBlock(displayName = "Mari")),
                dateRange = DateRange.of("2026-06-21", "2026-06-21")
            ),
            lang = AppLanguage.EN
        )

        val header = csv.lineSequence().first()
        assertEquals(
            "Date,Station,Alternaria,Goosefoot,Mari - Symptom,Mari - Well-being,Mari - Symptoms,Mari - Allergens,Mari - Medication periods,Mari - Medication taken",
            header
        )
        assertFalse(header.contains("Ragweed"))
        assertFalse(header.contains("Olive"))
        assertFalse(header.contains("Forecast"))
    }

    @Test
    fun `multi person csv groups person scoped columns by display name`() {
        val csv = ExportCsvUseCase().invoke(
            input = ExportCsvUseCase.Input(
                measurements = listOf(
                    OieMeasurement(
                        measured = "2026-06-21T08:00:00Z",
                        value = "7",
                        station = 23,
                        indicator = OieIndicator.BIRCH.id
                    )
                ),
                selectedIndicatorIds = setOf(OieIndicator.BIRCH.id),
                symptomMarkedDates = emptySet(),
                symptomSeverityByDate = emptyMap(),
                medicationPeriods = emptyList(),
                stationName = "Tallinn",
                dateRange = DateRange.of("2026-06-21", "2026-06-21"),
                people = listOf(
                    PersonExportBlock(displayName = "Parent", symptomMarkedDates = setOf("2026-06-21")),
                    PersonExportBlock(displayName = "Child", allergensByDate = mapOf("2026-06-21" to listOf(AllergenEvent("Cat", 4))))
                )
            ),
            lang = AppLanguage.EN
        )

        val header = csv.lineSequence().first()
        assertTrue(header.contains("Parent - Symptom"))
        assertTrue(header.contains("Child - Allergens"))
        assertTrue(csv.contains("Cat (4/5)"))
    }

    @Test
    fun `medication periods and taken logs are separate facts`() {
        val csv = ExportCsvUseCase().invoke(
            input = ExportCsvUseCase.Input(
                measurements = emptyList(),
                selectedIndicatorIds = emptySet(),
                symptomMarkedDates = emptySet(),
                symptomSeverityByDate = emptyMap(),
                medicationPeriods = emptyList(),
                dateRange = DateRange.of("2026-06-21", "2026-06-21"),
                people = listOf(
                    PersonExportBlock(
                        displayName = "Mari",
                        medicationPeriods = listOf(
                            MedicationPeriodDisplay(
                                medicationName = "Cetirizine",
                                category = MedicationCategory.ANTIHISTAMINE,
                                startDate = "2026-06-20",
                                endDate = null,
                                status = MedicationStatus.ACTIVE
                            )
                        ),
                        medicationTakenLogs = listOf(MedicationTakenFact("2026-06-21", "Cetirizine"))
                    )
                )
            ),
            lang = AppLanguage.EN
        )

        val header = csv.lineSequence().first()
        val row = csv.lineSequence().drop(1).first()
        assertTrue(header.contains("Mari - Medication periods"))
        assertTrue(header.contains("Mari - Medication taken"))
        assertTrue(row.contains("Cetirizine 2026-06-20-ongoing Active"))
        assertTrue(row.endsWith("Cetirizine"))
    }

    @Test
    fun `csv escapes commas semicolons quotes and line breaks`() {
        val csv = ExportCsvUseCase().invoke(
            input = ExportCsvUseCase.Input(
                measurements = emptyList(),
                selectedIndicatorIds = emptySet(),
                symptomMarkedDates = emptySet(),
                symptomSeverityByDate = emptyMap(),
                medicationPeriods = emptyList(),
                dateRange = DateRange.of("2026-06-21", "2026-06-21"),
                people = listOf(
                    PersonExportBlock(
                        displayName = "Mari",
                        symptomsByDate = mapOf("2026-06-21" to listOf("Runny, nose", "Quote \"test\"", "Line\nbreak")),
                        allergensByDate = mapOf("2026-06-21" to listOf(AllergenEvent("Dust; mite", 5)))
                    )
                )
            ),
            lang = AppLanguage.EN
        )

        assertTrue(csv.contains("\"Runny, nose; Quote \"\"test\"\"; Line\nbreak\""))
        assertTrue(csv.contains("\"Dust; mite (5/5)\""))
    }

    @Test
    fun `complete range includes leap day in chronological order`() {
        val csv = exportDates(DateRange.of("2028-02-28", "2028-03-01"))

        assertEquals(
            listOf("28.02.2028", "29.02.2028", "01.03.2028"),
            csvDataDates(csv)
        )
    }

    @Test
    fun `invalid range uses sorted fallback dates`() {
        val csv = exportDates(
            dateRange = DateRange("2028-02-30", "2028-03-01"),
            fallbackDates = linkedSetOf("2028-03-02", "2028-02-28")
        )

        assertEquals(listOf("28.02.2028", "02.03.2028"), csvDataDates(csv))
    }

    @Test
    fun `reversed direct range uses sorted fallback dates`() {
        val csv = exportDates(
            dateRange = DateRange("2028-03-01", "2028-02-28"),
            fallbackDates = linkedSetOf("2028-03-02", "2028-02-28")
        )

        assertEquals(listOf("28.02.2028", "02.03.2028"), csvDataDates(csv))
    }

    @Test
    fun `filename preview includes person scope and date range`() {
        assertEquals(
            "oie-export-mari-2026-06-01-2026-06-30.csv",
            ExportCsvUseCase.suggestFileName(DateRange.of("2026-06-01", "2026-06-30"), listOf("Mari"))
        )
        assertEquals(
            "oie-export-2-people-2026-06-01-2026-06-30.csv",
            ExportCsvUseCase.suggestFileName(DateRange.of("2026-06-01", "2026-06-30"), listOf("Mari", "Kati"))
        )
    }

    private fun exportDates(dateRange: DateRange, fallbackDates: Set<String> = emptySet()): String =
        ExportCsvUseCase().invoke(
            input = ExportCsvUseCase.Input(
                measurements = emptyList(),
                selectedIndicatorIds = emptySet(),
                symptomMarkedDates = fallbackDates,
                symptomSeverityByDate = emptyMap(),
                medicationPeriods = emptyList(),
                dateRange = dateRange
            ),
            lang = AppLanguage.EN
        )

    private fun csvDataDates(csv: String): List<String> = csv.lineSequence()
        .drop(1)
        .filter(String::isNotEmpty)
        .map { it.substringBefore(',') }
        .toList()
}
