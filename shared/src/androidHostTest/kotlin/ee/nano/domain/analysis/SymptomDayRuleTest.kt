package ee.nano.domain.analysis

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.EffectivenessEvidence
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.Result
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.testsupport.invoke
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SymptomDayRuleTest {

    private val birch = PollenIndicator.BIRCH.id
    private val allergenOnly = "2026-06-01"
    private val feelingOnly = "2026-06-02"
    private val empty = "2026-06-03"
    private val markOnly = "2026-06-04"
    private val withSymptom = "2026-06-05"
    private val days = listOf(allergenOnly, feelingOnly, empty, markOnly, withSymptom)

    private val entries = listOf(
        DiaryEntry(id = 1, date = allergenOnly, overallSeverity = 0),
        DiaryEntry(id = 2, date = feelingOnly, overallSeverity = 5),
        DiaryEntry(id = 3, date = empty, overallSeverity = 0),
        DiaryEntry(id = 5, date = withSymptom, overallSeverity = 0)
    )
    private val allergens = listOf(AllergenEntry(diaryEntryId = 1, name = "Kass", category = AllergenCategory.ANIMAL))
    private val diarySymptoms = listOf(DiarySymptom(5, SNEEZING, null))
    private val pollen = days.map(::birchAt)

    @Test
    fun `the shared rule keeps only entries with a selected symptom`() {
        val byDay = symptomDayEntries(entries, diarySymptoms) { it.date }

        assertEquals(setOf(withSymptom), byDay.keys)
        assertEquals(listOf(entries[3]), byDay[withSymptom])
    }

    @Test
    fun `the overlap card counts only an entry with a symptom as an allergy day and a day mark alone as none`() {
        val result = analyze(entries, pollen, marks = listOf(DatedStation(markOnly, PollenStation.TALLINN)))

        assertEquals(2, result.totalSymptomDays, "one entry day with a symptom and one marked day")
        assertEquals(1, result.allergyImpacts.single { it.indicatorId == birch }.overlapCount)
        assertEquals(1, result.markedDayCount)
    }

    @Test
    fun `the medication comparison counts the same days as symptom days`() = runTest {
        val analysis = comparison(
            entries,
            pollen,
            marks = listOf(SymptomMark(date = markOnly, stationId = PollenStation.TALLINN.id))
        )

        val symptomDays = analysis.timeline.filter { it.hasSymptoms }.map { it.date }
        assertEquals(listOf(withSymptom), symptomDays)
        val markDay = analysis.timeline.single { it.date == markOnly }
        assertFalse(markDay.hasSymptoms)
        assertTrue(markDay.hasMarkedDay)
        val stats = analysis.pollenComparisons.single { it.indicator == PollenIndicator.BIRCH }.evidence.nonMedicationStats
        assertEquals(1, stats.numerator)
        assertEquals(5, stats.denominator)
        assertTrue(markOnly !in stats.overlapDates)
    }

    @Test
    fun `a timestamped entry lands on the same Tallinn day on both cards`() = runTest {
        val timestamped = listOf(DiaryEntry(id = 5, date = "2026-06-01T21:30:00Z", stationId = PollenStation.TALLINN.id))
        val onlySecondDay = listOf(birchAt(feelingOnly))

        val overlaps = analyze(timestamped, onlySecondDay, end = feelingOnly)
        assertEquals(1, overlaps.totalSymptomDays)
        assertEquals(1, overlaps.allergyImpacts.single { it.indicatorId == birch }.overlapCount)

        val analysis = comparison(timestamped, onlySecondDay, end = feelingOnly)
        assertEquals(listOf(feelingOnly), analysis.timeline.filter { it.hasSymptoms }.map { it.date })
        val stats = analysis.pollenComparisons.single { it.indicator == PollenIndicator.BIRCH }.evidence.nonMedicationStats
        assertEquals(1, stats.numerator)
    }

    private fun birchAt(day: String) =
        PollenMeasurement(measured = day, value = "50", station = PollenStation.TALLINN.id, indicator = birch)

    private fun analyze(
        entries: List<DiaryEntry>,
        pollen: List<PollenMeasurement>,
        marks: List<DatedStation> = emptyList(),
        end: String = days.last()
    ) = CorrelationAnalyzer.analyze(
        entries = entries,
        symptomMarks = marks,
        allDiarySymptoms = diarySymptoms,
        symptoms = listOf(SymptomRecord(id = SNEEZING, nameEt = "Aevastamine", icon = "🤧")),
        allergens = allergens,
        pollenByStation = mapOf(PollenStation.TALLINN to pollen),
        startIso = days.first(),
        endIso = end
    )

    private suspend fun comparison(
        entries: List<DiaryEntry>,
        pollen: List<PollenMeasurement>,
        marks: List<SymptomMark> = emptyList(),
        end: String = days.last()
    ): EffectivenessAnalysis {
        val pollenRepository = mockk<IPollenRepository>()
        val evidenceRepository = mockk<IEffectivenessEvidenceRepository>()
        coEvery { pollenRepository.getPollenData(any(), any()) } returns pollen
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(
            EffectivenessEvidence(
                diaryEntries = entries,
                symptomMarks = marks,
                diarySymptoms = diarySymptoms,
                medicationEntries = emptyList(),
                symptomRecords = emptyList(),
                medicationRecords = emptyList()
            )
        )
        val result = GetEffectivenessTimelineUseCase(pollenRepository, evidenceRepository)(
            days.first(),
            end,
            PersonTarget.Self
        )
        return (result as Result.Success).data
    }

    private companion object {
        const val SNEEZING = 7L
    }
}
