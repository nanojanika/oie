package ee.nano.domain.analysis

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.analyzeAtTallinn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CorrelationAnalyzerTest {

    @Test
    fun `correlation analysis uses measured pollen measurements only`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "40", PollenIndicator.BIRCH.id),
                measured("2026-06-01T12:00:00Z", "12", PollenIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "4", PollenIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "9", PollenIndicator.GRASS.id)
            ) + forecastRows()
        )

        assertEquals(1, result.totalSymptomDays)
        val birch = result.allergyImpacts.first { it.indicatorId == PollenIndicator.BIRCH.id }
        assertEquals(PollenIndicator.BIRCH, birch.indicator)
        assertEquals(40f, birch.markedDayAvg, absoluteTolerance = 0.001f)
        assertEquals(4f, birch.nonMarkedDayAvg, absoluteTolerance = 0.001f)
        assertTrue(result.allergyImpacts.none { it.indicatorId == 0 })
        assertTrue(result.allergyImpacts.none { it.indicatorId == PollenIndicator.ALDER.id })
    }

    @Test
    fun `marked days and exposure use measured pollen measurements only`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            symptomMarks = listOf("2026-06-01"),
            allDiarySymptoms = felt(1L),
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "40", PollenIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "4", PollenIndicator.BIRCH.id)
            ) + forecastRows(),
            startIso = "2026-06-01",
            endIso = "2026-06-03"
        )

        val marked = result.markedDayCorrelations.single { it.indicatorId == PollenIndicator.BIRCH.id }
        assertEquals(40f, marked.markedDayAvg, absoluteTolerance = 0.001f)
        assertEquals(4f, marked.nonMarkedDayAvg, absoluteTolerance = 0.001f)
        assertEquals(listOf("2026-06-01", "2026-06-02"), marked.dataPoints.map { it.date })
        assertTrue(result.markedDayCorrelations.none { it.indicatorId == PollenIndicator.ALDER.id })
        val birchValues = result.markedDayPollenValues.single { it.indicator == PollenIndicator.BIRCH }
        assertEquals(40f, birchValues.averageValue, absoluteTolerance = 0.001f)
        assertEquals(2, birchValues.exposedCount)
        assertTrue(result.markedDayPollenValues.none { it.indicator == PollenIndicator.ALDER })
    }

    @Test
    fun `forecast rows alone are no pollen data`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            symptomMarks = listOf("2026-06-01"),
            allDiarySymptoms = felt(1L),
            pollenMeasurements = forecastRows()
        )

        assertFalse(result.isPollenDataAvailable)
        assertTrue(result.allergyImpacts.isEmpty())
        assertTrue(result.markedDayCorrelations.isEmpty())
        assertTrue(result.markedDayPollenValues.isEmpty())
    }

    @Test
    fun `unknown forecast-only species id is not promoted to a measured indicator`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenMeasurements = listOf(measured("2026-06-01T10:00:00Z", "55", 999))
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
            pollenMeasurements = listOf(measured("2026-06-01T10:00:00Z", "55", PollenIndicator.BIRCH.id))
        )
        val birch = result.allergyImpacts.first { it.indicatorId == PollenIndicator.BIRCH.id }
        assertEquals(55f, birch.markedDayAvg, absoluteTolerance = 0.001f)
        assertEquals(0f, birch.nonMarkedDayAvg, absoluteTolerance = 0.001f)
        assertEquals(1, result.totalSymptomDays)
    }

    @Test
    fun `an entry whose only symptom is not rated still counts as a symptom day`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            allDiarySymptoms = listOf(DiarySymptom(1, 1L, null)),
            symptoms = listOf(symptom(1, "Aevastamine")),
            allergens = emptyList(),
            pollenMeasurements = listOf(measured("2026-06-01T10:00:00Z", "55", PollenIndicator.BIRCH.id))
        )
        assertEquals(1, result.totalSymptomDays)
        val birch = result.allergyImpacts.first { it.indicatorId == PollenIndicator.BIRCH.id }
        assertEquals(55f, birch.markedDayAvg, absoluteTolerance = 0.001f)
        assertEquals(1, birch.overlapCount)
        assertEquals(listOf("Aevastamine" to 1), birch.symptomFrequencies.map { (s, c) -> s.nameEt to c })
    }

    @Test
    fun `an entry with no symptoms and no allergens is not a symptom day whatever its overallSeverity`() {
        val result = analyzeAtTallinn(
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 0),
                DiaryEntry(id = 2, date = "2026-06-02", overallSeverity = 5)
            ),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "55", PollenIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "55", PollenIndicator.BIRCH.id)
            )
        )
        assertEquals(0, result.totalSymptomDays)
        assertEquals(2, result.totalEntries, "the entries stay in the analysed records")
        val birch = result.allergyImpacts.first { it.indicatorId == PollenIndicator.BIRCH.id }
        assertEquals(0, birch.overlapCount)
        assertTrue(birch.symptomFrequencies.isEmpty(), "no symptom, so no frequency")
    }

    @Test
    fun `a day with an allergen entry and no symptom is not a symptom day`() {
        val entry = DiaryEntry(id = 1, date = "2026-06-01")
        val result = analyzeAtTallinn(
            entries = listOf(entry),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = listOf(AllergenEntry(id = 1, diaryEntryId = 1, name = "Peanut", category = AllergenCategory.FOOD)),
            pollenMeasurements = listOf(measured("2026-06-01T10:00:00Z", "30", PollenIndicator.BIRCH.id))
        )
        assertEquals(0, result.totalSymptomDays)
        val birch = result.allergyImpacts.first { it.indicator == PollenIndicator.BIRCH }
        assertEquals(0, birch.overlapCount)
        assertEquals(listOf("Peanut"), result.allergenFrequency.map { it.name }, "the allergen itself is still counted")
    }

    @Test
    fun `user scenario tie-breaking 5 symptom days and 1 marked day`() {
        val dates = (1..5).map { "2026-06-${it.toString().padStart(2, '0')}" }
        val wbDate = "2026-06-10"

        val entries = dates.mapIndexed { i, d -> DiaryEntry(id = i.toLong() + 1, date = d) }

        val result = analyzeAtTallinn(
            entries = entries,
            symptomMarks = listOf(wbDate),
            allDiarySymptoms = felt(*entries.map { it.id }.toLongArray()),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenMeasurements = listOf(
                PollenIndicator.BIRCH.id,
                PollenIndicator.GRASS.id
            ).flatMap { id ->
                (dates + wbDate).map { d -> measured("${d}T10:00:00Z", "100", id) }
            }
        )

        assertEquals(2, result.dominantTriggers.size)
        assertTrue(result.dominantTriggers.contains(PollenIndicator.BIRCH))
        assertTrue(result.dominantTriggers.contains(PollenIndicator.GRASS))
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
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "100", PollenIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "100", PollenIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "1000", PollenIndicator.GRASS.id),
                measured("2026-06-02T10:00:00Z", "1000", PollenIndicator.GRASS.id)
            )
        )
        assertEquals(2, result.dominantTriggers.size)
        assertTrue(result.dominantTriggers.contains(PollenIndicator.BIRCH))
        assertTrue(result.dominantTriggers.contains(PollenIndicator.GRASS))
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
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "100", PollenIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "100", PollenIndicator.BIRCH.id),
                measured("2026-06-03T10:00:00Z", "10",  PollenIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "1000", PollenIndicator.GRASS.id),
                measured("2026-06-02T10:00:00Z", "0",    PollenIndicator.GRASS.id),
                measured("2026-06-03T10:00:00Z", "10",   PollenIndicator.GRASS.id)
            )
        )
        val birch = result.allergyImpacts.single { it.indicatorId == PollenIndicator.BIRCH.id }
        val grass = result.allergyImpacts.single { it.indicatorId == PollenIndicator.GRASS.id }
        assertEquals(2, result.totalSymptomDays)
        assertEquals(2, birch.overlapCount)
        assertEquals(1, grass.overlapCount)
        assertEquals(10f, birch.ratio, absoluteTolerance = 0.001f, message = "birch: 100 on symptom days over 10 on the other day")
        assertEquals(50f, grass.ratio, absoluteTolerance = 0.001f, message = "grass: 500 on symptom days over 10 on the other day")
        assertEquals(1, result.dominantTriggers.size)
        assertEquals(PollenIndicator.BIRCH, result.dominantTriggers.first())
        assertEquals(2, result.dominantCount)
    }

    @Test
    fun `multiple dominant triggers are returned in case of a complete tie`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "100", PollenIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "100", PollenIndicator.GRASS.id)
            )
        )
        assertEquals(2, result.dominantTriggers.size)
        assertTrue(result.dominantTriggers.contains(PollenIndicator.BIRCH))
        assertTrue(result.dominantTriggers.contains(PollenIndicator.GRASS))
        assertEquals(1, result.dominantCount)
    }

    @Test
    fun `tie-breaking uses highest ratio`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "100", PollenIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "50", PollenIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "100", PollenIndicator.GRASS.id),
                measured("2026-06-02T10:00:00Z", "40", PollenIndicator.GRASS.id)
            )
        )
        val birch = result.allergyImpacts.single { it.indicatorId == PollenIndicator.BIRCH.id }
        val grass = result.allergyImpacts.single { it.indicatorId == PollenIndicator.GRASS.id }
        assertEquals(1, result.totalSymptomDays)
        assertEquals(1, birch.overlapCount)
        assertEquals(1, grass.overlapCount)
        assertEquals(birch.strength, grass.strength)
        assertEquals(2.0f, birch.ratio, absoluteTolerance = 0.001f)
        assertEquals(2.5f, grass.ratio, absoluteTolerance = 0.001f)
        assertEquals(
            listOf(PollenIndicator.GRASS, PollenIndicator.BIRCH),
            result.allergyImpacts.map { it.indicator },
            "the higher ratio leads the tied impacts"
        )
        assertEquals(
            listOf(PollenIndicator.BIRCH, PollenIndicator.GRASS),
            result.dominantTriggers,
            "both tied triggers stay dominant in PollenValueOrdering - birch moderate before grass high"
        )
        assertEquals(1, result.dominantCount)
    }

    @Test
    fun `allergyImpact_countsDaysWithAnyPollen`() {
        val result = analyzeAtTallinn(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01")),
            allDiarySymptoms = felt(1L),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "1", PollenIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "0", PollenIndicator.GRASS.id)
            )
        )

        val birch = result.allergyImpacts.first { it.indicator == PollenIndicator.BIRCH }
        assertEquals(1, birch.overlapCount, "Birch should have 1 overlap day for a value of 1")

        val grass = result.allergyImpacts.first { it.indicator == PollenIndicator.GRASS }
        assertEquals(0, grass.overlapCount, "Grass should have 0 overlap days for a value of 0")
    }

    @Test
    fun `marked day pollen values average positive daily maxima only`() {
        val result = analyze(
            entries = emptyList(),
            symptomMarks = listOf("2026-06-01", "2026-06-02", "2026-06-03"),
            pollenMeasurements = listOf(
                measured("2026-06-01T08:00:00Z", "12", PollenIndicator.GRASS.id),
                measured("2026-06-01T12:00:00Z", "18", PollenIndicator.GRASS.id),
                measured("2026-06-02T08:00:00Z", "6", PollenIndicator.GRASS.id),
                measured("2026-06-03T08:00:00Z", "0", PollenIndicator.GRASS.id),
                measured("2026-06-01T08:00:00Z", "0", PollenIndicator.BIRCH.id),
                measured("2026-06-02T08:00:00Z", "-4", PollenIndicator.BIRCH.id)
            )
        )

        assertEquals(
            listOf(PollenValueSummary(PollenIndicator.GRASS, 12f, 2, 0, 2)),
            result.markedDayPollenValues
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
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "10", PollenIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "30", PollenIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "8", PollenIndicator.GRASS.id)
            )
        )

        assertEquals(listOf(sneezing, cough), result.allergySymptomPollenValues.map { it.symptom })
        assertEquals(
            listOf(
                PollenValueSummary(PollenIndicator.BIRCH, 20f, 2, 0, 2),
                PollenValueSummary(PollenIndicator.GRASS, 8f, 1, 0, 1)
            ),
            result.allergySymptomPollenValues[0].pollenValues
        )
        assertEquals(
            listOf(
                PollenValueSummary(PollenIndicator.GRASS, 8f, 1, 0, 1),
                PollenValueSummary(PollenIndicator.BIRCH, 30f, 1, 0, 1)
            ),
            result.allergySymptomPollenValues[1].pollenValues
        )
    }

    @Test
    fun `recorded symptom remains present when it has no qualifying pollen value`() {
        val cough = symptom(1, "Köha")
        val result = analyze(
            entries = listOf(DiaryEntry(id = 11, date = "2026-06-01")),
            symptoms = listOf(cough),
            allDiarySymptoms = listOf(DiarySymptom(diaryEntryId = 11, symptomId = cough.id)),
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "0", PollenIndicator.BIRCH.id)
            )
        )

        assertEquals(1, result.allergySymptomPollenValues.size)
        assertEquals(cough, result.allergySymptomPollenValues.single().symptom)
        assertTrue(result.allergySymptomPollenValues.single().pollenValues.isEmpty())
    }

    @Test
    fun `recorded symptom without a catalog record uses a stable fallback section`() {
        val result = analyze(
            entries = listOf(DiaryEntry(id = 11, date = "2026-06-01")),
            symptoms = emptyList(),
            allDiarySymptoms = listOf(DiarySymptom(diaryEntryId = 11, symptomId = 404)),
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "9", PollenIndicator.BIRCH.id)
            )
        )

        val summary = result.allergySymptomPollenValues.single()
        assertEquals(404L, summary.symptom.id)
        assertEquals("Märgitud sümptom", summary.symptom.nameEt)
        assertEquals("🤧", summary.symptom.icon)
        assertEquals(listOf(PollenValueSummary(PollenIndicator.BIRCH, 9f, 1, 0, 1)), summary.pollenValues)
    }

    @Test
    fun `unknown malformed non-finite and forecast pollen values are excluded from symptom summaries`() {
        val symptom = symptom(1, "Nohu")
        val result = analyze(
            entries = listOf(DiaryEntry(id = 11, date = "2026-06-01")),
            symptoms = listOf(symptom),
            allDiarySymptoms = listOf(DiarySymptom(diaryEntryId = 11, symptomId = symptom.id)),
            pollenMeasurements = listOf(
                measured("2026-06-01T08:00:00Z", "not-a-number", PollenIndicator.BIRCH.id),
                measured("2026-06-01T09:00:00Z", "NaN", PollenIndicator.GRASS.id),
                measured("2026-06-01T10:00:00Z", "Infinity", PollenIndicator.ALDER.id),
                measured("2026-06-01T11:00:00Z", "55", 999),
                measured("2026-06-01T11:30:00Z", "99", PollenIndicator.GRASS.id, isForecast = true),
                measured("2026-06-01T12:00:00Z", "7", PollenIndicator.MUGWORT.id)
            )
        )

        assertEquals(
            listOf(PollenValueSummary(PollenIndicator.MUGWORT, 7f, 1, 0, 1)),
            result.allergySymptomPollenValues.single().pollenValues
        )
    }

    @Test
    fun `summary pollen values fall back to taxonomy order when count and band are equal`() {
        val symptom = symptom(1, "Nohu")
        val result = analyze(
            entries = listOf(DiaryEntry(id = 11, date = "2026-06-01")),
            symptoms = listOf(symptom),
            allDiarySymptoms = listOf(DiarySymptom(diaryEntryId = 11, symptomId = symptom.id)),
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "4", PollenIndicator.HAZEL.id),
                measured("2026-06-01T10:00:00Z", "2", PollenIndicator.ALTERNARIA.id),
                measured("2026-06-01T10:00:00Z", "3", PollenIndicator.BIRCH.id)
            )
        )

        assertEquals(
            listOf(PollenIndicator.ALTERNARIA, PollenIndicator.BIRCH, PollenIndicator.HAZEL),
            result.allergySymptomPollenValues.single().pollenValues.map { it.indicator }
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
            pollenMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "5", PollenIndicator.ALTERNARIA.id),
                measured("2026-06-01T10:00:00Z", "3", PollenIndicator.GRASS.id),
                measured("2026-06-02T10:00:00Z", "4", PollenIndicator.GRASS.id)
            )
        )

        assertEquals(
            listOf(PollenIndicator.GRASS, PollenIndicator.ALTERNARIA),
            result.allergySymptomPollenValues.single().pollenValues.map { it.indicator }
        )
    }

    private fun analyze(
        entries: List<DiaryEntry>,
        symptomMarks: List<String> = emptyList(),
        allDiarySymptoms: List<DiarySymptom> = emptyList(),
        symptoms: List<SymptomRecord> = emptyList(),
        pollenMeasurements: List<PollenMeasurement>
    ): CorrelationResult = analyzeAtTallinn(
        entries = entries,
        symptomMarks = symptomMarks,
        allDiarySymptoms = allDiarySymptoms,
        symptoms = symptoms,
        allergens = emptyList(),
        pollenMeasurements = pollenMeasurements
    )

    private fun felt(vararg entryIds: Long) = entryIds.map { DiarySymptom(it, 1L, 4) }

    private fun symptom(id: Long, name: String) =
        SymptomRecord(id = id, nameEt = name, icon = "")

    private fun forecastRows() = listOf(
        measured("2026-06-01T00:00:00Z", "90", PollenIndicator.BIRCH.id, isForecast = true),
        measured("2026-06-03T00:00:00Z", "80", PollenIndicator.BIRCH.id, isForecast = true),
        measured("2026-06-01T00:00:00Z", "70", PollenIndicator.ALDER.id, isForecast = true)
    )

    private fun measured(
        dateTime: String,
        value: String,
        indicatorId: Int,
        isForecast: Boolean = false
    ): PollenMeasurement =
        PollenMeasurement(
            measured = dateTime,
            value = value,
            station = 23,
            indicator = indicatorId,
            isForecast = isForecast
        )
}
