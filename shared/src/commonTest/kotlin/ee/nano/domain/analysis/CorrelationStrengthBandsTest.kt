package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenMeasurement
import ee.nano.testsupport.assertEachRow
import kotlin.test.Test
import kotlin.test.assertEquals

class CorrelationStrengthBandsTest {

    private data class Case(val overlapDays: Int, val value: String, val expected: CorrelationStrength)

    @Test
    fun `the overlap share and the marked-day average give the level`() {
        assertEachRow(cases(), { (overlapDays, value, expected) -> "$overlapDays/20 days at $value is $expected" }) { (overlapDays, value, expected) ->
            val days = (1..MARKED_DAYS).map { "2026-05-${it.toString().padStart(2, '0')}" }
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
    }

    companion object {
        const val MARKED_DAYS = 20
    }

    private fun cases(): List<Case> = listOf(
        Case(0, "50", CorrelationStrength.NONE),
        Case(2, "50", CorrelationStrength.NONE),
        Case(3, "50", CorrelationStrength.LOW),
        Case(6, "50", CorrelationStrength.LOW),
        Case(7, "50", CorrelationStrength.MODERATE),
        Case(12, "50", CorrelationStrength.MODERATE),
        Case(13, "50", CorrelationStrength.HIGH),
        Case(6, "1", CorrelationStrength.LOW),
        Case(8, "1", CorrelationStrength.MODERATE),
        Case(9, "1", CorrelationStrength.HIGH),
        Case(12, "1", CorrelationStrength.HIGH),
        Case(13, "1", CorrelationStrength.HIGH),
        Case(10, "10", CorrelationStrength.MODERATE),
        Case(10, "9.9", CorrelationStrength.HIGH),
    )
}
