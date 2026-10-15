package ee.nano.domain.analysis

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.analyzeAtTallinn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CorrelationAnalyzerTest {

    @Test
    fun `correlation analysis uses measured pollen measurements only`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "40", OieIndicator.BIRCH.id),
                measured("2026-06-01T12:00:00Z", "12", OieIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "4", OieIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "9", OieIndicator.GRASS.id)
            ) + forecastRows()
        )

        assertEquals(1, result.totalSymptomDays)
        val birch = result.allergyImpacts.first { it.indicatorId == OieIndicator.BIRCH.id }
        assertEquals(OieIndicator.BIRCH, birch.indicator)
        assertEquals(40f, birch.markedDayAvg, 0.001f)
        assertEquals(4f, birch.nonMarkedDayAvg, 0.001f)
        assertTrue(result.allergyImpacts.none { it.indicatorId == 0 })
        assertTrue(result.allergyImpacts.none { it.indicatorId == OieIndicator.ALDER.id })
    }

    @Test
    fun `marked days and exposure use measured pollen measurements only`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            symptomMarks = listOf("2026-06-01"),
            allDiarySymptoms = felt(1L),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "40", OieIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "4", OieIndicator.BIRCH.id)
            ) + forecastRows(),
            startIso = "2026-06-01",
            endIso = "2026-06-03"
        )

        val marked = result.markedDayCorrelations.single { it.indicatorId == OieIndicator.BIRCH.id }
        assertEquals(40f, marked.markedDayAvg, 0.001f)
        assertEquals(4f, marked.nonMarkedDayAvg, 0.001f)
        assertEquals(listOf("2026-06-01", "2026-06-02"), marked.dataPoints.map { it.date })
        assertTrue(result.markedDayCorrelations.none { it.indicatorId == OieIndicator.ALDER.id })
        val birchValues = result.markedDayOieValues.single { it.indicator == OieIndicator.BIRCH }
        assertEquals(40f, birchValues.averageValue, 0.001f)
        assertEquals(2, birchValues.exposedCount)
        assertTrue(result.markedDayOieValues.none { it.indicator == OieIndicator.ALDER })
    }

    @Test
    fun `forecast rows alone are no pollen data`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            symptomMarks = listOf("2026-06-01"),
            allDiarySymptoms = felt(1L),
            oieMeasurements = forecastRows()
        )

        assertFalse(result.isOieDataAvailable)
        assertTrue(result.allergyImpacts.isEmpty())
        assertTrue(result.markedDayCorrelations.isEmpty())
        assertTrue(result.markedDayOieValues.isEmpty())
    }

    @Test
    fun `unknown forecast-only species id is not promoted to a measured indicator`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(measured("2026-06-01T10:00:00Z", "55", 999))
        )

        val unknown = result.allergyImpacts.single()
        assertEquals(999, unknown.indicatorId)
        assertNull(unknown.indicator)
    }

    @Test
    fun `an entry with a symptom is counted as a symptom day`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(measured("2026-06-01T10:00:00Z", "55", OieIndicator.BIRCH.id))
        )
        val birch = result.allergyImpacts.first { it.indicatorId == OieIndicator.BIRCH.id }
        assertEquals(55f, birch.markedDayAvg, 0.001f)
        assertEquals(0f, birch.nonMarkedDayAvg, 0.001f)
        assertEquals(1, result.totalSymptomDays)
    }

    @Test
    fun `an entry whose only symptom is not rated still counts as a symptom day`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            allDiarySymptoms = listOf(DiarySymptom(1, 1L, null)),
            symptoms = listOf(symptom(1, "Aevastamine")),
            allergens = emptyList(),
            oieMeasurements = listOf(measured("2026-06-01T10:00:00Z", "55", OieIndicator.BIRCH.id))
        )
        assertEquals(1, result.totalSymptomDays)
        val birch = result.allergyImpacts.first { it.indicatorId == OieIndicator.BIRCH.id }
        assertEquals(55f, birch.markedDayAvg, 0.001f)
        assertEquals(1, birch.overlapCount)
        assertEquals(listOf("Aevastamine" to 1), birch.symptomFrequencies.map { (s, c) -> s.nameEt to c })
    }

    @Test
    fun `an entry with no symptoms and no allergens is a symptom day, whatever its overallSeverity`() {
        val result = analyzeAtTallinn(
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 0),
                DiaryEntry(id = 2, date = "2026-06-02", overallSeverity = 5)
            ),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "55", OieIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "55", OieIndicator.BIRCH.id)
            )
        )
        assertEquals(2, result.totalSymptomDays)
        val birch = result.allergyImpacts.first { it.indicatorId == OieIndicator.BIRCH.id }
        assertEquals(2, birch.overlapCount)
        assertTrue("no symptom, so no frequency", birch.symptomFrequencies.isEmpty())
    }

    @Test
    fun `day with allergen entry is counted as a symptom day`() {
        val entry = DiaryEntry(id = 1, date = "2026-06-01")
        val result = analyzeAtTallinn(
            entries = listOf(entry),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = listOf(ee.nano.domain.model.AllergenEntry(id = 1, diaryEntryId = 1, name = "Peanut", category = ee.nano.domain.enum.AllergenCategory.FOOD)),
            oieMeasurements = listOf(measured("2026-06-01T10:00:00Z", "30", OieIndicator.BIRCH.id))
        )
        assertEquals(1, result.totalSymptomDays)
        val birch = result.allergyImpacts.first { it.indicator == OieIndicator.BIRCH }
        assertEquals(30f, birch.markedDayAvg, 0.001f)
    }

    @Test
    fun `user scenario tie-breaking 5 symptom days and 1 marked day`() {
        val dates = (1..5).map { "2026-06-%02d".format(it) }
        val wbDate = "2026-06-10"
        
        val entries = dates.mapIndexed { i, d -> DiaryEntry(id = i.toLong() + 1, date = d) }
        
        val result = analyzeAtTallinn(
            entries = entries,
            symptomMarks = listOf(wbDate),
            allDiarySymptoms = felt(*entries.map { it.id }.toLongArray()),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(
                OieIndicator.BIRCH.id, OieIndicator.GRASS.id
            ).flatMap { id ->
                (dates + wbDate).map { d -> measured("${d}T10:00:00Z", "100", id) }
            }
        )
        
        assertEquals(2, result.dominantTriggers.size)
        assertTrue(result.dominantTriggers.contains(OieIndicator.BIRCH))
        assertTrue(result.dominantTriggers.contains(OieIndicator.GRASS))
        assertEquals(5, result.dominantCount)
    }

    @Test
    fun `tie-breaking includes multiple triggers with same count and strength`() {
        val result = analyzeAtTallinn(
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-06-01"),
                DiaryEntry(id = 2, date = "2026-06-02")
            ),
            allDiarySymptoms = felt(1L, 2L),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "100", OieIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "100", OieIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "1000", OieIndicator.GRASS.id),
                measured("2026-06-02T10:00:00Z", "1000", OieIndicator.GRASS.id)
            )
        )
        assertEquals(2, result.dominantTriggers.size)
        assertTrue(result.dominantTriggers.contains(OieIndicator.BIRCH))
        assertTrue(result.dominantTriggers.contains(OieIndicator.GRASS))
        assertEquals(2, result.dominantCount)
    }

    @Test
    fun `tie-breaking uses highest count then highest ratio`() {
        val result = analyzeAtTallinn(
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-06-01"),
                DiaryEntry(id = 2, date = "2026-06-02")
            ),
            allDiarySymptoms = felt(1L, 2L),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "100", OieIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "100", OieIndicator.BIRCH.id),
                measured("2026-06-03T10:00:00Z", "10",  OieIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "1000", OieIndicator.GRASS.id),
                measured("2026-06-02T10:00:00Z", "0",    OieIndicator.GRASS.id),
                measured("2026-06-03T10:00:00Z", "10",   OieIndicator.GRASS.id)
            )
        )
        val birch = result.allergyImpacts.single { it.indicatorId == OieIndicator.BIRCH.id }
        val grass = result.allergyImpacts.single { it.indicatorId == OieIndicator.GRASS.id }
        assertEquals(2, result.totalSymptomDays)
        assertEquals(2, birch.overlapCount)
        assertEquals(1, grass.overlapCount)
        assertEquals("birch: 100 on symptom days over 10 on the other day", 10f, birch.ratio, 0.001f)
        assertEquals("grass: 500 on symptom days over 10 on the other day", 50f, grass.ratio, 0.001f)
        assertEquals(1, result.dominantTriggers.size)
        assertEquals(OieIndicator.BIRCH, result.dominantTriggers.first())
        assertEquals(2, result.dominantCount)
    }

    @Test
    fun `multiple dominant triggers are returned in case of a complete tie`() {
        val result = analyzeAtTallinn(
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-06-01")
            ),
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "100", OieIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "100", OieIndicator.GRASS.id)
            )
        )
        assertEquals(2, result.dominantTriggers.size)
        assertTrue(result.dominantTriggers.contains(OieIndicator.BIRCH))
        assertTrue(result.dominantTriggers.contains(OieIndicator.GRASS))
        assertEquals(1, result.dominantCount)
    }

    @Test
    fun `tie-breaking uses highest ratio`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "100", OieIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "50", OieIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "100", OieIndicator.GRASS.id),
                measured("2026-06-02T10:00:00Z", "40", OieIndicator.GRASS.id)
            )
        )
        val birch = result.allergyImpacts.single { it.indicatorId == OieIndicator.BIRCH.id }
        val grass = result.allergyImpacts.single { it.indicatorId == OieIndicator.GRASS.id }
        assertEquals(1, result.totalSymptomDays)
        assertEquals(1, birch.overlapCount)
        assertEquals(1, grass.overlapCount)
        assertEquals(birch.strength, grass.strength)
        assertEquals(2.0f, birch.ratio, 0.001f)
        assertEquals(2.5f, grass.ratio, 0.001f)
        assertTrue(result.dominantTriggers.contains(OieIndicator.GRASS))
    }

    @Test
    fun `allergyImpact_countsDaysWithAnyOie`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "1", OieIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "0", OieIndicator.GRASS.id)
            )
        )

        val birch = result.allergyImpacts.first { it.indicator == OieIndicator.BIRCH }
        assertEquals("Birch should have 1 overlap day for a value of 1", 1, birch.overlapCount)

        val grass = result.allergyImpacts.first { it.indicator == OieIndicator.GRASS }
        assertEquals("Grass should have 0 overlap days for a value of 0", 0, grass.overlapCount)
    }

    @Test
    fun `marked day pollen values average positive daily maxima only`() {
        val result = analyze(
            entries = emptyList(),
            symptomMarks = listOf("2026-06-01", "2026-06-02", "2026-06-03"),
            oieMeasurements = listOf(
                measured("2026-06-01T08:00:00Z", "12", OieIndicator.GRASS.id),
                measured("2026-06-01T12:00:00Z", "18", OieIndicator.GRASS.id),
                measured("2026-06-02T08:00:00Z", "6", OieIndicator.GRASS.id),
                measured("2026-06-03T08:00:00Z", "0", OieIndicator.GRASS.id),
                measured("2026-06-01T08:00:00Z", "0", OieIndicator.BIRCH.id),
                measured("2026-06-02T08:00:00Z", "-4", OieIndicator.BIRCH.id)
            )
        )

        assertEquals(
            listOf(OieValueSummary(OieIndicator.GRASS, 12f, 2, 0, 2)),
            result.markedDayOieValues
        )
    }

    @Test
    fun `each recorded allergy symptom uses only its own entry dates`() {
        val sneezing = symptom(1, "Aevastamine")
        val cough = symptom(2, "Köha")
        val entries = listOf(
            DiaryEntry(id = 11, date = "2026-06-01"),
            DiaryEntry(id = 12, date = "2026-06-02"),
            DiaryEntry(id = 13, date = "2026-06-02")
        )

        val result = analyze(
            entries = entries,
            symptoms = listOf(cough, sneezing),
            allDiarySymptoms = listOf(
                DiarySymptom(diaryEntryId = 11, symptomId = sneezing.id),
                DiarySymptom(diaryEntryId = 12, symptomId = cough.id),
                DiarySymptom(diaryEntryId = 13, symptomId = sneezing.id)
            ),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "10", OieIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "30", OieIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "8", OieIndicator.GRASS.id)
            )
        )

        assertEquals(listOf(sneezing, cough), result.allergySymptomOieValues.map { it.symptom })
        assertEquals(
            listOf(
                OieValueSummary(OieIndicator.BIRCH, 20f, 2, 0, 2),
                OieValueSummary(OieIndicator.GRASS, 8f, 1, 0, 1)
            ),
            result.allergySymptomOieValues[0].oieValues
        )
        assertEquals(
            listOf(
                OieValueSummary(OieIndicator.GRASS, 8f, 1, 0, 1),
                OieValueSummary(OieIndicator.BIRCH, 30f, 1, 0, 1)
            ),
            result.allergySymptomOieValues[1].oieValues
        )
    }

    @Test
    fun `recorded symptom remains present when it has no qualifying pollen value`() {
        val cough = symptom(1, "Köha")
        val result = analyze(
            entries = listOf(DiaryEntry(id = 11, date = "2026-06-01")),
            symptoms = listOf(cough),
            allDiarySymptoms = listOf(DiarySymptom(diaryEntryId = 11, symptomId = cough.id)),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "0", OieIndicator.BIRCH.id)
            )
        )

        assertEquals(1, result.allergySymptomOieValues.size)
        assertEquals(cough, result.allergySymptomOieValues.single().symptom)
        assertTrue(result.allergySymptomOieValues.single().oieValues.isEmpty())
    }

    @Test
    fun `recorded symptom without a catalog record uses a stable fallback section`() {
        val result = analyze(
            entries = listOf(DiaryEntry(id = 11, date = "2026-06-01")),
            symptoms = emptyList(),
            allDiarySymptoms = listOf(DiarySymptom(diaryEntryId = 11, symptomId = 404)),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "9", OieIndicator.BIRCH.id)
            )
        )

        val summary = result.allergySymptomOieValues.single()
        assertEquals(404L, summary.symptom.id)
        assertEquals("Märgitud sümptom", summary.symptom.nameEt)
        assertEquals("🤧", summary.symptom.icon)
        assertEquals(listOf(OieValueSummary(OieIndicator.BIRCH, 9f, 1, 0, 1)), summary.oieValues)
    }

    @Test
    fun `unknown malformed non-finite and forecast pollen values are excluded from symptom summaries`() {
        val symptom = symptom(1, "Nohu")
        val result = analyze(
            entries = listOf(DiaryEntry(id = 11, date = "2026-06-01")),
            symptoms = listOf(symptom),
            allDiarySymptoms = listOf(DiarySymptom(diaryEntryId = 11, symptomId = symptom.id)),
            oieMeasurements = listOf(
                measured("2026-06-01T08:00:00Z", "not-a-number", OieIndicator.BIRCH.id),
                measured("2026-06-01T09:00:00Z", "NaN", OieIndicator.GRASS.id),
                measured("2026-06-01T10:00:00Z", "Infinity", OieIndicator.ALDER.id),
                measured("2026-06-01T11:00:00Z", "55", 999),
                measured("2026-06-01T11:30:00Z", "99", OieIndicator.GRASS.id, isForecast = true),
                measured("2026-06-01T12:00:00Z", "7", OieIndicator.MUGWORT.id)
            )
        )

        assertEquals(
            listOf(OieValueSummary(OieIndicator.MUGWORT, 7f, 1, 0, 1)),
            result.allergySymptomOieValues.single().oieValues
        )
    }

    @Test
    fun `summary pollen values fall back to taxonomy order when count and band are equal`() {
        val symptom = symptom(1, "Nohu")
        val result = analyze(
            entries = listOf(DiaryEntry(id = 11, date = "2026-06-01")),
            symptoms = listOf(symptom),
            allDiarySymptoms = listOf(DiarySymptom(diaryEntryId = 11, symptomId = symptom.id)),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "4", OieIndicator.HAZEL.id),
                measured("2026-06-01T10:00:00Z", "2", OieIndicator.ALTERNARIA.id),
                measured("2026-06-01T10:00:00Z", "3", OieIndicator.BIRCH.id)
            )
        )

        assertEquals(
            listOf(OieIndicator.ALTERNARIA, OieIndicator.BIRCH, OieIndicator.HAZEL),
            result.allergySymptomOieValues.single().oieValues.map { it.indicator }
        )
    }

    @Test
    fun `summary pollen values put the most frequent overlap first`() {
        val symptom = symptom(1, "Nohu")
        val result = analyze(
            entries = listOf(
                DiaryEntry(id = 11, date = "2026-06-01"),
                DiaryEntry(id = 12, date = "2026-06-02")
            ),
            symptoms = listOf(symptom),
            allDiarySymptoms = listOf(
                DiarySymptom(diaryEntryId = 11, symptomId = symptom.id),
                DiarySymptom(diaryEntryId = 12, symptomId = symptom.id)
            ),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "5", OieIndicator.ALTERNARIA.id),
                measured("2026-06-01T10:00:00Z", "3", OieIndicator.GRASS.id),
                measured("2026-06-02T10:00:00Z", "4", OieIndicator.GRASS.id)
            )
        )

        assertEquals(
            listOf(OieIndicator.GRASS, OieIndicator.ALTERNARIA),
            result.allergySymptomOieValues.single().oieValues.map { it.indicator }
        )
    }

    private fun analyze(
        entries: List<DiaryEntry>,
        symptomMarks: List<String> = emptyList(),
        allDiarySymptoms: List<DiarySymptom> = emptyList(),
        symptoms: List<SymptomRecord> = emptyList(),
        oieMeasurements: List<OieMeasurement>
    ): CorrelationResult = analyzeAtTallinn(
        entries = entries,
        symptomMarks = symptomMarks,
        allDiarySymptoms = allDiarySymptoms,
        symptoms = symptoms,
        allergens = emptyList(),
        oieMeasurements = oieMeasurements
    )

    private fun felt(vararg entryIds: Long) = entryIds.map { DiarySymptom(it, 1L, 4) }

    private fun symptom(id: Long, name: String) =
        SymptomRecord(id = id, nameEt = name, icon = "")

    private fun forecastRows() = listOf(
        measured("2026-06-01T00:00:00Z", "90", OieIndicator.BIRCH.id, isForecast = true),
        measured("2026-06-03T00:00:00Z", "80", OieIndicator.BIRCH.id, isForecast = true),
        measured("2026-06-01T00:00:00Z", "70", OieIndicator.ALDER.id, isForecast = true)
    )

    private fun measured(
        dateTime: String,
        value: String,
        indicatorId: Int,
        isForecast: Boolean = false
    ): OieMeasurement =
        OieMeasurement(
            measured = dateTime,
            value = value,
            station = 23,
            indicator = indicatorId,
            isForecast = isForecast
        )
}
