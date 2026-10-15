package ee.nano.ui.analysis.components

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
}
