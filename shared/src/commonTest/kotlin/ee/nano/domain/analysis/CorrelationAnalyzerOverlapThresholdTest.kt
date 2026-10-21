package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SymptomRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CorrelationAnalyzerOverlapThresholdTest {

    private companion object {
        const val SNEEZING = 101L
    }

    private val birch = PollenIndicator.BIRCH.id
    private val day1 = "2026-06-01"
    private val day2 = "2026-06-02"
    private val station = PollenStation.TALLINN
    private val sneezing = SymptomRecord(id = SNEEZING, nameEt = "Aevastamine", icon = "🤧")

    @Test
    fun `the threshold is one - a product decision lock`() {
        assertEquals(1.0f, CorrelationAnalyzer.OVERLAP_THRESHOLD, absoluteTolerance = 0f)
    }

    @Test
    fun `a 0_4 reading counts for neither marked days nor allergy days`() {
        assertCountsForNothing(analyzeOneDay("0.4"))
    }

    @Test
    fun `a 0_99 reading just below the threshold counts for nothing`() {
        assertCountsForNothing(analyzeOneDay("0.99"))
    }

    @Test
    fun `a non-finite reading counts for nothing`() {
        assertCountsForNothing(analyzeOneDay("Infinity"))
        assertCountsForNothing(analyzeOneDay("NaN"))
    }

    @Test
    fun `a 1_0 reading counts for both marked days and allergy days`() {
        val result = analyzeOneDay("1.0")

        assertEquals(1, result.markedDayCorrelations.single { it.indicatorId == birch }.overlapCount)
        val impact = result.allergyImpacts.single { it.indicatorId == birch }
        assertEquals(1, impact.overlapCount)
        assertEquals(mapOf(SNEEZING to 1), impact.symptomFrequencies.associate { (s, c) -> s.id to c })

        val marked = result.markedDayPollenValues.single { it.indicator == PollenIndicator.BIRCH }
        assertEquals(1, marked.totalCount)
        assertEquals(1, marked.exposedCount)
        val perSymptom = result.allergySymptomPollenValues.single { it.symptom.id == SNEEZING }
            .pollenValues.single { it.indicator == PollenIndicator.BIRCH }
        assertEquals(1, perSymptom.totalCount)
        assertEquals(1, perSymptom.exposedCount)
        assertEquals(listOf(PollenIndicator.BIRCH), result.dominantTriggers)
    }

    @Test
    fun `a NaN row next to a real reading does not hide the day`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(DiaryEntry(id = 1, date = day1, stationId = station.id)),
            symptomMarks = listOf(DatedStation(day1, station)),
            allDiarySymptoms = listOf(DiarySymptom(1, SNEEZING, 3)),
            symptoms = listOf(sneezing),
            allergens = emptyList(),
            pollenByStation = mapOf(station to listOf(reading(day1, "NaN"), reading(day1, "5"))),
            startIso = day1,
            endIso = day1
        )

        assertEquals(1, result.markedDayCorrelations.single { it.indicatorId == birch }.overlapCount)
        assertEquals(1, result.allergyImpacts.single { it.indicatorId == birch }.overlapCount)
        assertEquals(1, result.markedDayPollenValues.single { it.indicator == PollenIndicator.BIRCH }.totalCount)
    }

    @Test
    fun `a mixed range overlaps only the day at the threshold but averages both days`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = day1, stationId = station.id),
                DiaryEntry(id = 2, date = day2, stationId = station.id)
            ),
            symptomMarks = listOf(DatedStation(day1, station), DatedStation(day2, station)),
            allDiarySymptoms = listOf(DiarySymptom(1, SNEEZING, 3), DiarySymptom(2, SNEEZING, 3)),
            symptoms = listOf(sneezing),
            allergens = emptyList(),
            pollenByStation = mapOf(station to listOf(reading(day1, "0.4"), reading(day2, "5"))),
            startIso = day1,
            endIso = day2
        )

        val marked = result.markedDayCorrelations.single { it.indicatorId == birch }
        val allergy = result.allergyImpacts.single { it.indicatorId == birch }
        listOf(marked, allergy).forEach { correlation ->
            assertEquals(1, correlation.overlapCount)
            assertEquals(2.7f, correlation.markedDayAvg, absoluteTolerance = 0.001f, message = "the average still reads every day")
        }
        assertEquals(mapOf(SNEEZING to 1), allergy.symptomFrequencies.associate { (s, c) -> s.id to c })

        val summaries = listOf(
            result.markedDayPollenValues.single { it.indicator == PollenIndicator.BIRCH },
            result.allergySymptomPollenValues.single { it.symptom.id == SNEEZING }
                .pollenValues.single { it.indicator == PollenIndicator.BIRCH }
        )
        summaries.forEach { summary ->
            assertEquals(1, summary.totalCount)
            assertEquals(1, summary.exposedCount)
            assertEquals(5f, summary.averageValue, absoluteTolerance = 0.001f, message = "the card average is over days with pollen")
        }
    }

    private fun assertCountsForNothing(result: CorrelationResult) {
        assertEquals(0, result.markedDayCorrelations.single { it.indicatorId == birch }.overlapCount)
        val impact = result.allergyImpacts.single { it.indicatorId == birch }
        assertEquals(0, impact.overlapCount)
        assertTrue(impact.symptomFrequencies.isEmpty())

        assertNull(result.markedDayPollenValues.firstOrNull { it.indicator == PollenIndicator.BIRCH })
        val perSymptom = result.allergySymptomPollenValues.single { it.symptom.id == SNEEZING }
        assertNull(perSymptom.pollenValues.firstOrNull { it.indicator == PollenIndicator.BIRCH })
        assertTrue(result.dominantTriggers.isEmpty())
    }

    private fun analyzeOneDay(value: String) = CorrelationAnalyzer.analyze(
        entries = listOf(DiaryEntry(id = 1, date = day1, stationId = station.id)),
        symptomMarks = listOf(DatedStation(day1, station)),
        allDiarySymptoms = listOf(DiarySymptom(1, SNEEZING, 3)),
        symptoms = listOf(sneezing),
        allergens = emptyList(),
        pollenByStation = mapOf(station to listOf(reading(day1, value))),
        startIso = day1,
        endIso = day1
    )

    private fun reading(date: String, value: String) =
        PollenMeasurement(
            measured = "${date}T10:00:00Z",
            value = value,
            station = station.id,
            indicator = birch
        )
}
