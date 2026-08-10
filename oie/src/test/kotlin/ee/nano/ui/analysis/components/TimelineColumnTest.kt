package ee.nano.ui.analysis.components

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineColumnTest {

    @Test
    fun `accessibility label follows the selected language`() {
        val day = day(
            dominantOie = OieIndicator.BIRCH,
            oieSeverity = OieSeverity.HIGH,
            hasSymptoms = true,
            takenMedication = true
        )

        assertEquals(
            "2026-08-10: Oie: Birch (High), Symptoms recorded, Medication taken",
            timelineAccessibilityLabel(day, AppLanguage.EN)
        )
        assertEquals(
            "2026-08-10: Õietolm: Kask (Kõrge), Sümptomid märgitud, Ravim võetud",
            timelineAccessibilityLabel(day, AppLanguage.ET)
        )
    }

    @Test
    fun `accessibility label distinguishes unknown oie from no oie`() {
        val unknownOie = day(
            dominantOie = null,
            oieSeverity = OieSeverity.HIGH
        )
        val noOie = day(
            dominantOie = null,
            oieSeverity = OieSeverity.NONE
        )

        assertEquals(
            "2026-08-10: Oie: Unknown type (High), No symptoms recorded, Medication not taken",
            timelineAccessibilityLabel(unknownOie, AppLanguage.EN)
        )
        assertEquals(
            "2026-08-10: Oie: None (Not detected), No symptoms recorded, Medication not taken",
            timelineAccessibilityLabel(noOie, AppLanguage.EN)
        )
    }

    private fun day(
        dominantOie: OieIndicator?,
        oieSeverity: OieSeverity,
        hasSymptoms: Boolean = false,
        takenMedication: Boolean = false,
    ) = DailyEffectiveness(
        date = "2026-08-10",
        dominantOie = dominantOie,
        oieSeverity = oieSeverity,
        hasSymptoms = hasSymptoms,
        symptoms = emptyList(),
        takenMedication = takenMedication,
        medications = emptyList()
    )
}
