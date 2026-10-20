package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PollenMeasurement
import org.junit.Assert.assertTrue
import org.junit.Test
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
        
        val nonSymptomDate = "2026-06-06"
        entries.add(DiaryEntry(id = 5, date = nonSymptomDate))
        pollen.add(measured(nonSymptomDate + "T10:00:00Z", "1", PollenIndicator.GRASS.id))
        pollen.add(measured(nonSymptomDate + "T10:00:00Z", "1", PollenIndicator.MUGWORT.id))

        val result = analyzeAtTallinn(
            entries = entries,
            allDiarySymptoms = (0L..4L).map { DiarySymptom(it, 1L, 4) },
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenMeasurements = pollen,
            startIso = "2026-06-01",
            endIso = "2026-06-06"
        )
        
        val grass = result.allergyImpacts.first { it.indicator == PollenIndicator.GRASS }
        val puju = result.allergyImpacts.first { it.indicator == PollenIndicator.MUGWORT }
        
        println("Grass: ratio=${grass.ratio}, overlapCount=${grass.overlapCount}, overlapRatio=${grass.overlapCount.toFloat()/5}")
        println("Puju: ratio=${puju.ratio}, overlapCount=${puju.overlapCount}, overlapRatio=${puju.overlapCount.toFloat()/3}")

        assertTrue("Grass should be dominant trigger, but got ${result.dominantTriggers}", 
            result.dominantTriggers.contains(PollenIndicator.GRASS))
    }

    private fun measured(dateTime: String, value: String, indicatorId: Int): PollenMeasurement =
        PollenMeasurement(
            measured = dateTime,
            value = value,
            station = 23,
            indicator = indicatorId
        )
}
