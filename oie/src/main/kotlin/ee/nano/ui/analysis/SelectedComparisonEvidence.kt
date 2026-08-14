package ee.nano.ui.analysis

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.MedicationCohort

data class SelectedComparisonEvidence(
    val indicator: OieIndicator,
    val cohort: MedicationCohort,
    val exposedDates: Set<String>,
    val overlapDates: Set<String>,
    val filter: ComparisonEvidenceType = ComparisonEvidenceType.SYMPTOM_OVERLAP
) {
    fun contributionType(date: String): ComparisonEvidenceType? = when (date) {
        in overlapDates -> if (filter == ComparisonEvidenceType.SYMPTOM_OVERLAP) ComparisonEvidenceType.SYMPTOM_OVERLAP else null
        in exposedDates -> if (filter == ComparisonEvidenceType.EXPOSURE_ONLY && date !in overlapDates) ComparisonEvidenceType.EXPOSURE_ONLY else null
        else -> null
    }
}

enum class ComparisonEvidenceType {
    SYMPTOM_OVERLAP,
    EXPOSURE_ONLY
}
