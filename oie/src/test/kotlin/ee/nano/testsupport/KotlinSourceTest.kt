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

    private fun lineOf(code: String, offset: Int): Int = code.substring(0, offset).count { it == '\n' } + 1
}
