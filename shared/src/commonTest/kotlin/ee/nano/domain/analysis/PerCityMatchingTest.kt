package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.analyzeAtTallinn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PerCityMatchingTest {

    private val birch = PollenIndicator.BIRCH.id
    private val day = "2026-06-01"

    @Test
    fun `on one date only the record in the city with pollen scores`() {
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(
                DatedStation(day, PollenStation.TARTU),
                DatedStation(day, PollenStation.TALLINN)
            ),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = mapOf(
                PollenStation.TARTU to listOf(reading(day, "80", birch, PollenStation.TARTU)),
                PollenStation.TALLINN to listOf(reading(day, "0", birch, PollenStation.TALLINN))
            ),
            startIso = day,
            endIso = day
        )

        val correlation = result.markedDayCorrelations.single { it.indicatorId == birch }
        assertEquals(1, correlation.overlapCount)
        assertEquals(80f, correlation.markedDayAvg, absoluteTolerance = 0.001f)
    }

    @Test
    fun `swapping which city has the pollen swaps which record scores`() {
        fun run(cityWithPollen: PollenStation) = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = day, stationId = PollenStation.TARTU.id)
            ),
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = PollenStation.entries.associateWith { station ->
                listOf(reading(day, if (station == cityWithPollen) "80" else "0", birch, station))
            },
            startIso = day,
            endIso = day
        )

        val recordCityHasPollen = run(PollenStation.TARTU)
        val otherCityHasPollen = run(PollenStation.TALLINN)

        assertEquals(
            1,
            recordCityHasPollen.allergyImpacts.single { it.indicatorId == birch }.overlapCount
        )
        assertEquals(
            0,
            otherCityHasPollen.allergyImpacts.single { it.indicatorId == birch }.overlapCount
        )
    }

    @Test
    fun `the marked-day summary reads the mark's own city`() {
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(DatedStation(day, PollenStation.PARNU)),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = mapOf(
                PollenStation.PARNU to listOf(reading(day, "12", birch, PollenStation.PARNU)),
                PollenStation.TALLINN to listOf(reading(day, "900", birch, PollenStation.TALLINN))
            ),
            startIso = day,
            endIso = day
        )

        val summary = result.markedDayPollenValues.single { it.indicator == PollenIndicator.BIRCH }
        assertEquals(12f, summary.averageValue, absoluteTolerance = 0.001f, message = "the mark must read Pärnu's air, not Tallinn's")
    }

    @Test
    fun `the per-symptom summary reads the entry's own city`() {
        val result = sameDayTwoCityEntries(tartuBirch = "80", tallinnBirch = "0")

        val sneezing = result.allergySymptomPollenValues.single { it.symptom.id == SNEEZING }
        val itching = result.allergySymptomPollenValues.single { it.symptom.id == ITCHING }
        assertEquals(
            80f,
            sneezing.pollenValues.single { it.indicator == PollenIndicator.BIRCH }.averageValue,
            absoluteTolerance = 0.001f,
            message = "the Tartu entry's symptom must read Tartu's air"
        )
        assertTrue(
            itching.pollenValues.none { it.indicator == PollenIndicator.BIRCH },
            "the Tallinn entry's symptom must not borrow Tartu's birch"
        )
    }

    @Test
    fun `symptom frequencies on pollen days keep each entry's own symptoms`() {
        val result = sameDayTwoCityEntries(tartuBirch = "80", tallinnBirch = "30")

        val frequencies = result.allergyImpacts.single { it.indicatorId == birch }
            .symptomFrequencies.associate { (symptom, count) -> symptom.id to count }
        assertEquals(mapOf(SNEEZING to 1, ITCHING to 1), frequencies)
    }

    @Test
    fun `the marked-day total counts the same days the overlaps score`() {
        val mark = DatedStation(day, PollenStation.TARTU)
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(mark, mark),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = mapOf(PollenStation.TARTU to listOf(reading(day, "80", birch, PollenStation.TARTU))),
            startIso = day,
            endIso = day
        )

        assertEquals(1, result.markedDayCorrelations.single { it.indicatorId == birch }.overlapCount)
        assertEquals(1, result.markedDayCount, "a duplicated mark is still one day")
    }

    @Test
    fun `every record in a three-city period is counted`() {
        val entries = listOf(
            DiaryEntry(id = 1, date = "2026-06-01", stationId = PollenStation.TALLINN.id),
            DiaryEntry(id = 2, date = "2026-06-02", stationId = PollenStation.TARTU.id),
            DiaryEntry(id = 3, date = "2026-06-03", stationId = PollenStation.PARNU.id)
        )

        val result = CorrelationAnalyzer.analyze(
            entries = entries,
            symptomMarks = listOf(
                DatedStation("2026-06-01", PollenStation.TALLINN),
                DatedStation("2026-06-02", PollenStation.TARTU),
                DatedStation("2026-06-03", PollenStation.PARNU)
            ),
            allDiarySymptoms = felt(1L, 2L, 3L),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = mapOf(
                PollenStation.TALLINN to listOf(reading("2026-06-01", "50", birch, PollenStation.TALLINN))
            ),
            startIso = "2026-06-01",
            endIso = "2026-06-03"
        )

        assertEquals(3, result.totalEntries)
        assertEquals(3, result.markedDayCount)
        assertEquals(3, result.totalSymptomDays)
    }

    @Test
    fun `a record whose city is absent is neither scored nor counted as zero exposure`() {
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(
                DatedStation(day, PollenStation.TALLINN),
                DatedStation(day, PollenStation.JOHVI)
            ),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = mapOf(
                PollenStation.TALLINN to listOf(reading(day, "80", birch, PollenStation.TALLINN))
            ),
            startIso = day,
            endIso = day
        )

        val correlation = result.markedDayCorrelations.single { it.indicatorId == birch }
        assertEquals(1, correlation.overlapCount)
        assertEquals(80f, correlation.markedDayAvg, absoluteTolerance = 0.001f)

        val summary = result.markedDayPollenValues.single { it.indicator == PollenIndicator.BIRCH }
        assertEquals(1, summary.totalCount)
        assertEquals(80f, summary.averageValue, absoluteTolerance = 0.001f)

        assertEquals(1, result.markedDayCount)
    }

    @Test
    fun `a record whose city is absent is not scored against a city that was retrieved`() {
        val onlyAbsentCityRecords = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(DatedStation(day, PollenStation.JOHVI)),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = mapOf(
                PollenStation.TALLINN to listOf(reading(day, "80", birch, PollenStation.TALLINN))
            ),
            startIso = day,
            endIso = day
        )

        val correlation = onlyAbsentCityRecords.markedDayCorrelations.single { it.indicatorId == birch }
        assertEquals(0, correlation.overlapCount)
        assertEquals(CorrelationStrength.NONE, correlation.strength)
        assertTrue(
            onlyAbsentCityRecords.markedDayPollenValues.isEmpty(),
            "a mark in an unretrieved city must produce no pollen summary"
        )
    }

    @Test
    fun `an all-one-city dataset matches the pre-change single-location result exactly`() {
        val entries = listOf(
            DiaryEntry(id = 1, date = "2026-06-01"),
            DiaryEntry(id = 2, date = "2026-06-02")
        )
        val readings = listOf(
            reading("2026-06-01", "40", birch, PollenStation.TALLINN),
            reading("2026-06-02", "4", birch, PollenStation.TALLINN),
            reading("2026-06-01", "9", PollenIndicator.GRASS.id, PollenStation.TALLINN)
        )
        val marks = listOf("2026-06-01")

        val before = analyzeAtTallinn(
            entries = entries,
            symptomMarks = marks,
            allDiarySymptoms = felt(1L),
            pollenMeasurements = readings,
            startIso = "2026-06-01",
            endIso = "2026-06-02"
        )

        val after = CorrelationAnalyzer.analyze(
            entries = entries,
            symptomMarks = marks.map { DatedStation(it, PollenStation.TALLINN) },
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = mapOf(PollenStation.TALLINN to readings),
            startIso = "2026-06-01",
            endIso = "2026-06-02"
        )

        assertTrue(after.allergyImpacts.isNotEmpty(), "fixture produced no impacts - the assertion would be vacuous")
        assertEquals(before, after)
    }

    private fun sameDayTwoCityEntries(tartuBirch: String, tallinnBirch: String) = CorrelationAnalyzer.analyze(
        entries = listOf(
            DiaryEntry(id = 1, date = day, stationId = PollenStation.TARTU.id),
            DiaryEntry(id = 2, date = day, stationId = PollenStation.TALLINN.id)
        ),
        allDiarySymptoms = listOf(DiarySymptom(1, SNEEZING, 3), DiarySymptom(2, ITCHING, 3)),
        symptoms = listOf(
            SymptomRecord(id = SNEEZING, nameEt = "Aevastamine", icon = "🤧"),
            SymptomRecord(id = ITCHING, nameEt = "Sügelus", icon = "👁️")
        ),
        allergens = emptyList(),
        pollenByStation = mapOf(
            PollenStation.TARTU to listOf(reading(day, tartuBirch, birch, PollenStation.TARTU)),
            PollenStation.TALLINN to listOf(reading(day, tallinnBirch, birch, PollenStation.TALLINN))
        ),
        startIso = day,
        endIso = day
    )

    private companion object {
        const val SNEEZING = 101L
        const val ITCHING = 102L
    }

    private fun reading(date: String, value: String, indicatorId: Int, station: PollenStation) =
        PollenMeasurement(
            measured = "${date}T10:00:00Z",
            value = value,
            station = station.id,
            indicator = indicatorId
        )

    private fun felt(vararg entryIds: Long) = entryIds.map { DiarySymptom(it, 1L, 4) }
}
