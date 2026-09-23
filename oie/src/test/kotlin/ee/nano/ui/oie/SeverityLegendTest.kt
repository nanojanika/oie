package ee.nano.ui.oie

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeverityLegendTest {

    @Test
    fun `known species carries its own ranges in Estonian`() {
        assertEquals(
            "Madal (< 7 tk/m³)",
            severityRangeLabel(OieSeverity.LOW, OieIndicator.GOOSEFOOT, AppLanguage.ET)
        )
        assertEquals(
            "Mõõdukas (7–10 tk/m³)",
            severityRangeLabel(OieSeverity.MODERATE, OieIndicator.GOOSEFOOT, AppLanguage.ET)
        )
        assertEquals(
            "Kõrge (> 10 tk/m³)",
            severityRangeLabel(OieSeverity.HIGH, OieIndicator.GOOSEFOOT, AppLanguage.ET)
        )
    }

    @Test
    fun `known species carries its own ranges in English`() {
        assertEquals(
            "Low (< 10 grains/m³)",
            severityRangeLabel(OieSeverity.LOW, OieIndicator.GRASS, AppLanguage.EN)
        )
        assertEquals(
            "Moderate (10–30 grains/m³)",
            severityRangeLabel(OieSeverity.MODERATE, OieIndicator.GRASS, AppLanguage.EN)
        )
        assertEquals(
            "High (> 30 grains/m³)",
            severityRangeLabel(OieSeverity.HIGH, OieIndicator.GRASS, AppLanguage.EN)
        )
    }

    @Test
    fun `null indicator leaves the bare level name`() {
        assertEquals("Mõõdukas", severityRangeLabel(OieSeverity.MODERATE, null, AppLanguage.ET))
        assertEquals("Moderate", severityRangeLabel(OieSeverity.MODERATE, null, AppLanguage.EN))
        assertEquals("Madal", severityRangeLabel(OieSeverity.LOW, null, AppLanguage.ET))
        assertEquals("High", severityRangeLabel(OieSeverity.HIGH, null, AppLanguage.EN))
    }

    @Test
    fun `every species prints whole-number thresholds`() {
        OieIndicator.entries.forEach { indicator ->
            listOf(OieSeverity.LOW, OieSeverity.MODERATE, OieSeverity.HIGH).forEach { level ->
                val range = severityRange(level, indicator)
                assertEquals("no trailing .0 in $indicator $level", false, range?.contains(".0"))
            }
        }
    }

    @Test
    fun `levels outside the three-band scale have no range`() {
        assertNull(severityRange(OieSeverity.NONE, OieIndicator.BIRCH))
        assertNull(severityRange(OieSeverity.VERY_HIGH, OieIndicator.BIRCH))
        assertEquals(
            "Ei tuvastatud",
            severityRangeLabel(OieSeverity.NONE, OieIndicator.BIRCH, AppLanguage.ET)
        )
    }

    @Test
    fun `the ranges agree with the classifier boundaries`() {
        assertEquals("7–10", severityRange(OieSeverity.MODERATE, OieIndicator.GOOSEFOOT))
        assertEquals(
            OieSeverity.MODERATE,
            OieSeverity.fromMeasured("7", OieIndicator.GOOSEFOOT)
        )
        assertEquals(
            OieSeverity.MODERATE,
            OieSeverity.fromMeasured("10", OieIndicator.GOOSEFOOT)
        )
        assertEquals(
            OieSeverity.HIGH,
            OieSeverity.fromMeasured("10.1", OieIndicator.GOOSEFOOT)
        )
    }

    @Test
    fun `every legend range agrees with the colour the classifier gives`() {
        OieIndicator.entries.forEach { indicator ->
            val (lowMod, modHigh) = indicator.getThresholds()
            assertEquals(
                "below $lowMod is Madal for $indicator",
                OieSeverity.LOW,
                OieSeverity.fromMeasured((lowMod - 1f).toString(), indicator)
            )
            assertEquals(
                "$lowMod itself is Mõõdukas for $indicator",
                OieSeverity.MODERATE,
                OieSeverity.fromMeasured(lowMod.toString(), indicator)
            )
            assertEquals(
                "$modHigh itself is still Mõõdukas for $indicator",
                OieSeverity.MODERATE,
                OieSeverity.fromMeasured(modHigh.toString(), indicator)
            )
            assertEquals(
                "above $modHigh is Kõrge for $indicator",
                OieSeverity.HIGH,
                OieSeverity.fromMeasured((modHigh + 1f).toString(), indicator)
            )
        }
    }
}
