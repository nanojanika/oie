package ee.nano.testsupport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinSourceTest {

    @Test
    fun `comment stripping leaves string literals and line numbers intact`() {
        val code = "val glob = \"users/*\" // note\nval url = \"https://x\"\n/* File(\"src\")\n*/ val y = File(\"src/a\")"

        val stripped = kotlinWithoutComments(code)

        assertTrue(stripped.contains("\"users/*\""))
        assertTrue(stripped.contains("\"https://x\""))
        assertFalse(stripped.contains("note"))
        assertEquals(1, Regex("""File\(""").findAll(stripped).count())
        assertEquals(4, lineOf(stripped, stripped.indexOf("File(")))
        assertEquals(code.length, stripped.length)
    }

    @Test
    fun `nested block comments are blanked whole`() {
        val stripped = kotlinWithoutComments("a /* outer /* inner */ still \"x\" */ b\n/* open")

        assertEquals("a", stripped.substringBefore(' '))
        assertTrue(stripped.trimEnd().endsWith("b"))
        assertFalse(stripped.contains("still"))
        assertFalse(stripped.contains("\"x\""))
        assertFalse(stripped.contains("open"))
    }

    @Test
    fun `literal stripping blanks template code by default and keeps it on request`() {
        val code = "val a = \"x \${b.c(\"d\")} e\" + `f g`(h)\nval i = $$\"\${j} $$\${k}\""

        val plain = kotlinWithoutCommentsAndLiterals(code)
        val kept = kotlinWithoutCommentsAndLiterals(code, keepTemplateCode = true)

        assertEquals(code.length, plain.length)
        assertEquals(code.length, kept.length)
        assertFalse(plain.contains("b.c"))
        assertTrue(kept.contains("b.c(\"") && !kept.contains("\"d\"") && !kept.contains("x"))
        assertFalse(plain.contains("f g") || kept.contains("f g"))
        assertTrue(kept.contains("(h)"))
        assertFalse(kept.contains("j"))
        assertTrue(kept.contains("k"))
        assertEquals(2, kept.lines().size)
    }

    private fun lineOf(code: String, offset: Int): Int = code.substring(0, offset).count { it == '\n' } + 1
}
