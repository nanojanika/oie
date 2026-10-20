package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.PollenMeasurement
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ee.nano.testsupport.analyzeAtTallinn

class QuickMarkVisibilityTest {

    @Test
    fun `quick mark only does not create recorded symptom summaries`() {
        val result = analyzeAtTallinn(
            entries = emptyList(),
            symptomMarks = listOf("2026-06-01"),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenMeasurements = listOf(measured("2026-06-01T10:00:00Z", "12", PollenIndicator.GRASS.id))
        )

        assertTrue(result.allergySymptomPollenValues.isEmpty())
        assertFalse(result.markedDayPollenValues.isEmpty())
    }

    private fun measured(dateTime: String, value: String, indicatorId: Int, isForecast: Boolean = false): PollenMeasurement =
        PollenMeasurement(
            measured = dateTime,
            value = value,
            station = 23,
            indicator = indicatorId,
            isForecast = isForecast
        )
}
