package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NoNotNullAssertionSourceTest {

    @Test
    fun `no non-test source asserts non-null with double bang`() {
        val root = repoFile("pollen/src")
        val sources = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file -> file.relativeTo(root).path.substringBefore(File.separatorChar).let { !it.startsWith("test") && !it.startsWith("androidTest") } }
            .toList()
        val known = File(root, "main/kotlin/ee/nano/ui/pollen/PollenStatsCard.kt")
        assertTrue("The scan of $root missed $known", known in sources)

        val offenders = sources.flatMap { file ->
            val text = file.readText()
            val lines = text.lines()
            violations(text).map { "${file.relativeTo(root).path}:$it: ${lines[it - 1].trim()}" }
        }

        assertTrue(
            "Replace !! with a local val, ?.let or the ?: operator:\n${offenders.joinToString("\n")}",
            offenders.isEmpty()
        )
    }

    @Test
    fun `the scan finds every double bang in code and ignores comments, literals and plain negation`() {
        val source = """
            val a = b!!
            val c = d!!.e
            val f = (g as String?)!!.length
            // val h = i!!
            /* val j = k!! */
            val l = "wow!!"
            val m = if (n != null && !o) p else q
            val r = "${'$'}{s!!.t}"
            val u = v !! .w
            val x = y !== z
            val aa = "${'$'}{bb + "cc!!"} dd!!"
            val ee = ${'"'}""${'$'}{ff!!} gg!!${'"'}""
            val hh = '!'
            val ii = "\${'$'}{jj!!} \"!!\" ${'$'}kk!!"
            fun `ll!!`() = mm
            val nn = !!oo
            val pp = ${'$'}${'$'}"${'$'}{qq!!} ${'$'}${'$'}{rr!!}"
        """.trimIndent()

        assertEquals(listOf(1, 2, 3, 8, 9, 12, 16, 17), violations(source))
    }

    private fun violations(text: String): List<Int> {
        val code = kotlinWithoutCommentsAndLiterals(text, keepTemplateCode = true)
        return Regex("!!").findAll(code).map { lineOf(code, it.range.first) }.toList()
    }

    private fun lineOf(code: String, offset: Int): Int = code.substring(0, offset).count { it == '\n' } + 1
}
