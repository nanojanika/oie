package ee.nano.ui.analysis

import ee.nano.domain.analysis.OieValueSummary
import ee.nano.domain.enum.OieIndicator
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class SymptomOiePresentationTest {

    @Test
    fun `average formatter follows language and removes unnecessary decimals`() {
        assertEquals("15", formatOieAverage(15f, AppLanguage.ET))
        assertEquals("12,5", formatOieAverage(12.5f, AppLanguage.ET))
        assertEquals("12.5", formatOieAverage(12.5f, AppLanguage.EN))
        assertEquals("12.4", formatOieAverage(12.44f, AppLanguage.EN))
    }

    @Test
    fun `accessibility text identifies symptom oie average and localized unit`() {
        val oieValue = OieValueSummary(OieIndicator.BIRCH, 12.5f)

        assertEquals(
            "Aevastamine: Kask, keskmine mõõdetud väärtus 12,5 tk/m³ (0 korda: 0 ravimiga, 0 ravimita, 0 korda mõõdetud)",
            oieValueAccessibilityText("Aevastamine", oieValue, AppLanguage.ET)
        )
        assertEquals(
            "Sneezing: Birch, average measured value 12.5 grains/m³ (0 times: 0 with medication, 0 without, 0 times measured)",
            oieValueAccessibilityText("Sneezing", oieValue, AppLanguage.EN)
        )
    }

    @Test
    fun `accessibility formatting preserves placeholder-like custom symptom text`() {
        val oieValue = OieValueSummary(OieIndicator.BIRCH, 4f)

        assertEquals(
            "Custom {oie} {value} {unit}: Birch, average measured value 4 grains/m³ (0 times: 0 with medication, 0 without, 0 times measured)",
            oieValueAccessibilityText(
                "Custom {oie} {value} {unit}",
                oieValue,
                AppLanguage.EN
            )
        )
    }
}
