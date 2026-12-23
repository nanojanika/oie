package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StandardCardSourceTest {

    @Test
    fun `no card is painted with the plain surface or background colour`() {
        val sources = productionSources()
        assertTrue("Scanned only ${sources.size} production files", sources.size > 100)
        var cards = 0
        val offenders = sources.flatMap { file ->
            val calls = cardCalls(file.readText())
            cards += calls.size
            calls.filter { it.second }.map { "${file.path}:${it.first}" }
        }
        assertTrue("Found only $cards cards", cards >= MIN_CARDS)
        assertTrue("Use StandardCard, the plain surface is invisible on the dark page:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `the scan flags cards on the plain surface and lets tinted cards and full screen surfaces pass`() {
        val source = """
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {}
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            ) {}
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {}
            Surface(color = MaterialTheme.colorScheme.background) {}
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))) {}
            OutlinedCard(onClick = {}, colors = CardDefaults.outlinedCardColors(containerColor = scheme.surface)) {}
            StandardCard(modifier) { Text("Card(color = MaterialTheme.colorScheme.surface)") }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))) {}
        """.trimIndent()
        assertEquals(
            listOf(1 to true, 2 to true, 8 to true, 10 to false, 11 to true, 13 to true),
            cardCalls(source)
        )
    }

    private fun cardCalls(code: String): List<Pair<Int, Boolean>> {
        val clean = kotlinWithoutCommentsAndLiterals(code)
        return CARD_CALL.findAll(clean).mapNotNull { m ->
            val arguments = clean.substring(m.range.last + 1, closingParen(clean, m.range.last))
            val card = m.groupValues[1] != "Surface" || SHAPE_ARGUMENT.containsMatchIn(arguments)
            if (card) clean.substring(0, m.range.first).count { it == '\n' } + 1 to PLAIN_SURFACE.containsMatchIn(arguments) else null
        }.toList()
    }

    private fun closingParen(code: String, open: Int): Int {
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return i
            }
        }
        return code.length
    }

    private companion object {
        const val MIN_CARDS = 30
        val CARD_CALL = Regex("""(?<![\w.])(?:androidx\.compose\.material3\.)?(Card|OutlinedCard|ElevatedCard|Surface)\s*\(""")
        val SHAPE_ARGUMENT = Regex("""\bshape\s*=""")
        val PLAIN_SURFACE = Regex("""\b(?:containerColor|color)\s*=\s*[\w.]*\b(?:colorScheme|scheme)\.(?:surface|background)\b""")
    }
}
