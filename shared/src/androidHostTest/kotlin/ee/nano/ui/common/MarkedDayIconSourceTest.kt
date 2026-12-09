package ee.nano.ui.common

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MarkedDayIconSourceTest {

    @Test
    fun `the marked-day icon is the red cross emoji`() {
        assertEquals("⬤", MARKED_DAY_ICON)
    }

    @Test
    fun `no main source except the constant's own definition writes the marked-day glyph`() {
        val sources = mainSources()
        assertTrue("No Kotlin sources found under $MAIN_SOURCE_ROOTS", sources.isNotEmpty())
        val home = "ee/nano/ui/common/SymptomMarkIcons.kt"

        val offenders = sources.mapNotNull { (path, file) ->
            val text = file.readText()
            val glyphs = Regex(Regex.escape(MARKED_DAY_ICON)).findAll(text).count() +
                Regex("""\\u274[cC]""").findAll(text).count()
            val allowed = if (path == home) 1 else 0
            if (glyphs > allowed) "$path ($glyphs)" else null
        }

        assertTrue("Use MARKED_DAY_ICON instead of writing the glyph in:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `no main source draws a thin cross glyph`() {
        val crosses = Regex("""[✕✖✗✘]|\\u271[5-8]""")

        val offenders = mainSources()
            .map { (path, file) -> path to file.readText() }
            .filter { (_, text) -> crosses.containsMatchIn(text) }
            .map { it.first }
            .toList()

        assertTrue("Marked days use MARKED_DAY_ICON; found a thin cross in:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `the day cards and sparkline draw the shared icon, not their own cross`() {
        val usage = Regex("""(=|\()\s*MARKED_DAY_ICON\b""")
        listOf(
            "shared/src/commonMain/kotlin/ee/nano/ui/pollen/PollenHistoryView.kt",
            "shared/src/commonMain/kotlin/ee/nano/ui/pollen/PollenChartView.kt"
        ).forEach { path ->
            val source = repoFile(path).readText()
            assertFalse("$path still draws ✕ for a marked day", source.contains("\"✕\""))
            assertTrue("$path should draw MARKED_DAY_ICON", usage.containsMatchIn(source))
        }
    }

    @Test
    fun `the diary calendars draw the marked day as a real circle, not the glyph`() {
        listOf(
            "shared/src/commonMain/kotlin/ee/nano/ui/diary/SymptomCalendarGrid.kt",
            "shared/src/commonMain/kotlin/ee/nano/ui/diary/UnifiedDiaryCalendar.kt"
        ).forEach { path ->
            val source = repoFile(path).readText()
            assertFalse("$path still draws the glyph in a day cell", source.contains("MARKED_DAY_ICON"))
            assertTrue("$path should draw MarkedDayDot", source.contains("MarkedDayDot("))
        }
    }

    private fun mainSources(): List<Pair<String, File>> = MAIN_SOURCE_ROOTS.flatMap { rootPath ->
        val root = repoFile(rootPath)
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(root).invariantSeparatorsPath to it }
            .toList()
    }

    private companion object {
        val MAIN_SOURCE_ROOTS = listOf(
            "shared/src/commonMain/kotlin",
            "shared/src/androidMain/kotlin",
            "shared/src/iosMain/kotlin",
            "androidApp/src/main/kotlin",
        )
    }
}
