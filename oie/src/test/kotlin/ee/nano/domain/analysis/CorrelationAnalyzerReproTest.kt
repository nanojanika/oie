package ee.nano.domain.analysis

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.OieMeasurement
import org.junit.Assert.assertTrue
import org.junit.Test
import ee.nano.testsupport.analyzeAtTallinn

class CorrelationAnalyzerReproTest {

    @Test
    fun `prefer higher overlapCount when overlapRatio is tied`() {
        
        val entries = mutableListOf<DiaryEntry>()
        val oie = mutableListOf<OieMeasurement>()
        
        val symptomDates = listOf("2026-06-01", "2026-06-02", "2026-06-03", "2026-06-04", "2026-06-05")
        symptomDates.forEachIndexed { i, date ->
            entries.add(DiaryEntry(id = i.toLong(), date = date))
            
            oie.add(measured(date + "T10:00:00Z", "10", OieIndicator.GRASS.id))
            
            if (i < 3) {
                oie.add(measured(date + "T10:00:00Z", "20", OieIndicator.MUGWORT.id))
            }
        }
        
        val nonSymptomDate = "2026-06-06"
        entries.add(DiaryEntry(id = 5, date = nonSymptomDate))
        oie.add(measured(nonSymptomDate + "T10:00:00Z", "1", OieIndicator.GRASS.id))
        oie.add(measured(nonSymptomDate + "T10:00:00Z", "1", OieIndicator.MUGWORT.id))

        val result = analyzeAtTallinn(
            entries = entries,
            allDiarySymptoms = (0L..4L).map { DiarySymptom(it, 1L, 4) },
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = oie,
            startIso = "2026-06-01",
            endIso = "2026-06-06"
        )
        
        val grass = result.allergyImpacts.first { it.indicator == OieIndicator.GRASS }
        val puju = result.allergyImpacts.first { it.indicator == OieIndicator.MUGWORT }
        
        println("Grass: ratio=${grass.ratio}, overlapCount=${grass.overlapCount}, overlapRatio=${grass.overlapCount.toFloat()/5}")
        println("Puju: ratio=${puju.ratio}, overlapCount=${puju.overlapCount}, overlapRatio=${puju.overlapCount.toFloat()/3}")

        assertTrue("Grass should be dominant trigger, but got ${result.dominantTriggers}", 
            result.dominantTriggers.contains(OieIndicator.GRASS))
    }

    private fun measured(dateTime: String, value: String, indicatorId: Int): OieMeasurement =
        OieMeasurement(
            measured = dateTime,
            value = value,
            station = 23,
            indicator = indicatorId
        )
}
