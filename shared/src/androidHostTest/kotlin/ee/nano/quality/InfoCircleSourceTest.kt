package ee.nano.quality

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InfoCircleSourceTest {

    @Test
    fun `only the shared info button draws a circled i`() {
        val sources = productionSources()
        assertTrue("Scanned only ${sources.size} production files", sources.size > 100)
        assertTrue(sources.single { it.path.endsWith(OWNER) }.readText().let(::circledInfoLines).isNotEmpty())
        val offenders = sources.filterNot { it.path.endsWith(OWNER) }
            .flatMap { file -> circledInfoLines(file.readText()).map { "${file.path}:$it" } }
        assertTrue("A circled i means \"tap me\": use InfoButton, or InfoNote for plain text:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `the scan sees icons, imports and characters and lets other names pass`() {
        val source = """
            import androidx.compose.material.icons.outlined.Info
            import ee.nano.domain.InfoText
            Icon(Icons.Outlined.Info, null)
            Icon(Icons.AutoMirrored.Filled.Help, null)
            Text("ℹ️")
            "ⓘ" to 1
            Icon(Icons.Filled.Warning, null)
            InfoButton(description = text, onClick = {})
        """.trimIndent()
        assertEquals(listOf(1, 3, 4, 5, 6), circledInfoLines(source))
    }

    private fun circledInfoLines(text: String): List<Int> =
        text.lines().mapIndexedNotNull { index, line -> (index + 1).takeIf { CIRCLED_INFO.containsMatchIn(line) } }

    private companion object {
        const val OWNER = "ui/common/InfoButton.kt"
        val CIRCLED_INFO = Regex("""\b(?:Icons|icons)\.(?:\w+\.)*(?:Info|InfoOutline|Help|HelpOutline|HelpCenter)\b|[ℹⓘ🛈]""")
    }
}
