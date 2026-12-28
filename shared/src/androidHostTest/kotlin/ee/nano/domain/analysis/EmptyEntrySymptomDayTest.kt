package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.EffectivenessEvidence
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.Result
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.ExportInput
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.testsupport.invoke
import ee.nano.domain.usecase.PersonRecords
import ee.nano.util.AppLanguage
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class EmptyEntrySymptomDayTest {

    private val birch = PollenIndicator.BIRCH.id
    private val tallinn = PollenStation.TALLINN
    private val day = "2026-06-03"
    private val days = listOf("2026-06-01", "2026-06-02", day, "2026-06-04", "2026-06-05")
    private val period = days.first()..days.last()
    private val sneeze = SymptomRecord(id = SNEEZING, nameEt = "Aevastamine", icon = "🤧")
    private val pollen = days.map {
        PollenMeasurement(measured = it, value = "50", station = tallinn.id, indicator = birch)
    }

    private val emptyEntry = DiaryEntryWithDetails(
        DiaryEntry(id = 1, date = day, notes = "märkus", stationId = tallinn.id),
        emptyList(),
        emptyList()
    )
    private val entryWithSymptom = emptyEntry.copy(symptoms = listOf(DiarySymptom(1, SNEEZING, 3)))
    private val dayMark = SymptomMark(id = 1, date = day, stationId = tallinn.id)

    @Test
    fun `an entry with no symptom is not a symptom day in the analysis or in the csv`() = runTest {
        val seen = see(PersonRecords(diaryDetails = listOf(emptyEntry)))

        assertEquals("Ei", seen.csvSymptomCell)
        assertEquals("Ei", seen.csvMarkCell)
        seen.assertAnalysisAgreesWithCsv()
        assertEquals(0, seen.totalSymptomDays)
        assertEquals(1, seen.totalEntries, "the entry itself stays in the analysed records")
    }

    @Test
    fun `an entry with one symptom is a symptom day in the analysis and in the csv`() = runTest {
        val seen = see(PersonRecords(diaryDetails = listOf(entryWithSymptom)))

        assertEquals("Jah (3/5)", seen.csvSymptomCell)
        assertEquals("Ei", seen.csvMarkCell)
        seen.assertAnalysisAgreesWithCsv()
        assertEquals(1, seen.totalSymptomDays)
    }

    @Test
    fun `a day with only a day mark is a marked day and not a symptom day in the analysis and in the csv`() = runTest {
        val seen = see(PersonRecords(symptomMarks = listOf(dayMark)))

        assertEquals("Ei", seen.csvSymptomCell)
        assertEquals("Jah", seen.csvMarkCell)
        seen.assertAnalysisAgreesWithCsv()
        assertEquals(1, seen.totalSymptomDays, "a day mark keeps counting in the days total")
    }

    @Test
    fun `a day with a symptom and a day mark is both in the analysis and in the csv and counts once`() = runTest {
        val seen = see(PersonRecords(symptomMarks = listOf(dayMark), diaryDetails = listOf(entryWithSymptom)))

        assertEquals("Jah (3/5)", seen.csvSymptomCell)
        assertEquals("Jah", seen.csvMarkCell)
        seen.assertAnalysisAgreesWithCsv()
        assertEquals(1, seen.totalSymptomDays)
    }

    @Test
    fun `an entry with no symptom on a marked day leaves the day a marked day only`() = runTest {
        val seen = see(PersonRecords(symptomMarks = listOf(dayMark), diaryDetails = listOf(emptyEntry)))

        assertEquals("Ei", seen.csvSymptomCell)
        assertEquals("Jah", seen.csvMarkCell)
        seen.assertAnalysisAgreesWithCsv()
        assertEquals(1, seen.totalSymptomDays)
    }

    private class Seen(
        val csvSymptomCell: String,
        val csvMarkCell: String,
        val totalSymptomDays: Int,
        val totalEntries: Int,
        val allergyOverlapCount: Int,
        val markedDayCount: Int,
        val timelineHasSymptoms: Boolean,
        val timelineHasMarkedDay: Boolean,
        val comparisonSymptomDays: Int,
        val comparisonPollenDays: Int
    ) {
        fun assertAnalysisAgreesWithCsv() {
            val csvSymptomDay = csvSymptomCell.startsWith("Jah")
            val csvMarkedDay = csvMarkCell == "Jah"
            assertEquals(if (csvSymptomDay) 1 else 0, allergyOverlapCount, "overlap calculation")
            assertEquals(csvSymptomDay, timelineHasSymptoms, "timeline symptom day")
            assertEquals(if (csvSymptomDay) 1 else 0, comparisonSymptomDays, "medication comparison")
            assertEquals(5, comparisonPollenDays)
            assertEquals(if (csvMarkedDay) 1 else 0, markedDayCount, "marked day count")
            assertEquals(csvMarkedDay, timelineHasMarkedDay, "timeline marked day")
            assertEquals(if (csvSymptomDay || csvMarkedDay) 1 else 0, totalSymptomDays, "days with symptoms total")
        }
    }

    private suspend fun see(records: PersonRecords): Seen {
        val catalogue = SyncedSymptomCatalogue(listOf(sneeze), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        val block = records.toExportBlock(
            "Mari",
            period,
            today = days.last(),
            catalogue = catalogue,
            monitoredSymptomIds = emptySet(),
            lang = AppLanguage.ET
        )
        val csv = ExportCsvUseCase()(
            ExportInput(
                measurements = emptyList(),
                selectedIndicatorIds = emptySet(),
                people = listOf(block),
                dateRange = DateRange(startIso = day, endIso = day),
                stationName = "Tallinn"
            ),
            AppLanguage.ET
        )
        val lines = csv.removePrefix(ExportCsvUseCase.UTF8_BOM).lines().filter { it.isNotBlank() }
        val header = lines[0].split(",")
        val row = lines[1].split(",")

        val evidence = records.toEffectivenessEvidence(period, catalogue)
        val overlaps = CorrelationAnalyzer.analyze(
            entries = evidence.diaryEntries,
            symptomMarks = evidence.symptomMarks.map { DatedStation(it.date, PollenStation.fromIdOrDefault(it.stationId)) },
            allDiarySymptoms = evidence.diarySymptoms,
            symptoms = evidence.symptomRecords,
            allergens = emptyList(),
            pollenByStation = mapOf(tallinn to pollen),
            startIso = days.first(),
            endIso = days.last()
        )
        val analysis = comparison(evidence)
        val timelineDay = analysis.timeline.single { it.date == day }
        val stats = analysis.pollenComparisons.single { it.indicator == PollenIndicator.BIRCH }.evidence.nonMedicationStats

        return Seen(
            csvSymptomCell = row[header.indexOf("Mari - Sümptom")],
            csvMarkCell = row[header.indexOf("Mari - Päevamärge")],
            totalSymptomDays = overlaps.totalSymptomDays,
            totalEntries = overlaps.totalEntries,
            allergyOverlapCount = overlaps.allergyImpacts.single { it.indicatorId == birch }.overlapCount,
            markedDayCount = overlaps.markedDayCount,
            timelineHasSymptoms = timelineDay.hasSymptoms,
            timelineHasMarkedDay = timelineDay.hasMarkedDay,
            comparisonSymptomDays = stats.numerator,
            comparisonPollenDays = stats.denominator
        )
    }

    private suspend fun comparison(evidence: EffectivenessEvidence): EffectivenessAnalysis {
        val pollenRepository = mockk<IPollenRepository>()
        val evidenceRepository = mockk<IEffectivenessEvidenceRepository>()
        coEvery { pollenRepository.getPollenData(any(), any()) } returns pollen
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(evidence)
        val result = GetEffectivenessTimelineUseCase(pollenRepository, evidenceRepository)(
            days.first(),
            days.last(),
            PersonTarget.Self
        )
        return (result as Result.Success).data
    }

    private companion object {
        const val SNEEZING = 7L
    }
}
