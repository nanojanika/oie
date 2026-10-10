package ee.nano.ui.analysis

import android.os.SystemClock
import android.util.Log
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import ee.nano.domain.analysis.AllergenCount
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.analysis.CorrelationStrength
import ee.nano.domain.analysis.DayValue
import ee.nano.domain.analysis.IndicatorCorrelation
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.ComparisonEvidence
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.MedicationCohort
import ee.nano.domain.model.MedicationCohortStats
import ee.nano.domain.model.OieComparison
import ee.nano.domain.model.SymptomDayCount
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.MedicationRecord
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Locale.ROOT

class RecordedPatternsRenderBenchmarkTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun candidateActivationToComparisonAndTimelineReady() {
        val fixture = Fixture.create()
        val active = mutableStateOf(false)

        composeRule.setContent {
            if (active.value) {
                MaterialTheme {
                    CorrelationResultCard(
                        result = fixture.correlation,
                        timelineState = EffectivenessTimelineUiState.Success(fixture.effectiveness),
                        selectedEvidence = null,
                        onTimelineRetry = {},
                        onTimelineDayClick = {}
                    )
                }
            }
        }

        val coldMs = activate(active)
        repeat(WARM_UP_RUNS) { activate(active) }
        val runs = List(MEASURED_RUNS) { activate(active) }
        val median = runs.sorted().let { (it[4] + it[5]) / 2.0 }

        assertEquals(90, fixture.effectiveness.timeline.size)
        assertEquals(OieIndicator.entries.size, fixture.effectiveness.oieComparisons.size)
        assertTrue(
            "Candidate median ${median.format()} ms exceeds the 115% limit ${MAX_MEDIAN_MS.format()} ms",
            median <= MAX_MEDIAN_MS
        )
        Log.i(
            TAG,
            "role=candidate source=$CANDIDATE_SOURCE device=Medium_Phone_API_37 " +
                "fixture=recorded_patterns_90_day_v1 " +
                "boundary=activate_to_comparison_and_timeline_ready warmups=$WARM_UP_RUNS " +
                "runs=${runs.joinToString(",") { it.format() }} medianMs=${median.format()} coldMs=${coldMs.format()}"
        )
    }

    private fun activate(active: androidx.compose.runtime.MutableState<Boolean>): Double {
        composeRule.runOnIdle { active.value = false }
        val started = SystemClock.elapsedRealtimeNanos()
        composeRule.runOnIdle { active.value = true }
        composeRule.onNodeWithTag("medication-comparison-ready").assertExists()
        composeRule.onNodeWithTag("recorded-patterns-timeline-ready").assertExists()
        return (SystemClock.elapsedRealtimeNanos() - started) / 1_000_000.0
    }

    private fun Double.format() = "%.3f".format(ROOT, this)

    private data class Fixture(
        val correlation: CorrelationResult,
        val effectiveness: EffectivenessAnalysis
    ) {
        companion object {
            fun create(): Fixture {
                val dates = (0L until 90L).map { LocalDate.of(2026, 5, 16).plusDays(it).toString() }
                val symptom = SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧")
                val correlations = OieIndicator.entries.mapIndexed { index, indicator ->
                    IndicatorCorrelation(
                        indicatorId = indicator.id,
                        indicator = indicator,
                        strength = CorrelationStrength.MODERATE,
                        overlapCount = 30 + index,
                        overlapRatio = (30f + index) / 90f,
                        markedDayAvg = 24f + index,
                        nonMarkedDayAvg = 12f + index,
                        ratio = 2f,
                        dataPoints = dates.mapIndexed { day, date -> DayValue(date, ((day + index) % 80 + 1).toFloat()) },
                        symptomFrequencies = listOf(SymptomDayCount(symptom, 30))
                    )
                }
                val correlation = CorrelationResult(
                    markedDayCorrelations = correlations,
                    allergyImpacts = correlations,
                    dominantTriggers = OieIndicator.entries.toList(),
                    dominantStrength = CorrelationStrength.MODERATE,
                    dominantCount = 30,
                    symptomFrequency = listOf(ee.nano.domain.analysis.SymptomFrequency(symptom, 45, 20, 25)),
                    allergenFrequency = listOf(AllergenCount("Dust", AllergenCategory.DUST, 30)),
                    timeOfDayPattern = emptyMap(),
                    totalEntries = 90,
                    totalSymptomDays = 45,
                    totalDays = 90,
                    markedDayCount = 30,
                    markedDayMedicatedCount = 10,
                    markedDayNonMedicatedCount = 20,
                    isOieDataAvailable = true
                )
                val timeline = dates.mapIndexed { index, date ->
                    val indicator = OieIndicator.entries[index % OieIndicator.entries.size]
                    DailyEffectiveness(
                        date = date,
                        dominantOie = indicator,
                        oieSeverity = OieSeverity.MODERATE,
                        hasSymptoms = index % 3 == 0,
                        symptoms = if (index % 3 == 0) listOf(SymptomRecord(nameEt = symptom.nameEt, icon = "🤧")) else emptyList(),
                        takenMedication = index % 2 == 0,
                        medications = if (index % 2 == 0) listOf(MedicationRecord(name = "Test medication")) else emptyList(),
                        oieMeasurements = OieIndicator.entries.associateWith { ((index + it.id) % 80 + 1).toFloat() }
                    )
                }
                val comparisons = OieIndicator.entries.map { indicator ->
                    val medExposed = dates.filterIndexed { index, _ -> index % 2 == 0 }.toSet()
                    val nonMedExposed = dates.filterIndexed { index, _ -> index % 2 != 0 }.toSet()
                    val medOverlap = medExposed.filterIndexed { index, _ -> index % 3 == 0 }.toSet()
                    val nonMedOverlap = nonMedExposed.filterIndexed { index, _ -> index % 3 == 0 }.toSet()
                    val medStats = MedicationCohortStats(
                        MedicationCohort.MEDICATION,
                        medOverlap.size,
                        medExposed.size,
                        medOverlap.size.toFloat() / medExposed.size,
                        medExposed,
                        medOverlap
                    )
                    val nonMedStats = MedicationCohortStats(
                        MedicationCohort.NON_MEDICATION,
                        nonMedOverlap.size,
                        nonMedExposed.size,
                        nonMedOverlap.size.toFloat() / nonMedExposed.size,
                        nonMedExposed,
                        nonMedOverlap
                    )
                    OieComparison(
                        indicator,
                        ComparisonEvidence.Comparable(
                            medStats,
                            nonMedStats,
                            medStats.rate - nonMedStats.rate
                        )
                    )
                }
                return Fixture(correlation, EffectivenessAnalysis(timeline, comparisons))
            }
        }
    }

    private companion object {
        const val TAG = "RECORDED_PATTERNS_BENCHMARK"
        const val WARM_UP_RUNS = 3
        const val MEASURED_RUNS = 10
        const val BASELINE_MEDIAN_MS = 133.599
        const val MAX_RATIO = 1.15
        const val MAX_MEDIAN_MS = BASELINE_MEDIAN_MS * MAX_RATIO
        const val CANDIDATE_SOURCE = "sha256-ac7561823b68f0435db3a37ffec0ee2fd58a7681efbb6d5d272190ad4100ddf6"
    }
}
