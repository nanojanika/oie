package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModifierParameterSourceTest {

    @Test
    fun `reusable composables take a modifier and apply it to their root`() {
        val sources = productionSourcesUnder("ui")
        assertTrue("Scanned only ${sources.size} files under ee/nano/ui", sources.size > 50)

        val composables = sources.flatMap { file -> scan(file.packagePath.removePrefix("ui/"), file.readText()) }
        assertTrue("Found only ${composables.size} composables", composables.size > 100)

        val problems = composables.flatMap { c -> c.problems.map { "${c.key}: $it" } }
        assertTrue(
            "Add `modifier: Modifier = Modifier` as the first optional parameter and pass it to the root (LA-45):\n" +
                problems.joinToString("\n"),
            problems.isEmpty()
        )
        val stale = staleExemptions(composables, EXEMPT.keys)
        assertTrue("Stale LA-45 exemptions (no such public/internal composable): $stale", stale.isEmpty())
    }

    @Test
    fun `the scan flags each broken form and passes good composables`() {
        val source = """
            @Composable
            fun Good(text: String, modifier: Modifier = Modifier, enabled: Boolean = count >= 2, tags: Map<String, Int> = emptyMap()) {
                LaunchedEffect(text) { }
                BackHandler { }
                if (enabled) {
                    Child()
                }
                Text(text, modifier = modifier)
            }

            @Composable
            internal fun GoodBeforeLambda(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
                Button(onClick, modifier) { Text(label) }

            @Composable
            internal fun <T> GoodGeneric(items: List<T>, modifier: Modifier = Modifier) {
                SomeDialog(onDismiss = {})
                Column(modifier = modifier.fillMaxWidth()) { }
            }

            @Composable
            fun GoodBranches(compact: Boolean, modifier: Modifier = Modifier) {
                if (compact) Row(modifier) { } else Column(modifier = modifier) { }
            }

            @OptIn(ExperimentalLayoutApi::class)
            @Composable
            fun Missing(text: String) {
                Text(text)
            }

            @androidx.compose.runtime.Composable
            internal inline fun MissingQualified() {
                Row { }
            }

            @Composable
            fun <T> MissingGeneric(item: T) {
                Text("${'$'}item")
            }

            @Composable
            fun WrongDefault(modifier: Modifier = Modifier.fillMaxWidth()) {
                Row(modifier) { }
            }

            @Composable
            fun NotFirstOptional(enabled: Boolean = true, modifier: Modifier = Modifier) {
                Row(modifier) { }
            }

            @Composable
            internal fun Unused(modifier: Modifier = Modifier) {
                Row(modifier = Modifier.fillMaxWidth()) { Text("modifier") } // modifier
            }

            @Composable
            fun OnAChild(modifier: Modifier = Modifier) {
                Column {
                    Text("a", modifier = modifier)
                }
            }

            @Composable
            private fun PrivateIsFine(text: String) { Text(text) }

            @Composable
            fun SomeRoute(viewModel: Vm) { }

            @Composable
            fun SomeDialog(onDismiss: () -> Unit) {
                AlertDialog(onDismissRequest = onDismiss, confirmButton = { })
            }

            @Composable
            fun FakeSheet(text: String) {
                Column { Text(text) }
            }

            @Composable
            fun Exempted(modifier: Modifier = Modifier) {
                Row(modifier) { }
            }

            @Composable
            fun rememberThing(): Thing = remember { Thing() }

            @Composable
            fun Outer(modifier: Modifier = Modifier) {
                @Composable
                fun Inner() { }
                Box(modifier) { Inner() }
            }

            val slot: @Composable () -> Unit = { Text("fun NotAComposable(") }
        """.trimIndent()

        val scanned = scan("x/Fixture.kt", source, exempt = setOf("x/Fixture.kt#Exempted"))
        assertEquals(
            listOf(
                "Good", "GoodBeforeLambda", "GoodGeneric", "GoodBranches", "Missing", "MissingQualified", "MissingGeneric",
                "WrongDefault", "NotFirstOptional", "Unused", "OnAChild", "SomeRoute", "SomeDialog", "FakeSheet", "Exempted", "Outer"
            ),
            scanned.map { it.name }
        )
        assertEquals(
            listOf(
                "Missing: no `modifier: Modifier = Modifier` parameter",
                "MissingQualified: no `modifier: Modifier = Modifier` parameter",
                "MissingGeneric: no `modifier: Modifier = Modifier` parameter",
                "WrongDefault: the modifier's default must be `Modifier`",
                "NotFirstOptional: modifier must be the first optional parameter",
                "Unused: the root Row does not take modifier",
                "OnAChild: the root Column does not take modifier",
                "FakeSheet: exempt as a window by name but opens no dialog, sheet or popup",
                "Exempted: exempt but takes a modifier; remove it from EXEMPT"
            ),
            scanned.flatMap { c -> c.problems.map { "${c.name}: $it" } }
        )
        assertEquals(setOf("x/Gone.kt#Gone"), staleExemptions(scanned, setOf("x/Fixture.kt#Exempted", "x/Gone.kt#Gone")))
    }

    private class Composable(val key: String, val name: String, val problems: List<String>)

    private fun staleExemptions(composables: List<Composable>, exempt: Set<String>): Set<String> =
        exempt - composables.map { it.key }.toSet()

    private fun scan(path: String, text: String, exempt: Set<String> = EXEMPT.keys): List<Composable> {
        val clean = kotlinWithoutCommentsAndLiterals(text)
        return HEADER.findAll(clean)
            .filterNot { "private" in it.groupValues[1].split(Regex("\\s+")) }
            .map { m ->
                val name = m.groupValues[2]
                val close = closingBracket(clean, m.range.last)
                val params = splitParameters(clean.substring(m.range.last + 1, close))
                val key = "$path#$name"
                Composable(key, name, problems(name, key in exempt, params, body(clean, close + 1)))
            }
            .toList()
    }

    private fun problems(name: String, exempt: Boolean, params: List<String>, body: String): List<String> {
        val index = params.indexOfFirst { MODIFIER_PARAM.containsMatchIn(it) }
        if (exempt) return if (index >= 0) listOf("exempt but takes a modifier; remove it from EXEMPT") else emptyList()
        if (WINDOW_SUFFIX.containsMatchIn(name)) {
            return if (WINDOW_CALL.containsMatchIn(body)) emptyList()
            else listOf("exempt as a window by name but opens no dialog, sheet or popup")
        }
        if (ROUTE_SUFFIX.containsMatchIn(name)) return emptyList()
        if (index < 0) return listOf("no `modifier: Modifier = Modifier` parameter")
        return buildList {
            if (params[index].substringAfter('=', "").trim() != "Modifier") add("the modifier's default must be `Modifier`")
            if (params.take(index).any { hasDefault(it) }) add("modifier must be the first optional parameter")
            val root = rootCall(body)
            when {
                root != null && !READ.containsMatchIn(root.second) -> add("the root ${root.first} does not take modifier")
                root == null && !READ.containsMatchIn(body) -> add("modifier is never applied")
            }
        }
    }

    private fun body(code: String, from: Int): String {
        var i = from
        while (i < code.length && code[i] != '{' && code[i] != '=') i++
        if (i >= code.length) return ""
        if (code[i] == '=') {
            val end = NEXT_TOP_LEVEL.find(code, i)?.range?.first ?: code.length
            return "{\n" + code.substring(i + 1, end) + "\n}"
        }
        return code.substring(i, closingBracket(code, i) + 1)
    }

    private fun rootCall(body: String): Pair<String, String>? {
        var depth = 0
        var statementStart = true
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (depth == 1 && statementStart && !c.isWhitespace()) {
                statementStart = false
                val call = CALL.matchAt(body, i)
                if (call != null && !NOT_A_ROOT.containsMatchIn(call.groupValues[1])) {
                    val open = call.range.last
                    val args = if (body[open] == '(') body.substring(open + 1, closingBracket(body, open)) else ""
                    return call.groupValues[1] to args
                }
            }
            when (c) {
                '(', '{', '[' -> depth++
                ')', '}', ']' -> depth--
                '\n', ';' -> if (depth == 1) statementStart = true
            }
            i++
        }
        return null
    }

    private fun closingBracket(code: String, open: Int): Int {
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '(', '{', '[' -> depth++
                ')', '}', ']' -> if (--depth == 0) return i
            }
        }
        error("unbalanced brackets at $open")
    }

    private fun splitParameters(params: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var start = 0
        var inDefault = false
        params.forEachIndexed { i, c ->
            val prev = params.getOrNull(i - 1)
            val next = params.getOrNull(i + 1)
            when {
                c in "([{" -> depth++
                c in ")]}" -> depth--
                c == '<' && !inDefault -> depth++
                c == '>' && !inDefault && prev != '-' -> depth--
                c == '=' && depth == 0 && (prev == null || prev !in "=!<>") && next != '=' && next != '>' -> inDefault = true
                c == ',' && depth == 0 -> { parts += params.substring(start, i); start = i + 1; inDefault = false }
            }
        }
        parts += params.substring(start)
        return parts.filter { it.isNotBlank() }
    }

    private fun hasDefault(param: String): Boolean = DEFAULT.containsMatchIn(param.substringAfter(':', ""))

    private companion object {
        val HEADER = Regex(
            """(?m)^@(?:androidx\.compose\.runtime\.)?Composable\s+(?:@[\w.]+(?:\((?:[^()]|\([^()]*\))*\))?\s+)*""" +
                """((?:(?:private|internal|public|inline|override|open|actual)\s+)*)fun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?([A-Z]\w*)\s*\("""
        )
        val NEXT_TOP_LEVEL = Regex("""\n(?=[@a-z])""")
        val MODIFIER_PARAM = Regex("""^\s*modifier\s*:\s*Modifier\b""")
        val DEFAULT = Regex("""(?<![=!<>])=(?![=>])""")
        val READ = Regex("""(?<![\w.])modifier\b(?!\s*=(?!=))""")
        val CALL = Regex("""([A-Z]\w*)\s*(?:<[^>]*>\s*)?[({]""")
        val NOT_A_ROOT = Regex("""(Effect|Effects|Handler|Dialog|Dialogs|Sheet)$|^ClearWhenTurnedReadOnly$""")
        val ROUTE_SUFFIX = Regex("""Route$""")
        val WINDOW_SUFFIX = Regex("""(Dialog|Dialogs|Sheet)$""")
        val WINDOW_CALL = Regex("""\b(\w*Dialog|\w*Dialogs|ModalBottomSheet|\w*Sheet|Popup|DropdownMenu|DatePickerFrame)\s*[({]""")

        val EXEMPT = mapOf(
            "navigation/AppShell.kt#AppShell" to "a route: makes the view models and hosts the sections",
            "analysis/AnalysisDataScreen.kt#AnalysisExportHost" to "hosts the export sheet and its effects",
            "common/DatePickerFrame.kt#DatePickerFrame" to "a dialog window",
            "diary/QuickMarkPicker.kt#QuickMarkPicker" to "an AlertDialog window",
            "diary/QuickMarkLocationDialog.kt#QuickMarkLocationCard" to "shows QuickMarkLocationDialog",
            "theme/PollenTheme.kt#PollenTheme" to "a theme wrapper",
            "theme/PollenPreviewTheme.kt#PollenPreviewTheme" to "a preview theme wrapper",
            "common/AdaptiveLayout.kt#ProvideAppWindow" to "provides a composition local",
            "common/FollowSystemTextSize.kt#FollowSystemTextSize" to "provides the iOS text size as the font scale to its content, draws nothing",
            "navigation/LaunchNavigation.kt#LaunchNavigationEffect" to "an effect, draws nothing",
            "navigation/AccountDeletionProgress.kt#AccountDeletionGate" to "a gate: the progress screen or the caller's content",
            "navigation/AccountDeletionProgress.kt#SectionRestartOnDeletionEffect" to "an effect, draws nothing",
            "common/SaveableState.kt#ClearWhenTurnedReadOnly" to "an effect, draws nothing",
            "navigation/AppForegroundEffect.kt#AppForegroundEffect" to "a lifecycle effect, draws nothing",
            "common/PlatformUi.android.kt#NotificationCategoriesLanguageEffect" to "an effect, draws nothing",
            "common/PlatformUi.ios.kt#NotificationCategoriesLanguageEffect" to "an effect, draws nothing",
            "diary/FullScreenSheetPlatform.android.kt#FullScreenSheetSystemBars" to "an effect on the sheet's dialog window, draws nothing",
            "diary/FullScreenSheetPlatform.ios.kt#FullScreenSheetSystemBars" to "an effect on the sheet's dialog window, draws nothing",
            "common/PlatformUi.android.kt#PlatformInteractionEffects" to "wraps its content in the interaction sound setting, draws nothing",
            "common/PlatformUi.ios.kt#PlatformInteractionEffects" to "calls its content unchanged, draws nothing",
            "common/PlatformUi.android.kt#WithPlatformPickerLocale" to "provides the picker's locale to its content, draws nothing",
            "common/PlatformUi.ios.kt#WithPlatformPickerLocale" to "calls its content unchanged, draws nothing",
            "common/PlatformUi.android.kt#PlatformBackHandler" to "a back handler effect, draws nothing",
            "common/PlatformUi.ios.kt#PlatformBackHandler" to "a back handler effect (edge swipe, Esc), draws nothing",
            "diary/CalendarGrid.kt#PollenLevelLegendItems" to "emits several items into the caller's FlowRow",
            "diary/MedicationPickerSheet.kt#ReminderSection" to "emits several rows into the picker's column",
            "settings/SettingsPickers.kt#StartViewPicker" to "emits a label and radio rows into Seaded's column",
            "settings/SettingsPickers.kt#DiaryTabPicker" to "emits a label and radio rows into Seaded's column",
            "settings/SettingsPickers.kt#ThemePicker" to "emits a label and radio rows into Seaded's column",
            "settings/SettingsSectionContent.kt#LanguagePicker" to "emits a label, radio rows and a divider into Seaded's column",
            "settings/SettingsPickers.kt#StudyVariantPicker" to "emits a label, a hint and radio rows into Seaded's column",
            "diary/TodayDose.kt#FollowSavedCompletion" to "an effect, draws nothing",
            "diary/UnifiedDiaryCalendar.kt#UnifiedDiaryEntryHost" to "hosts form B's window and offers its removal undo, draws nothing itself",
            "settings/SettingsAccountSection.kt#SettingsAccountSection" to "emits several cards into Seaded's column",
            "settings/SettingsAccountSection.kt#SettingsRelationRequests" to "emits labels and cards into Seaded's column",
            "settings/SettingsDependentsSection.kt#SettingsDependentsSection" to "emits several rows into Seaded's column",
            "settings/SettingsPairingSection.kt#SettingsPairingSection" to "emits several rows into Seaded's column",
            "settings/SettingsSourcesSection.kt#SettingsSourcesSection" to "emits a divider and the credits into Seaded's column",
        )
    }
}
