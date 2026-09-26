package ee.nano.util

import ee.nano.util.strings.*
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppStringsKeyUsageTest {

    private val definedKeys: Set<String> = listOf(
        NavStrings,
        ForecastStrings,
        OieStrings,
        DiaryStrings,
        MedicationStrings,
        AnalysisStrings,
        SettingsStrings,
        CommonStrings,
        NotificationStrings,
        EffectivenessStrings
    ).flatMap { it.keys }.toSet()

    private val literalKeyCall = Regex("""AppStrings\.(?:get|getPlural)\(\s*"([^"\\]*)"\s*[,)]""")

    @Test
    fun `every literal key passed to AppStrings is defined in a string map`() {
        val sourceRoot = projectFile("oie/src/main/kotlin")
        val sources = sourceRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("No Kotlin sources found under $sourceRoot", sources.isNotEmpty())

        var checked = 0
        val missing = sources.flatMap { file ->
            val text = file.readText()
            literalKeyCall.findAll(text)
                .filterNot { '$' in it.groupValues[1] }
                .onEach { checked++ }
                .filterNot { it.groupValues[1] in definedKeys }
                .map { match ->
                    val line = text.substring(0, match.range.first).count { it == '\n' } + 1
                    "${match.groupValues[1]} at ${file.relativeTo(sourceRoot)}:$line"
                }
                .toList()
        }

        assertTrue("Scan found no literal AppStrings keys; the pattern is probably broken", checked > 0)
        assertTrue(
            "AppStrings keys used in code but defined in no string map:\n" + missing.joinToString("\n"),
            missing.isEmpty()
        )
    }

    private fun projectFile(relativePath: String): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("Could not locate the project root from ${File("").absolutePath}")
        }
        return File(dir, relativePath)
    }
}
