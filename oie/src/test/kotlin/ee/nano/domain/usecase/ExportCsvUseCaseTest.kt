package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.OieIndicator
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
    fun `the export starts with one utf-8 byte order mark before the header`() {
        val csv = useCase(
            ExportInput(
                measurements = emptyList(),
                selectedIndicatorIds = emptySet(),
                people = listOf(PersonExportBlock(displayName = "Õie")),
                dateRange = DateRange(startIso = "2026-07-20", endIso = "2026-07-20"),
                stationName = "Tallinn"
            ),
            AppLanguage.ET
        )

        val bytes = csv.toByteArray(Charsets.UTF_8)
        assertEquals(listOf(0xEF, 0xBB, 0xBF), bytes.take(3).map { it.toInt() and 0xFF })
        assertEquals(1, csv.count { it == '\uFEFF' })
        assertTrue(csv.removePrefix(ExportCsvUseCase.UTF8_BOM).startsWith("Kuupäev,"))
    }

    @Test
    fun `the symptom cell prints the 1-5 feeling, and Yes alone for a symptom day with no rated feeling`() {
        val person = PersonExportBlock(
            displayName = "Mari",
            symptomDates = setOf("2026-07-20", "2026-07-21"),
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

    @Test
    fun `a feeling without its symptom date still prints Yes with the feeling`() {
        val person = PersonExportBlock(displayName = "Mari", symptomSeverityByDate = mapOf("2026-07-20" to 2))
        val csv = useCase(
            ExportInput(
                measurements = emptyList(),
                selectedIndicatorIds = emptySet(),
                people = listOf(person),
                dateRange = DateRange(startIso = "2026-07-20", endIso = "2026-07-21"),
                stationName = "Tallinn"
            ),
            AppLanguage.EN
        )

        val symptomCells = csv.lines().drop(1).filter { it.isNotBlank() }.map { it.split(",")[3] }
        assertEquals(listOf("Yes (2/5)", "No"), symptomCells)
    }

    @Test
    fun `a custom medication is exported as typed and a predefined one translated`() {
        val name = "Loratadiiin (Claritin)"
        fun period(isCustom: Boolean) = MedicationPeriodDisplay(
            name, MedicationCategory.ANTIHISTAMINE, "2026-07-20", "2026-07-20", MedicationStatus.ACTIVE, isCustom = isCustom
        )
        fun person(isCustom: Boolean) = PersonExportBlock(
            displayName = "Mari",
            medicationPeriods = listOf(period(isCustom)),
            medicationTakenLogs = listOf(MedicationTakenFact("2026-07-20", name, isCustom = isCustom))
        )
        fun csv(isCustom: Boolean) = useCase(
            ExportInput(
                measurements = emptyList(),
                selectedIndicatorIds = emptySet(),
                people = listOf(person(isCustom)),
                dateRange = DateRange(startIso = "2026-07-20", endIso = "2026-07-20"),
                stationName = "Tallinn"
            ),
            AppLanguage.EN
        )

        val custom = csv(isCustom = true)
        assertEquals(2, Regex(Regex.escape(name)).findAll(custom).count())
        assertFalse(custom.contains("Loratadine"))
        val predefined = csv(isCustom = false)
        assertEquals(2, Regex(Regex.escape("Loratadine (Claritin)")).findAll(predefined).count())
        assertFalse(predefined.contains(name))
    }
}
