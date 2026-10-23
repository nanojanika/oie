package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NoCommentSourceTest {

    private val root = repoFile("oie/src")

    private fun sourcesIn(vararg sets: String): List<File> = sets.flatMap { set ->
        File(root, set).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    private fun productionSources() = sourcesIn("main", "debug")

    private fun testSources() = sourcesIn("test", "androidTest")

    private fun commentLines(code: String): List<Int> {
        val stripped = kotlinWithoutComments(code)
        val lines = sortedSetOf<Int>()
        var line = 1
        code.forEachIndexed { index, c ->
            if (c == '\n') line++ else if (stripped[index] != c) lines += line
        }
        return lines.toList()
    }

    @Test
    fun `kotlin sources carry no comments`() {
        val report = (productionSources() + testSources()).flatMap { file ->
            commentLines(file.readText()).map { "${file.path}:$it" }
        }
        assertTrue(
            "Comments found: name the code instead:\n" + report.joinToString("\n"),
            report.isEmpty()
        )
    }

    @Test
    fun `the scan sees the app and its tests`() {
        assertTrue(productionSources().size >= 200)
        assertTrue(testSources().size >= 200)
    }

    @Test
    fun `line block and kdoc comments are found but string contents are not`() {
        val sample = listOf(
            "val url = \"https://example.com//path\"",
            "val a = 1 // why",
            "/** KDoc */",
            "fun f() = g(/* name = */ 2)",
            "val raw = \"\"\"",
            "  // inside a raw string",
            "\"\"\"",
            "/*",
            " * block",
            " */",
            "val c = '/'",
        ).joinToString("\n")
        assertEquals(listOf(2, 3, 4, 8, 9, 10), commentLines(sample))
    }
}
