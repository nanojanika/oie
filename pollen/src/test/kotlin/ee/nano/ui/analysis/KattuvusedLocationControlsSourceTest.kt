package ee.nano.ui.analysis

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KattuvusedLocationControlsSourceTest {

    @Test
    fun `the overlaps explanation is rendered on the Kattuvused tab and nowhere else`() {
        val main = repoFile("pollen/src/main/kotlin")
        val code = main.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .associate { it.relativeTo(main).invariantSeparatorsPath to kotlinWithoutComments(it.readText()) }
        fun filesWith(token: Regex) = code.filterValues { token.containsMatchIn(it) }.keys

        val keyFiles = filesWith(Regex(Regex.escape("\"analysis.overlaps_location_info\"")))
        assertTrue("the strings table moved; update STRINGS_TABLE", STRINGS_TABLE in keyFiles)
        assertTrue(
            "the explanation must be rendered from the Kattuvused tab's own content",
            KATTUVUSED_CONTENT in keyFiles
        )
        val renderers = filesWith(Regex("""\bOverlapsLocationInfo\s*\(|\bOVERLAPS_LOCATION_INFO_TAG\b"""))
        val elsewhere = (keyFiles - STRINGS_TABLE + renderers) - KATTUVUSED_CONTENT
        assertEquals(
            "only the Kattuvused tab may show the overlaps explanation - Tabel and Trendid do not " +
                "compute overlaps",
            emptySet<String>(),
            elsewhere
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

    private companion object {
        const val KATTUVUSED_CONTENT = "ee/nano/ui/analysis/CorrelationContent.kt"
        const val STRINGS_TABLE = "ee/nano/util/strings/AnalysisStrings.kt"
    }
}
