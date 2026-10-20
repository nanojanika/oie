package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeverityTextColourSourceTest {

    @Test
    fun `no severity fill is drawn as text`() {
        val root = repoFile("pollen/src/main/kotlin")
        val sources = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("Scanned only ${sources.size} files under $root", sources.size > 100)
        val offenders = sources.flatMap { file ->
            findings(file.readText()).map { "${file.relativeTo(root).invariantSeparatorsPath}:$it" }
        }
        assertTrue("Draw severity text in textColor(scheme):\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `the scan flags fills passed as text colours and passes text shades and fills elsewhere`() {
        val bad = """
            Text("x", color = severity.color)
            Text(
                text = "y",
                color = if (big) SeverityHigh else MaterialTheme.colorScheme.onSurface,
            )
            Text("z", style = MaterialTheme.typography.bodySmall.copy(color = level.color))
            BasicText("w", style = TextStyle(color = PollenSeverity.fromMeasured(v, i).color))
            Text("v", color = sev.style.color.copy(alpha = 0.85f))
        """.trimIndent()
        assertEquals(listOf(1, 4, 6, 7, 8), findings(bad).map { it.substringBefore(':').toInt() })

        val good = """
            // Text("x", color = severity.color)
            Text("x", color = severity.textColor(MaterialTheme.colorScheme))
            Text("color = severity.color")
            Box(Modifier.background(severity.color.copy(alpha = 0.12f)))
            DotIndicator(color = day.pollenMaxSeverity.color)
            LegendItem(color = SeverityLow, label = "Low")
            Text("n", color = chartSeries.color)
            Row { Text("a", color = MaterialTheme.colorScheme.onSurface); Box(Modifier.background(SeverityHigh)) }
        """.trimIndent()
        assertEquals(emptyList<String>(), findings(good))
    }

    private fun findings(code: String): List<String> {
        val clean = kotlinWithoutCommentsAndLiterals(code)
        return TEXT_CALL.findAll(clean).flatMap { call ->
            val open = call.range.last
            val close = closingParen(clean, open) ?: return@flatMap emptySequence()
            topLevelArguments(clean, open + 1, close).asSequence()
                .mapNotNull { (start, arg) -> COLOR_ARG.find(arg)?.let { start + it.groupValues[1].length to it.groupValues[2] } }
                .filter { (_, value) -> isSeverityFill(value) }
                .map { (at, value) -> "${clean.substring(0, at).count { it == '\n' } + 1}: ${value.replace(Regex("\\s+"), " ").trim()}" }
        }.toList()
    }

    private fun isSeverityFill(value: String): Boolean =
        SEVERITY_CONSTANT.containsMatchIn(value) || (FILL_ACCESS.containsMatchIn(value) && SEVERITY_SOURCE.containsMatchIn(value))

    private fun closingParen(code: String, open: Int): Int? {
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> if (--depth == 0) return i
            }
        }
        return null
    }

    private fun topLevelArguments(code: String, from: Int, to: Int): List<Pair<Int, String>> {
        val args = mutableListOf<Pair<Int, String>>()
        var depth = 0
        var start = from
        for (i in from until to) {
            when (code[i]) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> depth--
                ',' -> if (depth == 0) { args += start to code.substring(start, i); start = i + 1 }
            }
        }
        args += start to code.substring(start, to)
        return args
    }

    private companion object {
        val TEXT_CALL = Regex("""\b(?:Text|BasicText|TextStyle|SpanStyle|copy)\s*\(""")
        val COLOR_ARG = Regex("""^(\s*)color\s*=\s*([\s\S]*)$""")
        val SEVERITY_CONSTANT = Regex("""\bSeverity(?:None|Low|Moderate|High|VeryHigh)\b""")
        val FILL_ACCESS = Regex("""\.color\b""")
        val SEVERITY_SOURCE = Regex("""(?i)sev|level|PollenSeverity\.from""")
    }
}
