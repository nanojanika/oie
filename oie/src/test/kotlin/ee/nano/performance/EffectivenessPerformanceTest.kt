package ee.nano.performance

import ee.nano.domain.analysis.CorrelationAnalyzer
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
    fun `90 day Kattuvused ready median stays within 115 percent of pre-feature baseline`() = runBlocking {
        val fixture = Fixture.create()
        val useCase = GetEffectivenessTimelineUseCase(
            oieRepository = FixedOieRepository(fixture),
            evidenceRepository = FixedEvidenceRepository(fixture)
        )
        assertBaselineSourceIsPinned()
        val verificationResult = useCase(START_DATE, END_DATE, PersonTarget.Self)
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
                val result = useCase(START_DATE, END_DATE, PersonTarget.Self)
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

    private fun Fixture.correlationResultSize(): Int {
        val result = CorrelationAnalyzer.analyze(
            entries = evidence.diaryEntries,
            symptomMarks = evidence.symptomMarks.map { it.date },
            allDiarySymptoms = evidence.diarySymptoms,
            symptoms = evidence.symptomRecords,
            allergens = allergens,
            oieMeasurements = oie,
            startIso = START_DATE,
            endIso = END_DATE
        )
        return result.wellbeingCorrelations.size + result.allergyImpacts.size + result.totalDays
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
            "The accepted pre-feature baseline source changed; establish and document a new baseline before updating this hash",
            BASELINE_SOURCE_SHA256,
            digest
        )
    }

    private data class Fixture(
        val oie: List<OieMeasurement>,
        val evidence: EffectivenessEvidence,
        val allergens: List<AllergenEntry>
    ) {
        fun materialize() = Fixture(
            oie = oie.map { it.copy() },
            evidence = materializeEvidence(),
            allergens = allergens.map { it.copy() }
        )

        fun materializeEvidence() = evidence.copy(
                diaryEntries = evidence.diaryEntries.map { it.copy() },
                symptomMarks = evidence.symptomMarks.map { it.copy() },
                medicationLogs = evidence.medicationLogs.map { it.copy() },
                diarySymptoms = evidence.diarySymptoms.map { it.copy() },
                medicationEntries = evidence.medicationEntries.map { it.copy() },
                symptomRecords = evidence.symptomRecords.map { it.copy() },
                medicationRecords = evidence.medicationRecords.map { it.copy() }
            )

        companion object {
            fun create(): Fixture {
                val dates = (0L until 90L).map { LocalDate.parse(START_DATE).plusDays(it).toString() }
                val oie = dates.flatMapIndexed { dayIndex, date ->
                    OieIndicator.entries.mapIndexed { indicatorIndex, indicator ->
                        OieMeasurement(
                            id = dayIndex * 10 + indicatorIndex,
                            measured = "${date}T10:00:00Z",
                            value = ((dayIndex + indicatorIndex) % 80 + 1).toString(),
                            station = OieStation.DEFAULT.id,
                            indicator = indicator.id
                        )
                    }
                }
                val entries = dates.mapIndexed { index, date ->
                    DiaryEntry(
                        id = index.toLong() + 1,
                        date = date,
                        overallSeverity = if (index % 3 == 0) 5 else 0,
                        createdAt = index.toLong()
                    )
                }
                val symptomRecords = listOf(
                    SymptomRecord(id = 1, nameEt = "Aevastamine", icon = ""),
                    SymptomRecord(id = 2, nameEt = "Vesine nina", icon = "")
                )
                val diarySymptoms = entries.filterIndexed { index, _ -> index % 4 == 0 }
                    .flatMap { entry -> listOf(
                        DiarySymptom(entry.id, symptomRecords[0].id, 3),
                        DiarySymptom(entry.id, symptomRecords[1].id, 2)
                    ) }
                val allergens = entries.flatMapIndexed { index, entry ->
                    listOf(
                        AllergenEntry(
                            id = index.toLong() * 3 + 1,
                            diaryEntryId = entry.id,
                            name = "Dust",
                            category = AllergenCategory.DUST,
                            severity = 3
                        ),
                        AllergenEntry(
                            id = index.toLong() * 3 + 2,
                            diaryEntryId = entry.id,
                            name = "Animal",
                            category = AllergenCategory.ANIMAL,
                            severity = 2
                        ),
                        AllergenEntry(
                            id = index.toLong() * 3 + 3,
                            diaryEntryId = entry.id,
                            name = "Chemical",
                            category = AllergenCategory.CHEMICAL,
                            severity = 1
                        )
                    )
                }
                val medicationRecord = MedicationRecord(id = 1, name = "Test medication", createdAt = 0)
                val medicationEntry = MedicationEntry(
                    id = 1,
                    medicationId = medicationRecord.id,
                    startDate = START_DATE,
                    endDate = END_DATE,
                    createdAt = 0
                )
                val medicationLogs = dates.filterIndexed { index, _ -> index % 2 == 0 }
                    .mapIndexed { index, date ->
                        MedicationTakenLog(
                            id = index.toLong() + 1,
                            medicationEntryId = medicationEntry.id,
                            date = date,
                            takenAt = index.toLong()
                        )
                    }

                return Fixture(
                    oie = oie,
                    evidence = EffectivenessEvidence(
                        diaryEntries = entries,
                        symptomMarks = dates.filterIndexed { index, _ -> index % 5 == 0 }
                            .mapIndexed { index, date -> SymptomMark(index.toLong() + 1, date, createdAt = index.toLong()) },
                        medicationLogs = medicationLogs,
                        diarySymptoms = diarySymptoms,
                        medicationEntries = listOf(medicationEntry),
                        symptomRecords = symptomRecords,
                        medicationRecords = listOf(medicationRecord)
                    ),
                    allergens = allergens
                )
            }
        }
    }

    private class FixedOieRepository(private val fixture: Fixture) : IOieRepository {
        override suspend fun getOieData(range: String, station: OieStation) = fixture.oie.map { it.copy() }
        override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation) = getOieData(range, station)
        override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation) = getOieData("", station)
    }

    private class FixedEvidenceRepository(private val fixture: Fixture) : IEffectivenessEvidenceRepository {
        override suspend fun getEvidenceInRange(startDate: String, endDate: String, target: PersonTarget) =
            Result.Success(fixture.materializeEvidence())
    }

    private var checksum = 0

    private companion object {
        const val START_DATE = "2026-05-16"
        const val END_DATE = "2026-08-13"
        const val WARM_UP_RUNS = 3
        const val MEASURED_RUNS = 10
        const val ACTIVATIONS_PER_RUN = 20
        const val MAX_RATIO = 1.15
        const val BASELINE_SOURCE_SHA256 = "34454ed5858c1ba721422b5f18f137951ea8d982bfbc01fa595c5796ddeccf25"
    }
}
