package ee.nano.ui.analysis

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.MedicationCohort

data class SelectedComparisonEvidence(
    val indicator: OieIndicator,
    val cohort: MedicationCohort,
    val exposedDates: Set<String>,
    val overlapDates: Set<String>
)

fun SelectedComparisonEvidence.isOverlap(date: String) = date in overlapDates
fun SelectedComparisonEvidence.isExposed(date: String) = date in exposedDates

