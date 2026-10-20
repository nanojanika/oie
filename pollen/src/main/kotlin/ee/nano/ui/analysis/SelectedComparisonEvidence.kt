package ee.nano.ui.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.MedicationCohort

data class SelectedComparisonEvidence(
    val indicator: PollenIndicator,
    val cohort: MedicationCohort,
    val exposedDates: Set<String>,
    val overlapDates: Set<String>
)

fun SelectedComparisonEvidence.isOverlap(date: String) = date in overlapDates
fun SelectedComparisonEvidence.isExposed(date: String) = date in exposedDates

