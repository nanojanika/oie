package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenMeasurement
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.util.Locale

@RunWith(Parameterized::class)
class CorrelationStrengthBandsTest(private val overlapDays: Int, private val value: String, private val expected: CorrelationStrength) {

    @Test
    fun `the overlap share and the marked-day average give the level`() {
        val days = (1..MARKED_DAYS).map { String.format(Locale.ROOT, "2026-05-%02d", it) }
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = days.map { DatedStation(it, PollenStation.TALLINN) },
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = mapOf(
                PollenStation.TALLINN to days.mapIndexed { i, day ->
                    PollenMeasurement(
                        measured = "${day}T10:00:00Z",
                        value = if (i < overlapDays) value else "0",
                        station = PollenStation.TALLINN.id,
                        indicator = PollenIndicator.BIRCH.id,
                    )
                }
            ),
            startIso = days.first(),
            endIso = days.last(),
        )

        assertEquals(expected, result.markedDayCorrelations.single { it.indicatorId == PollenIndicator.BIRCH.id }.strength)
    }

    companion object {
        const val MARKED_DAYS = 20

        @JvmStatic
        @Parameterized.Parameters(name = "{0}/20 days at {1} is {2}")
        fun cases(): List<Array<Any>> = listOf(
            arrayOf(0, "50", CorrelationStrength.NONE),
            arrayOf(2, "50", CorrelationStrength.NONE),
            arrayOf(3, "50", CorrelationStrength.LOW),
            arrayOf(6, "50", CorrelationStrength.LOW),
            arrayOf(7, "50", CorrelationStrength.MODERATE),
            arrayOf(12, "50", CorrelationStrength.MODERATE),
            arrayOf(13, "50", CorrelationStrength.HIGH),
            arrayOf(6, "1", CorrelationStrength.LOW),
            arrayOf(8, "1", CorrelationStrength.MODERATE),
            arrayOf(9, "1", CorrelationStrength.HIGH),
            arrayOf(12, "1", CorrelationStrength.HIGH),
            arrayOf(13, "1", CorrelationStrength.HIGH),
            arrayOf(10, "10", CorrelationStrength.MODERATE),
            arrayOf(10, "9.9", CorrelationStrength.HIGH),
        )
    }
}
