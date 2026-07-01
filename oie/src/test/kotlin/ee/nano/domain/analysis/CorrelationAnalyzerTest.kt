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

        val birch = result.indicatorCorrelations.first { it.indicatorId == OieIndicator.BIRCH.id }
        assertEquals(OieIndicator.BIRCH, birch.indicator)
        assertEquals(40f, birch.symptomDayAvg, 0.001f)
        assertEquals(4f, birch.nonSymptomDayAvg, 0.001f)
        assertTrue(result.indicatorCorrelations.none { it.indicatorId == 0 })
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

        val unknown = result.indicatorCorrelations.single()
        assertEquals(999, unknown.indicatorId)
        assertNull(unknown.indicator)
    }

    private fun measured(dateTime: String, value: String, indicatorId: Int): OieMeasurement =
        OieMeasurement(
            measured = dateTime,
            value = value,
            station = 23,
            indicator = indicatorId
        )
}
