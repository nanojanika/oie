package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationTakenFact
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.PollenMeasurement
import ee.nano.testsupport.ExpectedExports
import ee.nano.util.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals

class ExportCsvGoldenFileTest {

    @Test
    fun `one person with no records matches the single-person baseline`() {
        assertMatchesGolden(
            "pollen_baseline_single.csv",
            ExportInput(
                measurements = BIRCH_12,
                selectedIndicatorIds = setOf(PollenIndicator.BIRCH.id),
                stationName = "Tallinn",
                people = listOf(PersonExportBlock(displayName = "Mari")),
                dateRange = DateRange.of("2026-06-21", "2026-06-21")
            ),
            AppLanguage.EN
        )
    }

    @Test
    fun `two people with no records match the multi-person baseline`() {
        assertMatchesGolden(
            "pollen_baseline_multi.csv",
            ExportInput(
                measurements = BIRCH_12,
                selectedIndicatorIds = setOf(PollenIndicator.BIRCH.id),
                stationName = "Tallinn",
                people = listOf(PersonExportBlock(displayName = "Parent"), PersonExportBlock(displayName = "Child")),
                dateRange = DateRange.of("2026-06-21", "2026-06-21")
            ),
            AppLanguage.EN
        )
    }

    @Test
    fun `a person with every kind of record matches the full baseline in Estonian`() {
        val kai = PersonExportBlock(
            displayName = "Kai",
            symptomDates = setOf("2026-06-21", "2026-06-22"),
            symptomSeverityByDate = mapOf("2026-06-21" to 4, "2026-06-22" to 2),
            markedDayDates = setOf("2026-06-23"),
            dayMarkNotesByDate = mapOf("2026-06-23" to "Õhtul hullem, köha", "2026-06-22" to "ainult märkus"),
            symptomsByDate = mapOf("2026-06-21" to listOf("Aevastamine", "Nohu, tugev"), "2026-06-22" to listOf("Köha")),
            allergensByDate = mapOf("2026-06-21" to listOf(AllergenEvent("Kass", 3), AllergenEvent("Tolm \"kodu\"", 1))),
            quickMarksByDate = mapOf("2026-06-22" to listOf("🤧 Hommik", "😴 14:00")),
            medicationPeriods = listOf(
                MedicationPeriodDisplay(
                    medicationName = "Tsetirisiin (Zyrtec)",
                    category = MedicationCategory.ANTIHISTAMINE,
                    startDate = "2026-06-20",
                    endDate = "2026-06-30",
                    status = MedicationStatus.ACTIVE,
                    isCustom = false
                )
            ),
            medicationTakenLogs = listOf(MedicationTakenFact("2026-06-21", "Tsetirisiin (Zyrtec)", isCustom = false)),
            stationIdsByDate = mapOf("2026-06-21" to setOf(23), "2026-06-22" to setOf(23, 25), "2026-06-23" to setOf(23))
        )
        assertMatchesGolden(
            "pollen_baseline_full_et.csv",
            ExportInput(
                measurements = BIRCH_12 + listOf(
                    PollenMeasurement(measured = "2026-06-22T08:00:00Z", value = "41", station = 23, indicator = PollenIndicator.BIRCH.id),
                    PollenMeasurement(measured = "2026-06-22T08:00:00Z", value = "0", station = 23, indicator = PollenIndicator.GRASS.id)
                ),
                selectedIndicatorIds = setOf(PollenIndicator.BIRCH.id, PollenIndicator.GRASS.id),
                stationName = "Tallinn",
                people = listOf(kai),
                dateRange = DateRange.of("2026-06-21", "2026-06-23")
            ),
            AppLanguage.ET
        )
    }

    private fun assertMatchesGolden(name: String, input: ExportInput, lang: AppLanguage) {
        val actual = ExportCsvUseCase().invoke(input, lang = lang)

        val golden = ExpectedExports.text(name)
        val difference = firstDifference(golden, actual)?.let { " at character $it" }.orEmpty()
        assertEquals(
            golden,
            actual,
            "Export changed$difference. If intended, review shared/build/generated_test_baselines/$name from the JVM run " +
                "(ExportCsvGoldenFileJvmTest), copy it to shared/src/commonTest/resources/expected_exports/$name and regenerate ExpectedExports"
        )
    }

    private fun firstDifference(expected: String, actual: String): Int? {
        val shared = minOf(expected.length, actual.length)
        for (i in 0 until shared) if (expected[i] != actual[i]) return i
        return shared.takeIf { expected.length != actual.length }
    }

    private companion object {
        val BIRCH_12 = listOf(
            PollenMeasurement(measured = "2026-06-21T08:00:00Z", value = "12", station = 23, indicator = PollenIndicator.BIRCH.id)
        )
    }
}
