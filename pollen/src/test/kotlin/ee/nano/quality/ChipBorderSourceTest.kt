package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChipBorderSourceTest {

    @Test
    fun `every chip in the app takes its border from the outlined helpers`() {
        val root = repoFile("pollen/src/main/kotlin")
        val sources = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("Scanned only ${sources.size} files under $root", sources.size > 100)

        var chips = 0
        val offenders = sources.flatMap { file ->
            val text = file.readText()
            val calls = chipCalls(text)
            chips += calls.size
            aliasedImports(text).map { "${file.relativeTo(root).path}: imports $it under another name" } +
                calls.mapNotNull { call -> call.problem?.let { "${file.relativeTo(root).path}:${call.line}: $it" } }
        }

        assertTrue("Found only $chips chip calls", chips >= MIN_CHIP_CALLS)
        assertTrue("Pass border = outlinedFilterChipBorder(…) / outlinedInputChipBorder(…) / outlinedAssistChipBorder(…): $offenders", offenders.isEmpty())
    }

    @Test
    fun `the scan sees nested arguments, comments, strings, qualified names and mismatched arguments`() {
        val source = """
            FilterChip(
                selected = a == b, // border = outlinedFilterChipBorder(selected = a == b)
                onClick = { pick(listOf(1, 2)) },
                label = { Text("border = x") }
            )
            AssistChip(onClick = {}, border = outlinedAssistChipBorder(), label = { Text(f(g(1))) })
            InputChip(selected = true, onClick = {}, label = {}, leadingIcon = { Icon(Modifier.border(1.dp, c)) })
            MyFilterChip(selected = true)
            FilterChipDefaults.filterChipBorder(enabled = true, selected = false)
            FilterChip(selected = false, onClick = {}, label = {}, border = null)
            FilterChip(selected = on, onClick = {}, label = {}, border = FilterChipDefaults.filterChipBorder(true, on))
            androidx.compose.material3.FilterChip (selected = on, onClick = {}, label = {}, border = outlinedFilterChipBorder(selected = on))
            FilterChip(selected = on, enabled = live, onClick = {}, label = {}, border = outlinedFilterChipBorder(selected = !on, enabled = live))
            FilterChip(selected = on, enabled = live, onClick = {}, label = {}, border = outlinedFilterChipBorder(selected = on))
            InputChip(selected = on, onClick = {}, label = {}, border = outlinedFilterChipBorder(selected = on))
            AssistChip(onClick = {}, enabled = false, border = outlinedAssistChipBorder(enabled = false), label = {})
        """.trimIndent()

        assertEquals(
            listOf(1 to false, 6 to true, 7 to false, 10 to false, 11 to false, 12 to true, 13 to false, 14 to false, 15 to false, 16 to true),
            chipCalls(source).map { it.line to (it.problem == null) }
        )
        assertEquals(
            listOf("FilterChip as Chip"),
            aliasedImports("import androidx.compose.material3.FilterChip as Chip\nimport androidx.compose.material3.InputChip\n")
        )
    }

    private data class ChipCall(val line: Int, val problem: String?)

    private fun chipCalls(text: String): List<ChipCall> {
        val code = kotlinWithoutCommentsAndLiterals(text)
        return CHIP_CALL.findAll(code).map { match ->
            val arguments = topLevelArguments(code, match.range.last)
            val line = code.substring(0, match.range.first).count { it == '\n' } + 1
            ChipCall(line, problemOf(match.groupValues[1], arguments))
        }.toList()
    }

    private fun problemOf(kind: String, arguments: Map<String, String>): String? {
        val border = arguments["border"] ?: return "no border"
        val helper = HELPERS[kind] ?: return "no outlined border helper for $kind yet: add one to ChipBorders.kt"
        val call = Regex("""^${helper}\(""").find(border) ?: return "border is not $helper(…)"
        val helperArguments = topLevelArguments(border, call.range.last)
        return listOf("selected", "enabled").firstNotNullOfOrNull { name ->
            val own = arguments[name]?.normalized()
            val passed = helperArguments[name]?.normalized()
            when {
                own == passed -> null
                own == null && passed == "true" && name == "enabled" -> null
                else -> "the border's $name ($passed) is not the chip's ($own)"
            }
        }
    }

    private fun topLevelArguments(code: String, open: Int): Map<String, String> {
        val arguments = mutableMapOf<String, String>()
        var depth = 1
        var i = open + 1
        var start = i
        fun take(end: Int) {
            NAMED.find(code.substring(start, end))?.let { arguments[it.groupValues[1]] = it.groupValues[2].trim() }
        }
        while (depth > 0 && i < code.length) {
            when (code[i]) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> depth--
                ',' -> if (depth == 1) {
                    take(i)
                    start = i + 1
                }
            }
            i++
        }
        take(i - 1)
        return arguments
    }

    private fun String.normalized() = replace(Regex("""\s+"""), " ")

    private fun aliasedImports(text: String): List<String> =
        ALIASED_IMPORT.findAll(text).map { "${it.groupValues[1]} as ${it.groupValues[2]}" }.toList()

    private companion object {
        const val MIN_CHIP_CALLS = 39
        val HELPERS = mapOf(
            "FilterChip" to "outlinedFilterChipBorder",
            "InputChip" to "outlinedInputChipBorder",
            "AssistChip" to "outlinedAssistChipBorder",
        )
        val CHIP_CALL = Regex("""(?<![\w])(?:androidx\.compose\.material3\.)?(FilterChip|AssistChip|InputChip|SuggestionChip)\s*\(""")
        val NAMED = Regex("""^\s*(\w+)\s*=([\s\S]*)$""")
        val ALIASED_IMPORT = Regex("""^import androidx\.compose\.material3\.((?:FilterChip|AssistChip|InputChip|SuggestionChip)) as (\w+)""", RegexOption.MULTILINE)
    }
}
