package ee.nano.domain.model

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation

data class EffectivenessAnalysis(
    val timeline: List<DailyEffectiveness>,
    val oieComparisons: List<OieComparison>,
    val unavailableStations: Set<OieStation> = emptySet(),
    val selectedStation: OieStation? = null
) {
    val failedSelectedStation: OieStation?
        get() = selectedStation?.takeIf { it in unavailableStations }
}

const val MIN_EXPOSURE_DAYS = 1

data class OieComparison(
    val indicator: OieIndicator,
    val evidence: ComparisonEvidence
)

sealed interface ComparisonEvidence {
    val medicationStats: MedicationCohortStats
    val nonMedicationStats: MedicationCohortStats

    data class Comparable(
        override val medicationStats: MedicationCohortStats,
        override val nonMedicationStats: MedicationCohortStats,
        val difference: Float
    ) : ComparisonEvidence

    data class Insufficient(
        override val medicationStats: MedicationCohortStats,
        override val nonMedicationStats: MedicationCohortStats
    ) : ComparisonEvidence
}

data class MedicationCohortStats(
    val cohort: MedicationCohort,
    val numerator: Int,
    val denominator: Int,
    val rate: Float,
    val exposedDates: Set<String> = emptySet(),
    val overlapDates: Set<String> = emptySet(),
    val markedDayCount: Int = 0,
    val symptomCount: Int = 0,
    val oieAvg: Float = 0f,
    val symptomFrequencies: List<SymptomDayCount> = emptyList()
)

data class SymptomDayCount(
    val symptom: SymptomRecord,
    val count: Int
)

enum class MedicationCohort {
    MEDICATION,
    NON_MEDICATION
}
