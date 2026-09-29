package ee.nano.ui.analysis

import ee.nano.domain.analysis.OieValueSummary
import ee.nano.domain.analysis.SymptomOieSummary
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun `accessibility text identifies symptom pollen average and localized unit`() {
        val oieValue = OieValueSummary(OieIndicator.BIRCH, 12.5f)

        assertEquals(
            "Aevastamine: Kask, keskmine mõõdetud väärtus 12,5 tk/m³ (0 korda: 0 ravimiga, 0 ravimita, 0 korda mõõdetud)",
            oieValueAccessibilityText("Aevastamine", oieValue, AppLanguage.ET)
        )
        assertEquals(
            "Sneezing: Birch, average measured value 12.5 particles/m³ (0 times: 0 with medication, 0 without, 0 times measured)",
            oieValueAccessibilityText("Sneezing", oieValue, AppLanguage.EN)
        )
    }

    @Test
    fun `accessibility formatting preserves placeholder-like custom symptom text`() {
        val oieValue = OieValueSummary(OieIndicator.BIRCH, 4f)

        assertEquals(
            "Custom {oie} {value} {unit}: Birch, average measured value 4 particles/m³ (0 times: 0 with medication, 0 without, 0 times measured)",
            oieValueAccessibilityText(
                "Custom {oie} {value} {unit}",
                oieValue,
                AppLanguage.EN
            )
        )
    }

    @Test
    fun `strong allergen hint shows when only the marked-day card has a band tie-break`() {
        val tieBreak = listOf(
            OieValueSummary(OieIndicator.BIRCH, 5f, totalCount = 2),
            OieValueSummary(OieIndicator.GRASS, 50f, totalCount = 2)
        )
        val noTieBreak = SymptomOieSummary(
            symptom = SymptomRecord(id = 1, nameEt = "Nohu", icon = ""),
            oieValues = listOf(
                OieValueSummary(OieIndicator.BIRCH, 5f, totalCount = 3),
                OieValueSummary(OieIndicator.GRASS, 50f, totalCount = 1)
            ),
            totalCount = 3
        )

        assertTrue(showStrongAllergenHint(tieBreak, listOf(noTieBreak)))
        assertTrue(showStrongAllergenHint(emptyList(), listOf(noTieBreak.copy(oieValues = tieBreak))))
        assertFalse(showStrongAllergenHint(noTieBreak.oieValues, listOf(noTieBreak)))
        assertFalse(showStrongAllergenHint(emptyList(), emptyList()))
    }
}
