package ee.nano.domain.model

import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation

data class EffectivenessAnalysis(
    val timeline: List<DailyEffectiveness>,
    val pollenComparisons: List<PollenComparison>,
    val unavailableStations: Set<PollenStation> = emptySet(),
    val selectedStation: PollenStation? = null,
    val savedCopyUpTo: String? = null,
    val deviceRecordsOnly: Boolean = false,
    val filter: OverlapFilter = OverlapFilter(),
    val filterGaps: List<FilterGap> = emptyList()
) {
    val failedSelectedStation: PollenStation?
        get() = selectedStation?.takeIf { it in unavailableStations }
}

enum class FilterGap {
    SYMPTOM,
    MEDICINE,
    INDICATOR,
    NO_INDICATOR_CHOSEN
}

const val MIN_EXPOSURE_DAYS = 1

data class PollenComparison(
    val indicator: PollenIndicator,
    val evidence: ComparisonEvidence,
    val leftOutDays: Int = 0,
    val alsoOtherMedicineDays: Int = 0
) {
    val hasDays: Boolean get() = evidence.hasExposure || leftOutDays > 0
}

sealed interface ComparisonEvidence {
    val medicationStats: MedicationCohortStats
    val nonMedicationStats: MedicationCohortStats

    val hasExposure: Boolean
        get() = medicationStats.denominator >= MIN_EXPOSURE_DAYS || nonMedicationStats.denominator >= MIN_EXPOSURE_DAYS

    data class Comparable(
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
    val pollenAvg: Float = 0f,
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
