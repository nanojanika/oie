package ee.nano.ui.analysis.components

import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.MedicationRecord
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class DailySummaryBottomSheetTest {

    @Test
    fun `the day sheet names a catalog medication in the app language and a custom one as typed`() {
        val catalog = MedicationRecord(id = 1, name = "Tsetirisiin (Zyrtec)")
        val custom = MedicationRecord(id = 2, name = "Tsetirisiin (Zyrtec)", isCustom = true)

        assertEquals("Cetirizine (Zyrtec)", dailySummaryMedicationLabel(catalog, AppLanguage.EN))
        assertEquals("Tsetirisiin (Zyrtec)", dailySummaryMedicationLabel(catalog, AppLanguage.ET))
        assertEquals("Tsetirisiin (Zyrtec)", dailySummaryMedicationLabel(custom, AppLanguage.EN))
    }

    @Test
    fun `a day without a dose says none was scheduled, or names the course that runs without one`() {
        val day = DailyEffectiveness(
            date = "2026-06-09",
            dominantPollen = null,
            pollenSeverity = PollenSeverity.NONE,
            hasSymptoms = false,
            symptoms = emptyList(),
            isMedicationDay = false,
            medications = emptyList()
        )
        val running = day.copy(isMedicationCourseActive = true, runningMedications = listOf(MedicationRecord(id = 1, name = "Tsetirisiin (Zyrtec)")))

        assertEquals("No dose scheduled this day", dailySummaryNoDoseText(day, AppLanguage.EN))
        assertEquals("Sel päeval ravimiannust ette nähtud pole", dailySummaryNoDoseText(day, AppLanguage.ET))
        assertEquals("Medication course running (Cetirizine (Zyrtec)), no dose scheduled this day", dailySummaryNoDoseText(running, AppLanguage.EN))
        assertEquals(
            "Ravimikuur käib (Tsetirisiin (Zyrtec)), sel päeval annust ette nähtud pole",
            dailySummaryNoDoseText(running, AppLanguage.ET)
        )
    }
}
