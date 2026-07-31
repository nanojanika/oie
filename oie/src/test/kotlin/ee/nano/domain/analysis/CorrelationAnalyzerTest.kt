package ee.nano.domain.analysis

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.OieMeasurement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CorrelationAnalyzerTest {

    @Test
    fun `correlation analysis uses measured oie measurements only`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 8),
                DiaryEntry(id = 2, date = "2026-06-02", overallSeverity = 1)
            ),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "40", OieIndicator.BIRCH.id),
                measured("2026-06-01T12:00:00Z", "12", OieIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "4", OieIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "9", OieIndicator.GRASS.id)
            )
        )

        val birch = result.allergyImpacts.first { it.indicatorId == OieIndicator.BIRCH.id }
        assertEquals(OieIndicator.BIRCH, birch.indicator)
        assertEquals(40f, birch.symptomDayAvg, 0.001f)
        assertEquals(4f, birch.nonSymptomDayAvg, 0.001f)
        assertTrue(result.allergyImpacts.none { it.indicatorId == 0 })
    }

    @Test
    fun `unknown forecast-only species id is not promoted to a measured indicator`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 8)),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(measured("2026-06-01T10:00:00Z", "55", 999))
        )

        val unknown = result.allergyImpacts.single()
        assertEquals(999, unknown.indicatorId)
        assertNull(unknown.indicator)
    }

    @Test
    fun `overallSeverity 3 is counted as a symptom day`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 3)),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(measured("2026-06-01T10:00:00Z", "55", OieIndicator.BIRCH.id))
        )
        val birch = result.allergyImpacts.first { it.indicatorId == OieIndicator.BIRCH.id }
        assertEquals(55f, birch.symptomDayAvg, 0.001f)
        assertEquals(0f, birch.nonSymptomDayAvg, 0.001f)
        assertEquals(1, result.totalSymptomDays)
    }

    @Test
    fun `day with allergen entry is counted as a symptom day`() {
        val entry = DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 0)
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(entry),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = listOf(ee.nano.domain.model.AllergenEntry(id = 1, diaryEntryId = 1, name = "Peanut", category = ee.nano.domain.enum.AllergenCategory.FOOD)),
            oieMeasurements = listOf(measured("2026-06-01T10:00:00Z", "30", OieIndicator.BIRCH.id))
        )
        assertEquals(1, result.totalSymptomDays)
        val birch = result.allergyImpacts.first { it.indicatorId == OieIndicator.BIRCH.id }
        assertEquals(30f, birch.symptomDayAvg, 0.001f)
    }

    @Test
    fun `user scenario tie-breaking 5 symptom days and 1 wellbeing day`() {
        val dates = (1..5).map { "2026-06-%02d".format(it) }
        val wbDate = "2026-06-10"
        
        val entries = dates.mapIndexed { i, d -> DiaryEntry(id = i.toLong() + 1, date = d, overallSeverity = 8) }
        
        val result = CorrelationAnalyzer.analyze(
            entries = entries,
            symptomMarks = listOf(wbDate),
            allDiarySymptoms = emptyList(),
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
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 10),
                DiaryEntry(id = 2, date = "2026-06-02", overallSeverity = 10)
            ),
            allDiarySymptoms = emptyList(),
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
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 10),
                DiaryEntry(id = 2, date = "2026-06-02", overallSeverity = 10),
                DiaryEntry(id = 3, date = "2026-06-03", overallSeverity = 0)
            ),
            allDiarySymptoms = emptyList(),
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
        assertEquals(1, result.dominantTriggers.size)
        assertEquals(OieIndicator.BIRCH, result.dominantTriggers.first())
        assertEquals(2, result.dominantCount)
    }

    @Test
    fun `multiple dominant triggers are returned in case of a complete tie`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 10)
            ),
            allDiarySymptoms = emptyList(),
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
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 10),
                DiaryEntry(id = 2, date = "2026-06-02", overallSeverity = 0)
            ),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "100", OieIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "50", OieIndicator.BIRCH.id),
                measured("2026-06-01T10:00:00Z", "100", OieIndicator.GRASS.id),
                measured("2026-06-02T10:00:00Z", "40", OieIndicator.GRASS.id)
            )
        )
        assertTrue(result.dominantTriggers.contains(OieIndicator.GRASS))
    }

    @Test
    fun `allergyImpact_countsDaysWithAnyOie`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 3)),
            allDiarySymptoms = emptyList(),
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

    private fun measured(dateTime: String, value: String, indicatorId: Int): OieMeasurement =
        OieMeasurement(
            measured = dateTime,
            value = value,
            station = 23,
            indicator = indicatorId
        )
}
