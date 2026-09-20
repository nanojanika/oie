package ee.nano.domain.analysis

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.OieMeasurement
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
            oieMeasurements = listOf(measured("2026-06-01T10:00:00Z", "12", OieIndicator.GRASS.id))
        )

        assertTrue(result.allergySymptomOieValues.isEmpty())
        assertFalse(result.markedDayOieValues.isEmpty())
    }

    private fun measured(dateTime: String, value: String, indicatorId: Int, isForecast: Boolean = false): OieMeasurement =
        OieMeasurement(
            measured = dateTime,
            value = value,
            station = 23,
            indicator = indicatorId,
            isForecast = isForecast
        )
}
