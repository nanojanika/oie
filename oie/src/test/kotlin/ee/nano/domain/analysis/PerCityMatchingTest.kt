package ee.nano.domain.analysis

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.analyzeAtTallinn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerCityMatchingTest {

    private val birch = OieIndicator.BIRCH.id
    private val day = "2026-06-01"

    @Test
    fun `on one date, only the record in the city with pollen scores`() {
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(
                DatedStation(day, OieStation.TARTU),
                DatedStation(day, OieStation.TALLINN)
            ),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieByStation = mapOf(
                OieStation.TARTU to listOf(reading(day, "80", birch, OieStation.TARTU)),
                OieStation.TALLINN to listOf(reading(day, "0", birch, OieStation.TALLINN))
            ),
            startIso = day,
            endIso = day
        )

        val correlation = result.markedDayCorrelations.single { it.indicatorId == birch }
        assertEquals(1, correlation.overlapCount)
        assertEquals(40f, correlation.markedDayAvg, 0.001f)
    }

    @Test
    fun `swapping which city has the pollen swaps which record scores`() {
        fun run(cityWithOie: OieStation) = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = day, overallSeverity = 8, stationId = OieStation.TARTU.id)
            ),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieByStation = OieStation.entries.associateWith { station ->
                listOf(reading(day, if (station == cityWithOie) "80" else "0", birch, station))
            },
            startIso = day,
            endIso = day
        )

        val recordCityHasOie = run(OieStation.TARTU)
        val otherCityHasOie = run(OieStation.TALLINN)

        assertEquals(
            1,
            recordCityHasOie.allergyImpacts.single { it.indicatorId == birch }.overlapCount
        )
        assertEquals(
            0,
            otherCityHasOie.allergyImpacts.single { it.indicatorId == birch }.overlapCount
        )
    }

    @Test
    fun `the marked-day summary reads the mark's own city`() {
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(DatedStation(day, OieStation.PARNU)),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieByStation = mapOf(
                OieStation.PARNU to listOf(reading(day, "12", birch, OieStation.PARNU)),
                OieStation.TALLINN to listOf(reading(day, "900", birch, OieStation.TALLINN))
            ),
            startIso = day,
            endIso = day
        )

        val summary = result.markedDayOieValues.single { it.indicator == OieIndicator.BIRCH }
        assertEquals("the mark must read Pärnu's air, not Tallinn's", 12f, summary.averageValue, 0.001f)
    }

    @Test
    fun `the per-symptom summary reads the entry's own city`() {
        val result = sameDayTwoCityEntries(tartuBirch = "80", tallinnBirch = "0")

        val sneezing = result.allergySymptomOieValues.single { it.symptom.id == SNEEZING }
        val itching = result.allergySymptomOieValues.single { it.symptom.id == ITCHING }
        assertEquals(
            "the Tartu entry's symptom must read Tartu's air",
            80f,
            sneezing.oieValues.single { it.indicator == OieIndicator.BIRCH }.averageValue,
            0.001f
        )
        assertTrue(
            "the Tallinn entry's symptom must not borrow Tartu's birch",
            itching.oieValues.none { it.indicator == OieIndicator.BIRCH }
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
    fun `the marked-day total counts the same records the overlaps score`() {
        val mark = DatedStation(day, OieStation.TARTU)
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(mark, mark),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieByStation = mapOf(OieStation.TARTU to listOf(reading(day, "80", birch, OieStation.TARTU))),
            startIso = day,
            endIso = day
        )

        assertEquals(1, result.markedDayCorrelations.single { it.indicatorId == birch }.overlapCount)
        assertEquals("a duplicated mark is still one record", 1, result.markedDayCount)
    }

    @Test
    fun `every record in a three-city period is counted`() {
        val entries = listOf(
            DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 8, stationId = OieStation.TALLINN.id),
            DiaryEntry(id = 2, date = "2026-06-02", overallSeverity = 8, stationId = OieStation.TARTU.id),
            DiaryEntry(id = 3, date = "2026-06-03", overallSeverity = 8, stationId = OieStation.PARNU.id)
        )

        val result = CorrelationAnalyzer.analyze(
            entries = entries,
            symptomMarks = listOf(
                DatedStation("2026-06-01", OieStation.TALLINN),
                DatedStation("2026-06-02", OieStation.TARTU),
                DatedStation("2026-06-03", OieStation.PARNU)
            ),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieByStation = mapOf(
                OieStation.TALLINN to listOf(reading("2026-06-01", "50", birch, OieStation.TALLINN))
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
                DatedStation(day, OieStation.TALLINN),
                DatedStation(day, OieStation.JOHVI)
            ),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieByStation = mapOf(
                OieStation.TALLINN to listOf(reading(day, "80", birch, OieStation.TALLINN))
            ),
            startIso = day,
            endIso = day
        )

        val correlation = result.markedDayCorrelations.single { it.indicatorId == birch }
        assertEquals(1, correlation.overlapCount)
        assertEquals(80f, correlation.markedDayAvg, 0.001f)

        val summary = result.markedDayOieValues.single { it.indicator == OieIndicator.BIRCH }
        assertEquals(1, summary.totalCount)
        assertEquals(80f, summary.averageValue, 0.001f)

        assertEquals(2, result.markedDayCount)
    }

    @Test
    fun `a record whose city is absent is not scored against a city that was retrieved`() {
        val onlyAbsentCityRecords = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(DatedStation(day, OieStation.JOHVI)),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieByStation = mapOf(
                OieStation.TALLINN to listOf(reading(day, "80", birch, OieStation.TALLINN))
            ),
            startIso = day,
            endIso = day
        )

        val correlation = onlyAbsentCityRecords.markedDayCorrelations.single { it.indicatorId == birch }
        assertEquals(0, correlation.overlapCount)
        assertEquals(CorrelationStrength.NONE, correlation.strength)
        assertTrue(
            "a mark in an unretrieved city must produce no pollen summary",
            onlyAbsentCityRecords.markedDayOieValues.isEmpty()
        )
    }

    @Test
    fun `an all-one-city dataset matches the pre-change single-location result exactly`() {
        val entries = listOf(
            DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 8),
            DiaryEntry(id = 2, date = "2026-06-02", overallSeverity = 1)
        )
        val readings = listOf(
            reading("2026-06-01", "40", birch, OieStation.TALLINN),
            reading("2026-06-02", "4", birch, OieStation.TALLINN),
            reading("2026-06-01", "9", OieIndicator.GRASS.id, OieStation.TALLINN)
        )
        val marks = listOf("2026-06-01")

        val before = analyzeAtTallinn(
            entries = entries,
            symptomMarks = marks,
            oieMeasurements = readings,
            startIso = "2026-06-01",
            endIso = "2026-06-02"
        )

        val after = CorrelationAnalyzer.analyze(
            entries = entries,
            symptomMarks = marks.map { DatedStation(it, OieStation.TALLINN) },
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieByStation = mapOf(OieStation.TALLINN to readings),
            startIso = "2026-06-01",
            endIso = "2026-06-02"
        )

        assertTrue("fixture produced no impacts - the assertion would be vacuous", after.allergyImpacts.isNotEmpty())
        assertEquals(before, after)
    }

    private fun sameDayTwoCityEntries(tartuBirch: String, tallinnBirch: String) = CorrelationAnalyzer.analyze(
        entries = listOf(
            DiaryEntry(id = 1, date = day, overallSeverity = 8, stationId = OieStation.TARTU.id),
            DiaryEntry(id = 2, date = day, overallSeverity = 8, stationId = OieStation.TALLINN.id)
        ),
        allDiarySymptoms = listOf(DiarySymptom(1, SNEEZING, 3), DiarySymptom(2, ITCHING, 3)),
        symptoms = listOf(
            SymptomRecord(id = SNEEZING, nameEt = "Aevastamine", icon = "🤧"),
            SymptomRecord(id = ITCHING, nameEt = "Sügelus", icon = "👁️")
        ),
        allergens = emptyList(),
        oieByStation = mapOf(
            OieStation.TARTU to listOf(reading(day, tartuBirch, birch, OieStation.TARTU)),
            OieStation.TALLINN to listOf(reading(day, tallinnBirch, birch, OieStation.TALLINN))
        ),
        startIso = day,
        endIso = day
    )

    private companion object {
        const val SNEEZING = 101L
        const val ITCHING = 102L
    }

    private fun reading(date: String, value: String, indicatorId: Int, station: OieStation) =
        OieMeasurement(
            measured = "${date}T10:00:00Z",
            value = value,
            station = station.id,
            indicator = indicatorId
        )
}
