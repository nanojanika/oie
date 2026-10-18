package ee.nano.quality

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderBenchmarkExclusionSourceTest {

    @Test
    fun `every instrumented benchmark carries the annotation a run leaves out`() {
        val root = repoFile("oie/src/androidTest/kotlin")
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
    fun `the annotation is where the run argument names it`() {
        val annotation = repoFile("oie/src/androidTest/kotlin/ee/nano/RenderBenchmark.kt").readText()
        assertTrue(Regex("""^package ee\.nano$""", RegexOption.MULTILINE).containsMatchIn(annotation))
        assertTrue(annotation.contains("annotation class RenderBenchmark"))
    }
}
