package ee.nano.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MarkedDayIconSourceTest {

    @Test
    fun `the marked-day icon is the red cross emoji`() {
        assertEquals("❌", MARKED_DAY_ICON)
    }

    @Test
    fun `no main source except the constant's own definition writes the marked-day glyph`() {
        val sourceRoot = projectFile("oie/src/main/kotlin")
        val sources = sourceRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("No Kotlin sources found under $sourceRoot", sources.isNotEmpty())
        val home = "ee/nano/ui/common/SymptomMarkIcons.kt"

        val offenders = sources.mapNotNull { file ->
            val text = file.readText()
            val glyphs = Regex(Regex.escape(MARKED_DAY_ICON)).findAll(text).count() +
                Regex("""\\u274[cC]""").findAll(text).count()
            val allowed = if (file.relativeTo(sourceRoot).invariantSeparatorsPath == home) 1 else 0
            if (glyphs > allowed) "${file.relativeTo(sourceRoot).invariantSeparatorsPath} ($glyphs)" else null
        }

        assertTrue("Use MARKED_DAY_ICON instead of writing the glyph in:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `no main source draws a thin cross glyph except the quick-mark delete note`() {
        val sourceRoot = projectFile("oie/src/main/kotlin")
        val allowed = setOf("ee/nano/ui/diary/QuickMarkLocationDialog.kt")
        val crosses = Regex("""[✕✖✗✘]|\\u271[5-8]""")

        val offenders = sourceRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(sourceRoot).invariantSeparatorsPath to it.readText() }
            .filter { (path, text) -> path !in allowed && crosses.containsMatchIn(text) }
            .map { it.first }
            .toList()

        assertTrue("Marked days use MARKED_DAY_ICON; found a thin cross in:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `the calendar, day cards and sparkline draw the shared icon, not their own cross`() {
        val usage = Regex("""(=|\()\s*MARKED_DAY_ICON\b""")
        listOf(
            "oie/src/main/kotlin/ee/nano/ui/diary/SymptomCalendarGrid.kt",
            "oie/src/main/kotlin/ee/nano/ui/oie/OieHistoryView.kt",
            "oie/src/main/kotlin/ee/nano/ui/oie/OieChartView.kt"
        ).forEach { path ->
            val source = projectFile(path).readText()
            assertFalse("$path still draws ✕ for a marked day", source.contains("\"✕\""))
            assertTrue("$path should draw MARKED_DAY_ICON", usage.containsMatchIn(source))
        }
    }

    private fun projectFile(relativePath: String): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("Could not locate the project root from ${File("").absolutePath}")
        }
        return File(dir, relativePath)
    }
}
