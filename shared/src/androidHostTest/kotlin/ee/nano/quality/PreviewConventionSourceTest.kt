package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewConventionSourceTest {

    @Test
    fun `every preview is private, drawn in the app theme and free of the DI graph`() {
        val sources = productionSources()
        assertTrue("Scanned only ${sources.size} production files", sources.size > 100)

        val scans = sources.associate { it.path to scan(it.readText()) }
        val offenders = scans.filterValues { it.problems.isNotEmpty() }.mapValues { it.value.problems }
        assertTrue("Every preview must be private, have PollenPreviewTheme as its body and use no DI: $offenders", offenders.isEmpty())

        val previews = scans.values.flatMap { it.previews.entries }.associate { it.key to it.value }
        val missing = REQUIRED_PREVIEWS - previews.keys
        assertTrue("required previews missing: $missing", missing.isEmpty())
        LIGHT_DARK.forEach { assertTrue("$it must be @PreviewLightDark", "PreviewLightDark" in previews.getValue(it)) }
        FONT_2X.forEach { assertTrue("$it needs a fontScale = 2f variant", "fontScale = 2f" in previews.getValue(it)) }
        SCREEN_SIZES.forEach { assertTrue("$it must be @PreviewScreenSizes", "PreviewScreenSizes" in previews.getValue(it)) }
    }

    @Test
    fun `the scan flags each broken form and passes good previews`() {
        val source = """
            @Preview
            @Composable
            private fun Good() {
                PollenPreviewTheme { Text("a") }
            }

            @Preview(name = "Phone (dark)", fontScale = 2f)
            @Composable
            private fun GoodExpression(onClick: () -> Unit = {}) = PollenPreviewTheme { Text("}") }

            @PreviewLightDark
            @Composable
            fun Public() {
                PollenPreviewTheme { Text("b") }
            }

            @androidx.compose.ui.tooling.preview.PreviewScreenSizes
            @Composable
            internal inline fun Internal() {
                PollenPreviewTheme { Text("c") }
            }

            @Preview
            @Composable
            private fun PlainTheme() {
                androidx.compose.material3.MaterialTheme { Text("PollenPreviewTheme {") }
            }

            @Preview
            @Composable
            private fun NoTheme() {
                Text("e")
                PollenPreviewThemeX { }
            }

            @Preview
            @Composable
            private fun WithGraph() {
                PollenPreviewTheme { val vm: X = metroViewModel() }
            }

            @PreviewLightDark
            @Preview(fontScale = 2f)
            annotation class ThemePreviews

            @ThemePreviews
            @Composable
            fun ByMultiPreview() {
                PollenPreviewTheme { }
            }

            @Composable
            fun NotAPreview() {
                MaterialTheme { Text("f") }
            }
        """.trimIndent()

        val scan = scan(source)
        assertEquals(
            listOf(
                "Public: not private",
                "Internal: not private",
                "PlainTheme: plain MaterialTheme",
                "PlainTheme: not in PollenPreviewTheme",
                "NoTheme: not in PollenPreviewTheme",
                "WithGraph: uses the DI graph",
                "ByMultiPreview: not private"
            ),
            scan.problems
        )
        assertEquals(
            setOf("Good", "GoodExpression", "Public", "Internal", "PlainTheme", "NoTheme", "WithGraph", "ByMultiPreview"),
            scan.previews.keys
        )
        assertEquals(
            listOf("imports the DI graph"),
            scan("import ee.nano.di.metro.appGraph\n@Preview\n@Composable\nprivate fun A() { PollenPreviewTheme { } }").problems
        )
        assertEquals(listOf("unparsed preview at line 1"), scan("@Preview\nval notAFunction = 1").problems)
    }

    private class Scan(val previews: Map<String, String>, val problems: List<String>)

    private fun scan(text: String): Scan {
        val code = withoutLiterals(kotlinWithoutComments(text))
        val previews = linkedMapOf<String, String>()
        val problems = mutableListOf<String>()

        val multiPreviews = annotationRuns(code, PREVIEW_NAME).mapNotNull { run ->
            DECLARATION.find(code.substring(run.range.last + 1))?.takeIf { it.groupValues[2] == "class" }?.groupValues?.get(3)
        }.toList()
        val names = if (multiPreviews.isEmpty()) PREVIEW_NAME else "$PREVIEW_NAME|${multiPreviews.joinToString("|")}"

        for (run in annotationRuns(code, names)) {
            val after = run.range.last + 1
            val declaration = DECLARATION.find(code.substring(after))
            if (declaration == null) {
                problems += "unparsed preview at line ${code.substring(0, run.range.first).count { it == '\n' } + 1}"
                continue
            }
            val (modifiers, kind, name) = declaration.destructured
            if (kind == "class") continue
            previews[name] = run.value
            if ("private" !in modifiers.split(WHITESPACE)) problems += "$name: not private"
            val body = bodyAfterParameters(code, after + declaration.range.last + 1)
            if (PLAIN_MATERIAL_THEME.containsMatchIn(body)) problems += "$name: plain MaterialTheme"
            if (!THEME_BODY.containsMatchIn(body)) problems += "$name: not in PollenPreviewTheme"
            if (DI_CALL.containsMatchIn(body)) problems += "$name: uses the DI graph"
        }
        if (previews.isNotEmpty() && DI_IMPORT.containsMatchIn(code)) problems += "imports the DI graph"
        return Scan(previews, problems)
    }

    private fun annotationRuns(code: String, names: String): Sequence<MatchResult> =
        Regex("""@(?:[\w.]+\.)?(?:$names)\b(?:\([^)]*\))?(?:\s*@[\w.:]+(?:\([^)]*\))?)*""").findAll(code)

    private fun bodyAfterParameters(code: String, from: Int): String {
        val open = code.indexOf('(', from).takeIf { it >= 0 } ?: return ""
        val close = matching(code, open, '(', ')')
        val brace = code.indexOf('{', close).takeIf { it >= 0 } ?: return code.substring(close)
        return code.substring(close, matching(code, brace, '{', '}') + 1)
    }

    private fun matching(code: String, open: Int, opening: Char, closing: Char): Int {
        var depth = 0
        for (i in open until code.length) {
            if (code[i] == opening) depth++
            if (code[i] == closing && --depth == 0) return i
        }
        return code.length - 1
    }

    private fun withoutLiterals(code: String): String =
        code.replace(RAW_STRING, "\"\"").replace(STRING, "\"\"").replace(CHAR, "' '")

    private companion object {
        const val PREVIEW_NAME = """Preview(?!Parameter)\w*"""
        val DECLARATION = Regex(
            """^\s*((?:(?:private|internal|public|protected|inline|actual|expect|override|open|suspend|annotation)\s+)*)""" +
                """(fun|class)\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)"""
        )
        val THEME_BODY = Regex("""^\)\s*(?::\s*Unit\s*)?(?:=|\{)\s*PollenPreviewTheme\s*[({]""")
        val PLAIN_MATERIAL_THEME = Regex("""(?<![\w.])(?:\w+\.)*MaterialTheme\s*[({]""")
        val DI_CALL = Regex("""\b(?:assistedM|m)etroViewModel\s*[(<]|\bappGraph\w*\b|\bee\.nano\.di\.|\bdev\.zacsweers\.metro""")
        val DI_IMPORT = Regex("""^\s*import\s+(?:ee\.nano\.di\.|dev\.zacsweers\.metro)""", RegexOption.MULTILINE)
        val RAW_STRING = Regex("\"\"\"[\\s\\S]*?\"\"\"")
        val STRING = Regex(""""(?:\\.|[^"\\\n])*"""")
        val CHAR = Regex("""'(?:\\.|[^'\\\n])'""")
        val WHITESPACE = Regex("""\s+""")

        val LIGHT_DARK = setOf(
            "EffectivenessTimelinePreview", "TimelineColumnPreview", "DailySummaryBottomSheetFullPreview",
            "AppBottomBarPreview", "AppBottomBarIconOnlyPreview", "AppNavigationRailPreview",
            "PollenCardPreview", "SeverityBadgePreview", "DayCellPreview", "ForecastDayValueCardPreview", "UndoSnackbarPreview",
            "ForecastScreenPreview", "AnalysisScreenPreview", "PollenScreenPreview", "SettingsScreenPreview", "SetupScreenFirstRunPreview",
            "LoadingStatePreview", "ErrorStateOfflinePreview", "ErrorStateServerPreview",
            "AddCustomMedicationDialogPreview", "SymptomMarkNoteDialogPreview",
            "SymptomPickerPreview", "MedicationCatalogSectionPreview", "SymptomCatalogSectionPreview"
        )
        val FONT_2X = setOf(
            "AppBottomBarPreview", "AppBottomBarEnglishPreview", "AppNavigationRailPreview", "AppNavigationRailEnglishPreview",
            "PollenCardPreview", "DayCellPreview", "ForecastDayValueCardPreview",
            "ForecastScreenPreview", "AnalysisScreenPreview", "PollenScreenPreview", "SettingsScreenPreview", "SetupScreenFirstRunPreview",
            "ErrorStateOfflinePreview", "SymptomPickerPreview", "MedicationCatalogSectionPreview"
        )
        val SCREEN_SIZES = setOf(
            "ShellScaffoldPreview", "ForecastScreenPreview", "AnalysisScreenPreview", "PollenScreenPreview", "SettingsScreenPreview"
        )
        val REQUIRED_PREVIEWS = LIGHT_DARK + FONT_2X + SCREEN_SIZES
    }
}
