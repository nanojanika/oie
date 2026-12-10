package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapeTokenSourceTest {

    @Test
    fun `corners come from the theme's small and medium shapes outside ui theme`() {
        val sources = productionSources()
        assertTrue("Scanned only ${sources.size} production files", sources.size > 100)
        val offenders = sources
            .filterNot { it.path.substringAfter("/kotlin/").startsWith(THEME) }
            .flatMap { file -> shapeFindings(file.readText()).map { "${file.path}:$it" } }
        assertTrue(
            "Use MaterialTheme.shapes.small (chips, buttons, fields), .medium (cards, sheets) or CircleShape (dots, avatars):\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty()
        )
    }

    @Test
    fun `every material button takes the small shape`() {
        val sources = productionSources()
        var buttons = 0
        val offenders = sources.flatMap { file ->
            val calls = buttonCalls(file.readText())
            buttons += calls.size
            calls.filterNot { it.second }.map { "${file.path}:${it.first}" }
        }
        assertTrue("Found only $buttons button calls", buttons >= MIN_BUTTON_CALLS)
        assertTrue("Pass shape = MaterialTheme.shapes.small:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `the scans flag hand-written corners and buttons without the small shape`() {
        val shapes = """
            val a = RoundedCornerShape(8.dp)
            val b = androidx.compose.foundation.shape.RoundedCornerShape(50)
            val c = CutCornerShape(4.dp) + AbsoluteRoundedCornerShape(2.dp)
            val d = MaterialTheme.shapes.large + MaterialTheme.shapes.extraLarge + MaterialTheme.shapes.extraSmall
            val e = ButtonDefaults.shape + ButtonDefaults.outlinedShape
            // RoundedCornerShape(4.dp) in a comment
            val f = "RoundedCornerShape(4.dp)" + MaterialTheme.shapes.small + MaterialTheme.shapes.medium + CircleShape
        """.trimIndent()
        assertEquals(listOf(1, 2, 3, 3, 4, 4, 4, 5, 5), shapeFindings(shapes).map { it.substringBefore(':').toInt() })

        val buttons = """
            Button(onClick = {}, shape = MaterialTheme.shapes.small) { Text("Button(") }
            TextButton(onClick = { f(g(1)) }) { Text("x") }
            OutlinedButton(
                onClick = {},
                shape = MaterialTheme.shapes.medium
            ) {}
            IconButton(onClick = {}) {}
            fun SaveButton(onClick: () -> Unit) = Unit
            TextButton(
                onClick = {},
                shape   = MaterialTheme.shapes.small
            ) {}
        """.trimIndent()
        assertEquals(listOf(1 to true, 2 to false, 3 to false, 9 to true), buttonCalls(buttons))
    }

    private fun shapeFindings(code: String): List<String> {
        val clean = kotlinWithoutCommentsAndLiterals(code)
        return FORBIDDEN_SHAPE.findAll(clean).map { m ->
            "${lineOf(clean, m.range.first)}: ${m.value.trim()}"
        }.toList()
    }

    private fun buttonCalls(code: String): List<Pair<Int, Boolean>> {
        val clean = kotlinWithoutCommentsAndLiterals(code)
        return BUTTON_CALL.findAll(clean)
            .filterNot { m -> FUN_BEFORE.containsMatchIn(clean.substring(clean.lastIndexOf('\n', m.range.first) + 1, m.range.first)) }
            .map { m ->
                val arguments = clean.substring(m.range.last + 1, closingParen(clean, m.range.last))
                lineOf(clean, m.range.first) to SMALL_SHAPE_ARGUMENT.containsMatchIn(arguments)
            }.toList()
    }

    private fun closingParen(code: String, open: Int): Int {
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> if (--depth == 0) return i
            }
        }
        return code.length
    }

    private fun lineOf(code: String, index: Int) = code.substring(0, index).count { it == '\n' } + 1

    private companion object {
        const val THEME = "ee/nano/ui/theme/"
        const val MIN_BUTTON_CALLS = 90
        val FORBIDDEN_SHAPE = Regex(
            listOf(
                """\b(Absolute)?(RoundedCorner|CutCorner)Shape\s*\(""",
                """\bshapes\s*\.\s*(extraSmall|large|extraLarge)\b""",
                """\bButtonDefaults\s*\.\s*(shape|outlinedShape|textShape|filledTonalShape|elevatedShape)\b""",
            ).joinToString("|")
        )
        val BUTTON_CALL = Regex("""(?<![\w.])(?:androidx\.compose\.material3\.)?(Button|OutlinedButton|TextButton|FilledTonalButton|ElevatedButton)\s*\(""")
        val FUN_BEFORE = Regex("""\bfun\s*$""")
        val SMALL_SHAPE_ARGUMENT = Regex("""(^|[(,\s])shape\s*=\s*MaterialTheme\.shapes\.small\s*(,|$)""")
    }
}
