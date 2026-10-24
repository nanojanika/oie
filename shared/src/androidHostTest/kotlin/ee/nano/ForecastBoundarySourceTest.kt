package ee.nano

import ee.nano.testsupport.repoFile
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForecastBoundarySourceTest {

    @Test
    fun `measured pollen source files do not depend on forecast models or repositories`() {
        val measuredFiles = listOf(
            "shared/src/commonMain/kotlin/ee/nano/data/remote/PollenRepository.kt",
            "shared/src/commonMain/kotlin/ee/nano/data/remote/PollenApiService.kt"
        )

        measuredFiles.forEach { relativePath ->
            val text = repoFile(relativePath).readText()
            assertFalse("$relativePath must not import forecast types", text.contains("PollenForecast"))
            assertFalse("$relativePath must not call forecast repository reads", text.contains("getLatestForecast"))
        }
    }

    @Test
    fun `analysis and export packages do not import forecast models by default`() {
        val sourceText = listOf(
            "shared/src/commonMain/kotlin/ee/nano/domain/analysis",
            "shared/src/commonMain/kotlin/ee/nano/domain/usecase/ExportCsvUseCase.kt"
        ).flatMap { repoFile(it).sourceFiles() }
            .joinToString("\n") { it.readText() }

        assertFalse(sourceText.contains("import ee.nano.domain.model.PollenForecast"))
        assertFalse(sourceText.contains("import ee.nano.domain.repository.IPollenForecastRepository"))
        assertFalse(sourceText.contains("PollenForecastRepository"))
    }

    @Test
    fun `forecast localization avoids numerical confidence claims`() {
        val text = repoFile("shared/src/commonMain/kotlin/ee/nano/util/strings/ForecastStrings.kt").readText()

        assertFalse(text.contains("confidence", ignoreCase = true))
        assertFalse(text.contains("accuracy", ignoreCase = true))
        assertFalse(text.contains("täpsus", ignoreCase = true))
        assertFalse(text.contains("usaldus", ignoreCase = true))
        assertFalse(text.contains("%"))
        assertTrue(text.contains("Latest measured data:"))
    }

    private fun File.sourceFiles(): List<File> =
        if (isDirectory) walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() else listOf(this)
}
