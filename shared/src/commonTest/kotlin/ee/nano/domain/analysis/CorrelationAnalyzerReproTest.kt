package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PollenMeasurement
import kotlin.test.Test
import kotlin.test.assertEquals
import ee.nano.testsupport.analyzeAtTallinn

class CorrelationAnalyzerReproTest {

    @Test
    fun `prefer higher overlapCount when overlapRatio is tied`() {
        val entries = mutableListOf<DiaryEntry>()
        val pollen = mutableListOf<PollenMeasurement>()
        
        val symptomDates = listOf("2026-06-01", "2026-06-02", "2026-06-03", "2026-06-04", "2026-06-05")
        symptomDates.forEachIndexed { i, date ->
            entries.add(DiaryEntry(id = i.toLong(), date = date))
            
            pollen.add(measured(date + "T10:00:00Z", "10", PollenIndicator.GRASS.id))
            
            if (i < 3) {
                pollen.add(measured(date + "T10:00:00Z", "20", PollenIndicator.MUGWORT.id))
            }
        }
        
        val diaryDayWithoutSymptoms = "2026-06-06"
        entries.add(DiaryEntry(id = 5, date = diaryDayWithoutSymptoms))
        pollen.add(measured(diaryDayWithoutSymptoms + "T10:00:00Z", "1", PollenIndicator.GRASS.id))
        pollen.add(measured(diaryDayWithoutSymptoms + "T10:00:00Z", "1", PollenIndicator.MUGWORT.id))

        val result = analyzeAtTallinn(
            entries = entries,
            allDiarySymptoms = (0L..4L).map { DiarySymptom(it, 1L, 4) },
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenMeasurements = pollen,
            startIso = "2026-06-01",
            endIso = "2026-06-06"
        )
        
        assertEquals(listOf(PollenIndicator.GRASS), result.dominantTriggers, "Grass alone should be the dominant trigger")
        assertEquals(5, result.dominantCount)

        val grass = result.allergyImpacts.first { it.indicator == PollenIndicator.GRASS }
        val puju = result.allergyImpacts.first { it.indicator == PollenIndicator.MUGWORT }
        
        assertEquals(1f, grass.overlapRatio, absoluteTolerance = 0.001f, message = "grass: all 5 symptom days have grass")
        assertEquals(1f, puju.overlapRatio, absoluteTolerance = 0.001f, message = "mugwort: all 3 symptom days with a mugwort reading have mugwort")
        assertEquals(5, grass.overlapCount)
        assertEquals(3, puju.overlapCount)
        assertEquals(listOf(PollenIndicator.GRASS, PollenIndicator.MUGWORT), result.allergyImpacts.map { it.indicator })
    }

    private fun measured(dateTime: String, value: String, indicatorId: Int): PollenMeasurement =
        PollenMeasurement(
            measured = dateTime,
            value = value,
            station = 23,
            indicator = indicatorId
        )
}
