package ee.nano.quality

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderBenchmarkExclusionSourceTest {

    @Test
    fun `every instrumented benchmark carries the annotation CI leaves out`() {
        val root = repoFile("androidApp/src/androidTest/kotlin")
        val benchmarks = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.nameWithoutExtension.endsWith("BenchmarkTest") }
            .toList()
        assertTrue("Found only ${benchmarks.size} benchmarks under $root", benchmarks.size >= 2)

        val unmarked = benchmarks.filterNot { file ->
            Regex("""@RenderBenchmark\s+class\s+${file.nameWithoutExtension}\b""").containsMatchIn(file.readText())
        }
        assertEquals("Annotate these benchmarks with @RenderBenchmark", emptyList<String>(), unmarked.map { it.name })
    }

    @Test
    fun `the workflow leaves out the annotation by the name it has`() {
        val annotation = repoFile("androidApp/src/androidTest/kotlin/ee/nano/RenderBenchmark.kt").readText()
        assertTrue(Regex("""^package ee\.nano$""", RegexOption.MULTILINE).containsMatchIn(annotation))
        assertTrue(annotation.contains("annotation class RenderBenchmark"))

        val workflow = repoFile(".github/workflows/instrumented-tests.yml").readText()
        val runs = workflow.lines().filter { it.trimStart().startsWith("script:") && it.contains(":androidApp:connectedDebugAndroidTest ") }
        assertEquals("one script line runs the connected tests", 1, runs.size)
        assertTrue(runs.single().contains("-Pandroid.testInstrumentationRunnerArguments.notAnnotation=ee.nano.RenderBenchmark "))
        assertTrue("A comma list for notClass leaves out only its first class through Gradle", !workflow.contains("notClass="))
    }
}
