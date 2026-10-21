package ee.nano.domain.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ComparisonEvidenceTest {

    private fun stats(cohort: MedicationCohort, exposedDays: Int) =
        MedicationCohortStats(cohort, numerator = 0, denominator = exposedDays, rate = 0f)

    private fun evidence(medicationDays: Int, nonMedicationDays: Int) = ComparisonEvidence.Comparable(
        stats(MedicationCohort.MEDICATION, medicationDays),
        stats(MedicationCohort.NON_MEDICATION, nonMedicationDays)
    )

    @Test
    fun `one exposed day in either cohort alone is exposure`() {
        assertTrue(evidence(medicationDays = MIN_EXPOSURE_DAYS, nonMedicationDays = 0).hasExposure, "medication cohort only")
        assertTrue(evidence(medicationDays = 0, nonMedicationDays = MIN_EXPOSURE_DAYS).hasExposure, "no-medication cohort only")
    }

    @Test
    fun `no exposed day in either cohort is no exposure`() {
        assertFalse(evidence(medicationDays = 0, nonMedicationDays = 0).hasExposure)
    }
}
