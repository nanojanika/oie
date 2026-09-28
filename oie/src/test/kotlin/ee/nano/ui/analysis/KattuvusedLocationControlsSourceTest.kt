package ee.nano.ui.analysis

import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KattuvusedLocationControlsSourceTest {

    @Test
    fun `both shared-context call sites on the analysis screen still show the location control`() {
        val text = repoFile(
            "oie/src/main/kotlin/ee/nano/ui/analysis/CorrelationSectionContent.kt"
        ).readText()

        assertEquals(
            "CorrelationSectionContent must pass showPlace = true at BOTH call sites - the " +
                "collapsed summary chip and the expanded button row. The shared location control " +
                "section keeps the location buttons on Analüüs including the Kattuvused tab; " +
                "they still decide the pollen of days without records.",
            2,
            Regex("showPlace\\s*=\\s*true").findAll(text).count()
        )
        assertFalse(
            "showPlace must not become false or conditional on this screen",
            Regex("showPlace\\s*=\\s*(false|!)").containsMatchIn(text)
        )
    }

    @Test
    fun `the control row is not rendered per tab`() {
        val text = repoFile(
            "oie/src/main/kotlin/ee/nano/ui/analysis/CorrelationSectionContent.kt"
        ).readText()

        val controlsAt = text.indexOf("SharedContextExpandedControls(")
        val tabRowAt = text.indexOf("SecondaryTabRow(")
        assertTrue("SharedContextExpandedControls call not found", controlsAt > 0)
        assertTrue("SecondaryTabRow call not found", tabRowAt > 0)
        assertTrue(
            "the shared control row must be rendered above the tab row, not inside a tab",
            controlsAt < tabRowAt
        )

        val controlsBlock = text.substring(controlsAt, tabRowAt)
        assertFalse(
            "the location control must not be gated on which tab is selected",
            controlsBlock.contains("selectedTabIndex")
        )
    }

    @Test
    fun `the overlaps explanation is rendered on the Kattuvused tab and nowhere else`() {
        val key = "analysis.overlaps_location_info"

        assertTrue(
            "the explanation must be rendered from the Kattuvused tab's own content",
            repoFile("oie/src/main/kotlin/ee/nano/ui/analysis/CorrelationContent.kt")
                .readText().contains(key)
        )
        assertFalse(
            "Tabel and Trendid must not show the overlaps explanation - they do not compute overlaps",
            repoFile("oie/src/main/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt")
                .readText().contains(key)
        )
    }

    @Test
    fun `the explanation names the medication comparison and what the buttons still decide`() {
        val key = "analysis.overlaps_location_info"
        val en = AppStrings.get(key, AppLanguage.EN)
        val et = AppStrings.get(key, AppLanguage.ET)

        assertNotEquals("the English copy is missing", key, en)
        assertNotEquals("the Estonian copy is missing", key, et)
        assertTrue(
            "the English copy must mention the medication comparison and how it uses location",
            en.contains("medication comparison", ignoreCase = true)
        )
        assertTrue("the Estonian copy must mention the medication comparison too", et.contains("ravimivõrdlus", ignoreCase = true))
        assertTrue("the English copy must say days without records use the selected location", en.contains("Days without records", ignoreCase = true))
        assertTrue("the Estonian copy must say days without records use the selected location", et.contains("kirjeid pole", ignoreCase = true))
    }
}
