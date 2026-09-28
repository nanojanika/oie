package ee.nano.performance

import ee.nano.domain.analysis.CorrelationAnalyzer
import ee.nano.domain.analysis.DatedStation
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.EffectivenessEvidence
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.Result
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.testsupport.FixedEvidenceRepository
import ee.nano.testsupport.FixedOieRepository
import ee.nano.testsupport.SEASON_END_DATE
import ee.nano.testsupport.SEASON_START_DATE
import ee.nano.testsupport.SeasonFixture
import java.time.LocalDate
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class EffectivenessPerformanceTest {

    @Test
    fun `90 day Recorded Patterns ready diagnostic remains repeatable`() = runBlocking {
        val fixture = SeasonFixture.create()
        val useCase = GetEffectivenessTimelineUseCase(
            oieRepository = FixedOieRepository(fixture),
            evidenceRepository = FixedEvidenceRepository(fixture)
        )
        assertBaselineSourceIsPinned()
        val verificationResult = useCase(SEASON_START_DATE, SEASON_END_DATE, PersonTarget.Self)
        assertTrue(verificationResult is Result.Success)
        val verificationAnalysis = (verificationResult as Result.Success).data
        assertEquals(90, verificationAnalysis.timeline.size)
        assertEquals(OieIndicator.entries.size, verificationAnalysis.oieComparisons.size)
        verificationAnalysis.oieComparisons.forEach { comparison ->
            assertEquals(45, comparison.evidence.medicationStats.denominator)
            assertEquals(45, comparison.evidence.nonMedicationStats.denominator)
            assertTrue(comparison.evidence.medicationStats.numerator in 1 until 45)
            assertTrue(comparison.evidence.nonMedicationStats.numerator in 1 until 45)
        }
        val benchmarkDispatcher = Executors.newFixedThreadPool(2).asCoroutineDispatcher()

        suspend fun baselineActivation(): Int = withContext(benchmarkDispatcher) {
            fixture.materialize().correlationResultSize()
        }

        suspend fun featureActivation(): Int = coroutineScope {
            val correlation = async(benchmarkDispatcher) { fixture.materialize().correlationResultSize() }
            val effectiveness = async(benchmarkDispatcher) {
                val result = useCase(SEASON_START_DATE, SEASON_END_DATE, PersonTarget.Self)
                check(result is Result.Success)
                result.data.timeline.size + result.data.oieComparisons.size
            }
            correlation.await() + effectiveness.await()
        }

        val baselineColdMs: Double
        val featureColdMs: Double
        val baselineRuns = mutableListOf<Double>()
        val featureRuns = mutableListOf<Double>()
        try {
            baselineColdMs = measureBatch(1, ::baselineActivation)
            featureColdMs = measureBatch(1, ::featureActivation)

            repeat(WARM_UP_RUNS) {
                measureBatch(ACTIVATIONS_PER_RUN, ::baselineActivation)
                measureBatch(ACTIVATIONS_PER_RUN, ::featureActivation)
            }

            repeat(MEASURED_RUNS) { index ->
                if (index % 2 == 0) {
                    baselineRuns += measureBatch(ACTIVATIONS_PER_RUN, ::baselineActivation)
                    featureRuns += measureBatch(ACTIVATIONS_PER_RUN, ::featureActivation)
                } else {
                    featureRuns += measureBatch(ACTIVATIONS_PER_RUN, ::featureActivation)
                    baselineRuns += measureBatch(ACTIVATIONS_PER_RUN, ::baselineActivation)
                }
            }
        } finally {
            benchmarkDispatcher.close()
        }
        val baselineMedianMs = baselineRuns.median()
        val featureMedianMs = featureRuns.median()
        val limitMs = baselineMedianMs * MAX_RATIO
        val ratio = featureMedianMs / baselineMedianMs
        val passed = featureMedianMs <= limitMs

        println(
            "EFFECTIVENESS_BENCHMARK " +
                "fixtureDays=90 warmups=$WARM_UP_RUNS measured=$MEASURED_RUNS " +
                "activationsPerRun=$ACTIVATIONS_PER_RUN " +
                "baselineCommit=5e92cb0 baselineColdMs=${baselineColdMs.format()} " +
                "featureColdMs=${featureColdMs.format()} " +
                "baselineMedianMs=${baselineMedianMs.format()} " +
                "featureMedianMs=${featureMedianMs.format()} " +
                "baselineRangeMs=${baselineRuns.min().format()}..${baselineRuns.max().format()} " +
                "featureRangeMs=${featureRuns.min().format()}..${featureRuns.max().format()} " +
                "ratio=${ratio.format()} limitRatio=${MAX_RATIO.format()} " +
                "result=${if (passed) "PASS" else "FAIL"}"
        )

    }

    private suspend fun measureBatch(iterations: Int, block: suspend () -> Int): Double {
        val started = System.nanoTime()
        repeat(iterations) { checksum = checksum xor block() }
        return (System.nanoTime() - started) / 1_000_000.0 / iterations
    }

    private fun SeasonFixture.correlationResultSize(): Int {
        val result = CorrelationAnalyzer.analyze(
            entries = evidence.diaryEntries,
            symptomMarks = evidence.symptomMarks.map {
                DatedStation(it.date, OieStation.fromIdOrDefault(it.stationId))
            },
            allDiarySymptoms = evidence.diarySymptoms,
            symptoms = evidence.symptomRecords,
            allergens = allergens,
            oieByStation = recordStationIds()
                .associate { OieStation.fromIdOrDefault(it) to oie },
            startIso = SEASON_START_DATE,
            endIso = SEASON_END_DATE
        )
        return result.markedDayCorrelations.size + result.allergyImpacts.size + result.totalDays
    }

    private fun List<Double>.median(): Double = sorted().let { values ->
        (values[values.size / 2 - 1] + values[values.size / 2]) / 2.0
    }

    private fun Double.format(): String = "%.3f".format(java.util.Locale.ROOT, this)

    private fun assertBaselineSourceIsPinned() {
        val candidates = listOf(
            File("src/main/kotlin/ee/nano/domain/analysis/CorrelationAnalyzer.kt"),
            File("oie/src/main/kotlin/ee/nano/domain/analysis/CorrelationAnalyzer.kt")
        )
        val source = candidates.firstOrNull(File::isFile)
            ?: error("CorrelationAnalyzer source not found from ${File(".").absolutePath}")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(source.readBytes())
            .joinToString("") { "%02x".format(it) }
        assertEquals(
            "The accepted CorrelationAnalyzer source changed; establish and document a new baseline before updating this hash",
            BASELINE_SOURCE_SHA256,
            digest
        )
    }

    private var checksum = 0

    private companion object {
        const val WARM_UP_RUNS = 3
        const val MEASURED_RUNS = 10
        const val ACTIVATIONS_PER_RUN = 20
        const val MAX_RATIO = 1.15
        const val BASELINE_SOURCE_SHA256 = "5ead60f271abe270968698239edcef367dc80624725494d43fc6024defe6103e"
    }
}
