package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTokenSourceTest {

    @Test
    fun `no colour or sp literal outside ui theme`() {
        val root = repoFile("pollen/src/main/kotlin")
        val sources = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("Scanned only ${sources.size} files under $root", sources.size > 100)
        val offenders = sources
            .map { it.relativeTo(root).invariantSeparatorsPath to it.readText() }
            .filterNot { (path, _) -> path.startsWith(THEME) }
            .flatMap { (path, code) -> findings(code).map { "$path:$it" } }
        assertTrue("Use a theme token instead of a literal:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `the scan flags each literal form and passes tokens`() {
        val bad = """
            val a = Color(0xFF123456)
            val b = Color( 0x80FFFFFF )
            val c = android.graphics.Color.argb(153, 100, 100, 100)
            val d = Color.parseColor("#FFFFFF")
            Text("x", fontSize = 12.sp)
            val e = 0.5.sp
            val f = if (x) 28.sp else 36.sp
            val g = 12f.sp + (12).sp + 12
                .sp
            val h = TextUnit(12f, TextUnitType.Sp)
            val i = Defaults.SIZE.value.sp
            val j = Color(color = 0xFF000000) + Color(0.5f, 0.5f, 0.5f) + Color(red = 1f, green = 0f, blue = 0f)
            val k = Color.hsv(0f, 1f, 1f) + "#FFFFFF".toColorInt()
        """.trimIndent()
        assertEquals(
            listOf(1, 2, 3, 4, 5, 6, 7, 7, 8, 8, 8, 10, 11, 12, 12, 12, 13, 13),
            findings(bad).map { it.substringBefore(':').toInt() }
        )

        val good = """
            // Color(0xFF123456) and 12.sp in a comment
            /* fontSize = 9.sp */
            val a = MaterialTheme.colorScheme.primary
            Text("x", style = MaterialTheme.typography.labelExtraSmall)
            Text("🌸", fontSize = EmojiSize.Splash)
            val b = (cellFontSize.value * 1.2f).sp + (fontSize.value * 0.8f).sp
            val c = Color.White.copy(alpha = 0.5f)
            val d = 12.dp
            val e = "Color(0x80 is 12.sp in a string"
            val f = MyColor(0xFF) + colorScheme.surfaceColorAtElevation(1.dp)
        """.trimIndent()
        assertEquals(emptyList<String>(), findings(good))
    }

    private fun findings(code: String): List<String> {
        val clean = kotlinWithoutCommentsAndLiterals(code)
        return FORBIDDEN.findAll(clean).map { m ->
            val line = clean.substring(0, m.range.first).count { it == '\n' } + 1
            "$line: ${m.value.replace(Regex("\\s+"), " ").trim()}"
        }.toList()
    }

    private companion object {
        const val THEME = "ee/nano/ui/theme/"
        val FORBIDDEN = Regex(
            listOf(
                """\bColor\s*\(\s*(color\s*=\s*)?(0[xX]|-?\d|red\s*=)""",
                """\bColor\s*\.\s*(argb|rgb|hsv|hsl|valueOf|parseColor)\s*\(""",
                """\btoColorInt\s*\(""",
                """(?<![\w.])\d+(\.\d+)?[fFdDL]?\s*\.\s*sp\b""",
                """\(\s*\d+(\.\d+)?[fFdDL]?\s*\)\s*\.\s*sp\b""",
                """\bTextUnit\s*\(""",
                """\.\s*value\s*\.\s*sp\b""",
            ).joinToString("|")
        )
    }
}
