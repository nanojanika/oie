package ee.nano.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComparisonEvidenceTest {

    private fun stats(cohort: MedicationCohort, exposedDays: Int) =
        MedicationCohortStats(cohort, numerator = 0, denominator = exposedDays, rate = 0f)

    private fun evidence(medicationDays: Int, nonMedicationDays: Int) = ComparisonEvidence.Comparable(
        stats(MedicationCohort.MEDICATION, medicationDays),
        stats(MedicationCohort.NON_MEDICATION, nonMedicationDays),
        difference = 0f
    )

    @Test
    fun `one exposed day in either cohort alone is exposure`() {
        assertTrue("medication cohort only", evidence(medicationDays = MIN_EXPOSURE_DAYS, nonMedicationDays = 0).hasExposure)
        assertTrue("no-medication cohort only", evidence(medicationDays = 0, nonMedicationDays = MIN_EXPOSURE_DAYS).hasExposure)
    }

    @Test
    fun `no exposed day in either cohort is no exposure`() {
        assertFalse(evidence(medicationDays = 0, nonMedicationDays = 0).hasExposure)
    }
}
