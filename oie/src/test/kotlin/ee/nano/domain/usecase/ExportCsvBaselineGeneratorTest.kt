package ee.nano.domain.usecase

import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.util.AppLanguage
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Paths

class ExportCsvBaselineGeneratorTest {

    @Test
    fun `generate export baselines`() {
        val measurements = listOf(
            OieMeasurement(measured = "2026-06-21T08:00:00Z", value = "12", station = 23, indicator = OieIndicator.BIRCH.id)
        )
        val person = PersonExportBlock(displayName = "Mari")

        val input = ExportInput(
            measurements = measurements,
            selectedIndicatorIds = setOf(OieIndicator.BIRCH.id),
            symptomMarkedDates = setOf("2026-06-21"),
            symptomSeverityByDate = mapOf("2026-06-21" to 5),
            medicationPeriods = emptyList(),
            stationName = "Tallinn",
            people = listOf(person),
            dateRange = DateRange.of("2026-06-21", "2026-06-21")
        )

        val csv = ExportCsvUseCase().invoke(input, lang = AppLanguage.EN)
        val baseDir = Paths.get(System.getProperty("user.dir"), "generated_test_baselines").toAbsolutePath()
        if (!Files.exists(baseDir)) Files.createDirectories(baseDir)
        val outPath = baseDir.resolve("oie_baseline_single.csv")
        Files.write(outPath, csv.toByteArray())

        val inputMulti = ExportInput(
            measurements = measurements,
            selectedIndicatorIds = setOf(OieIndicator.BIRCH.id),
            symptomMarkedDates = emptySet(),
            symptomSeverityByDate = emptyMap(),
            medicationPeriods = emptyList(),
            stationName = "Tallinn",
            people = listOf(PersonExportBlock(displayName = "Parent"), PersonExportBlock(displayName = "Child")),
            dateRange = DateRange.of("2026-06-21", "2026-06-21")
        )
        val csvMulti = ExportCsvUseCase().invoke(inputMulti, lang = AppLanguage.EN)
        val outPath2 = baseDir.resolve("oie_baseline_multi.csv")
        Files.write(outPath2, csvMulti.toByteArray())
    }
}
