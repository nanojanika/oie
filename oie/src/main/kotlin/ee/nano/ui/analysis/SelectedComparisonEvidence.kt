package ee.nano.ui.analysis

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.MedicationCohort

data class SelectedComparisonEvidence(
    val indicator: OieIndicator,
    val cohort: MedicationCohort,
    val exposedDates: Set<String>,
    val overlapDates: Set<String>
) {
    fun contributionType(date: String): ComparisonEvidenceType? = when (date) {
        in overlapDates -> ComparisonEvidenceType.SYMPTOM_OVERLAP
        in exposedDates -> ComparisonEvidenceType.EXPOSURE_ONLY
        else -> null
    }
}

enum class ComparisonEvidenceType {
    SYMPTOM_OVERLAP,
    EXPOSURE_ONLY
}
