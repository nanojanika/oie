package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextFieldKeyboardSourceTest {

    @Test
    fun `every text field in the ui sets its keyboard options`() {
        val calls = uiTextFields()
        assertTrue("Found only ${calls.size} text fields", calls.size >= EXPECTED_FIELDS)

        val offenders = calls.filter { "keyboardOptions" !in it.arguments }.map { "${it.path}:${it.line}" }

        assertTrue("Pass keyboardOptions, a TextInputKind where one fits: $offenders", offenders.isEmpty())
    }

    @Test
    fun `each text field has the kind its content calls for`() {
        val actual = uiTextFields().groupBy({ it.path.substringAfter("/ui/") }, { it.kind }).toSortedMap()

        assertEquals(expectedKinds.toSortedMap(), actual)
    }

    @Test
    fun `the scan reads a call to its closing bracket and ignores brackets in strings and comments`() {
        val source = """
            import androidx.compose.material3.OutlinedTextField
            OutlinedTextField(
                value = name,
                placeholder = { Text(":)") },
                keyboardOptions = TextInputKind.ITEM_NAME.keyboardOptions,
            )
            // TextField(value = a)
            TextField(value = b, onValueChange = { c(it) })
            BasicTextField(value = d, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
            val colors = OutlinedTextFieldDefaults.colors()
        """.trimIndent()

        assertEquals(listOf(2 to "ITEM_NAME", 8 to "none", 9 to "own"), textFieldsIn("x.kt", source).map { it.line to it.kind })
    }

    private class TextFieldCall(val path: String, val line: Int, val arguments: String) {
        val kind: String
            get() = kindPattern.find(arguments)?.groupValues?.get(1) ?: if ("keyboardOptions" in arguments) "own" else "none"
    }

    private fun uiTextFields(): List<TextFieldCall> =
        productionSourcesUnder("ui").flatMap { textFieldsIn(it.path, it.readText()) }

    private fun textFieldsIn(path: String, text: String): List<TextFieldCall> {
        val code = kotlinWithoutComments(text)
        return callPattern.findAll(code).map { match ->
            val open = match.range.last
            TextFieldCall(path, code.substring(0, open).count { it == '\n' } + 1, code.substring(open, closingBracket(code, open) + 1))
        }.toList()
    }

    private fun closingBracket(code: String, open: Int): Int {
        var depth = 0
        var inString = false
        var index = open
        while (index < code.length) {
            val char = code[index]
            when {
                inString && char == '\\' -> index++
                char == '"' -> inString = !inString
                !inString && char == '(' -> depth++
                !inString && char == ')' -> if (--depth == 0) return index
            }
            index++
        }
        return code.lastIndex
    }

    private companion object {
        const val EXPECTED_FIELDS = 20
        val callPattern = Regex("""(?<![\w.])(?:OutlinedTextField|TextField|BasicTextField)\s*\(""")
        val kindPattern = Regex("""keyboardOptions\s*=\s*TextInputKind\.(\w+)\.keyboardOptions""")
        val expectedKinds = mapOf(
            "settings/SetupScreen.kt" to listOf("PERSON_NAME"),
            "settings/SettingsDependentsSection.kt" to listOf("PERSON_NAME", "PERSON_NAME"),
            "settings/SettingsPairingSection.kt" to listOf("own"),
            "diary/CatalogTabContent.kt" to listOf("ITEM_NAME", "DOSAGE", "ITEM_NAME", "EMOJI"),
            "diary/AddCustomMedicationDialog.kt" to listOf("ITEM_NAME", "DOSAGE"),
            "diary/SymptomPicker.kt" to listOf("ITEM_NAME", "EMOJI"),
            "diary/QuickMarkPicker.kt" to listOf("EMOJI"),
            "diary/DiaryEntrySheet.kt" to listOf("FREE_TEXT"),
            "diary/SymptomMarkNoteDialog.kt" to listOf("FREE_TEXT"),
            "diary/MedicationPickerSheet.kt" to listOf("TYPED_DATE", "TYPED_DATE", "FREE_TEXT"),
            "diary/UnifiedEntrySheet.kt" to listOf("FREE_TEXT", "TYPED_DATE")
        )
    }
}
