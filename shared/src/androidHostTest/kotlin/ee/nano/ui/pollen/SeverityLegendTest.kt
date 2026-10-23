package ee.nano.ui.pollen

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeverityLegendTest {

    @Test
    fun `known species carries its own ranges in Estonian`() {
        assertEquals(
            "Madal (< 7 tk/m³)",
            severityRangeLabel(PollenSeverity.LOW, PollenIndicator.GOOSEFOOT, AppLanguage.ET)
        )
        assertEquals(
            "Mõõdukas (7–10 tk/m³)",
            severityRangeLabel(PollenSeverity.MODERATE, PollenIndicator.GOOSEFOOT, AppLanguage.ET)
        )
        assertEquals(
            "Kõrge (> 10 tk/m³)",
            severityRangeLabel(PollenSeverity.HIGH, PollenIndicator.GOOSEFOOT, AppLanguage.ET)
        )
    }

    @Test
    fun `known species carries its own ranges in English`() {
        assertEquals(
            "Low (< 10 particles/m³)",
            severityRangeLabel(PollenSeverity.LOW, PollenIndicator.GRASS, AppLanguage.EN)
        )
        assertEquals(
            "Moderate (10–30 particles/m³)",
            severityRangeLabel(PollenSeverity.MODERATE, PollenIndicator.GRASS, AppLanguage.EN)
        )
        assertEquals(
            "High (> 30 particles/m³)",
            severityRangeLabel(PollenSeverity.HIGH, PollenIndicator.GRASS, AppLanguage.EN)
        )
    }

    @Test
    fun `null indicator leaves the bare level name`() {
        assertEquals("Mõõdukas", severityRangeLabel(PollenSeverity.MODERATE, null, AppLanguage.ET))
        assertEquals("Moderate", severityRangeLabel(PollenSeverity.MODERATE, null, AppLanguage.EN))
        assertEquals("Madal", severityRangeLabel(PollenSeverity.LOW, null, AppLanguage.ET))
        assertEquals("High", severityRangeLabel(PollenSeverity.HIGH, null, AppLanguage.EN))
    }

    @Test
    fun `every species prints whole-number thresholds`() {
        PollenIndicator.entries.forEach { indicator ->
            listOf(PollenSeverity.LOW, PollenSeverity.MODERATE, PollenSeverity.HIGH).forEach { level ->
                val range = severityRange(level, indicator)
                assertEquals("no trailing .0 in $indicator $level", false, range?.contains(".0"))
            }
        }
    }

    @Test
    fun `not detected has no range, only a label`() {
        assertNull(severityRange(PollenSeverity.NONE, PollenIndicator.BIRCH))
        assertEquals(
            "Ei tuvastatud",
            severityRangeLabel(PollenSeverity.NONE, PollenIndicator.BIRCH, AppLanguage.ET)
        )
    }

    @Test
    fun `the ranges agree with the classifier boundaries`() {
        assertEquals("7–10", severityRange(PollenSeverity.MODERATE, PollenIndicator.GOOSEFOOT))
        assertEquals(
            PollenSeverity.MODERATE,
            PollenSeverity.fromMeasured(7f, PollenIndicator.GOOSEFOOT)
        )
        assertEquals(
            PollenSeverity.MODERATE,
            PollenSeverity.fromMeasured(10f, PollenIndicator.GOOSEFOOT)
        )
        assertEquals(
            PollenSeverity.HIGH,
            PollenSeverity.fromMeasured(10.1f, PollenIndicator.GOOSEFOOT)
        )
    }

    @Test
    fun `every legend range agrees with the colour the classifier gives`() {
        PollenIndicator.entries.forEach { indicator ->
            val (lowMod, modHigh) = indicator.getThresholds()
            assertEquals(
                "below $lowMod is Madal for $indicator",
                PollenSeverity.LOW,
                PollenSeverity.fromMeasured(lowMod - 1f, indicator)
            )
            assertEquals(
                "$lowMod itself is Mõõdukas for $indicator",
                PollenSeverity.MODERATE,
                PollenSeverity.fromMeasured(lowMod, indicator)
            )
            assertEquals(
                "$modHigh itself is still Mõõdukas for $indicator",
                PollenSeverity.MODERATE,
                PollenSeverity.fromMeasured(modHigh, indicator)
            )
            assertEquals(
                "above $modHigh is Kõrge for $indicator",
                PollenSeverity.HIGH,
                PollenSeverity.fromMeasured(modHigh + 1f, indicator)
            )
        }
    }

    @Test
    fun `the generic scale prints the classifier's own 10 and 100`() {
        val generic = PollenSeverity.GENERIC_THRESHOLDS
        assertEquals("< 10", severityRange(PollenSeverity.LOW, generic))
        assertEquals("10–100", severityRange(PollenSeverity.MODERATE, generic))
        assertEquals("> 100", severityRange(PollenSeverity.HIGH, generic))
        assertNull(severityRange(PollenSeverity.NONE, generic))
        assertEquals(PollenSeverity.LOW, PollenSeverity.fromForecast(9.9f, null))
        assertEquals(PollenSeverity.MODERATE, PollenSeverity.fromForecast(10f, null))
        assertEquals(PollenSeverity.MODERATE, PollenSeverity.fromForecast(100f, null))
        assertEquals(PollenSeverity.HIGH, PollenSeverity.fromForecast(100.1f, null))
    }
}
