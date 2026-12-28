package ee.nano.testsupport

import ee.nano.quality.prepare
import ee.nano.quality.viewModelBases
import ee.nano.quality.viewModelClasses
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewModelFactoriesTest {

    private val guarded = listOf(
        "CorrelationViewModel", "PollenForecastViewModel", "EffectivenessTimelineViewModel", "CalendarViewModel",
        "PollenViewModel", "AnalysisDataViewModel", "SyncViewModel", "SyncService", "AppViewModel", "SettingsViewModel",
        "ProfileEditorViewModel", "DatabaseGateViewModel",
    )

    private val unguarded = mapOf(
        "UndoViewModel" to "no constructor parameters, so its construction never changes",
    )

    private val testRoots = listOf(
        "shared/src/commonTest", "shared/src/androidHostTest", "shared/src/androidDeviceTest", "shared/src/iosTest",
        "androidApp/src/test", "androidApp/src/androidTest",
    )

    private val mainRoots = listOf(
        "shared/src/commonMain/kotlin", "shared/src/androidMain/kotlin", "shared/src/iosMain/kotlin", "androidApp/src/main/kotlin",
    )

    private val factoryDir = "shared/src/androidHostTest/kotlin/ee/nano/testsupport/"

    private fun isFactoryFile(path: String): Boolean =
        path.startsWith(factoryDir) && path.endsWith("Factories.kt") && '/' !in path.removePrefix(factoryDir)

    private val exempt: (String) -> Boolean = ::isFactoryFile

    private val aliasImport = Regex("""^[ \t]*import[ \t]+[\w.]*?\b(\w+)[ \t]+as[ \t]+(\w+)""", RegexOption.MULTILINE)
    private val typeAlias = Regex("""\btypealias\s+(\w+)\s*=\s*[\w.]*?\b(\w+)\b(?!\s*[.<])""")

    private fun constructions(code: String): Sequence<MatchResult> {
        val aliases = (
            aliasImport.findAll(code).map { it.groupValues[1] to it.groupValues[2] } +
                typeAlias.findAll(code).map { it.groupValues[2] to it.groupValues[1] }
            )
            .filter { (name, _) -> name in guarded }.map { (_, alias) -> alias }
        val names = (guarded + aliases).joinToString("|")
        return Regex("""\b(?:$names)\s*\(|::(?:$names)\b""").findAll(code)
    }

    private fun kotlinFiles(roots: List<String>): List<Pair<String, File>> {
        val root = checkNotNull(repoFile("shared/src").parentFile?.parentFile)
        return roots.map { repoPath(it) }.filter { it.isDirectory }
            .flatMap { it.walkTopDown() }
            .filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(root).invariantSeparatorsPath to it }
            .sortedBy { it.first }
    }

    @Test
    fun `tests build view models and sync service only through the factories`() {
        val offenders = kotlinFiles(testRoots)
            .filterNot { (path, _) -> exempt(path) }
            .flatMap { (path, file) ->
                val code = prepare(file.readText())
                constructions(code).map { "$path:${lineOf(code, it.range.first)}" }.toList()
            }

        assertEquals(
            "Build these through ee.nano.testsupport's factories (ViewModelFactories.kt; in androidTest, one exempt factory file of its own) instead of: $offenders",
            emptyList<String>(),
            offenders,
        )
    }

    @Test
    fun `the check catches every construction form and lets other uses through`() {
        val mustCatch = listOf(
            "val vm = CorrelationViewModel(dao, getMergedPollenData)",
            "val vm = PollenForecastViewModel(\n    repository = repo,",
            "syncService = SyncService (context, testScope, profileStore, dao)",
            "ee.nano.sync.SyncViewModel(profileStore, dao, contextRepo, syncService)",
            "val make = ::CalendarViewModel",
            "import ee.nano.ui.diary.CalendarViewModel as Cvm\nval vm = Cvm(dao)",
            "import ee.nano.sync.SyncService as Service\nval make = ::Service",
            "typealias Cvm = ee.nano.ui.diary.CalendarViewModel\nval vm = Cvm(dao)",
        )
        val mustAllow = listOf(
            "mockk<SyncService>(relaxed = true)",
            "CalendarViewModel.resolveTakenEntryIds(logs, entries, day)",
            "private lateinit var syncService: SyncService",
            "SyncService::class.java",
            "class SyncServiceRoleTest {",
            "sourceFile(\"src/main/kotlin/ee/nano/ui/analysis/AnalysisDataViewModel.kt\")",
            "metroViewModel<EffectivenessTimelineViewModel>()",
            "// CalendarViewModel(dao, pollenRepo, application)",
            "val viewModel = calendarViewModel(dao = dao, pollenRepo = pollenRepo, application = application)",
            "val sample = \"CalendarViewModel(dao)\"",
            "val sample = \"\"\"\n    SyncViewModel(store)\n\"\"\"",
            "import ee.nano.ui.diary.CalendarViewModel as Cvm\nval vm = calendarViewModel(pollenRepo = repo)",
            "import ee.nano.data.local.DiaryDao as Dao\nval d = Dao()",
        )

        val missed = mustCatch.filterNot { constructions(prepare(it)).any() }
        val flagged = mustAllow.filter { constructions(prepare(it)).any() }

        assertEquals(emptyList<String>(), missed)
        assertEquals(emptyList<String>(), flagged)
    }

    @Test
    fun `every guarded type still exists and has a factory`() {
        val main = kotlinFiles(mainRoots).joinToString("\n") { (_, file) -> kotlinWithoutComments(file.readText()) }
        val undeclared = guarded.filterNot {
            Regex("""\bclass\s+$it(?:\s+(?:(?:public|internal|protected|private)\s+)?constructor)?\s*\(""").containsMatchIn(main)
        }
        assertEquals("guarded names no longer declared as classes in src/main; update the guard", emptyList<String>(), undeclared)

        val factoryFiles = kotlinFiles(listOf(factoryDir)).filter { (path, _) -> isFactoryFile(path) }
        assertTrue("no factory file (*Factories.kt) in $factoryDir", factoryFiles.isNotEmpty())
        val factories = factoryFiles.joinToString("\n") { (_, file) -> kotlinWithoutComments(file.readText()) }
        val unconstructed = guarded.filterNot { Regex("""\b$it\s*\(""").containsMatchIn(factories) }
        assertTrue("ViewModelFactories.kt constructs none of: $unconstructed", unconstructed.isEmpty())
    }

    @Test
    fun `every view model in src main is guarded or listed as unguarded with a reason`() {
        val main = kotlinFiles(mainRoots).map { (_, file) -> prepare(file.readText()) }
        val bases = viewModelBases(main)
        val viewModels = main.flatMap { code -> viewModelClasses(code, bases).map { it.name } }.toSet()
        assertTrue("found only $viewModels - the check would be vacuous", viewModels.size >= 8)

        val uncovered = viewModels - guarded.toSet() - unguarded.keys
        assertEquals("add a factory and a guard entry, or an unguarded entry with its reason, for", emptySet<String>(), uncovered)
        assertEquals("unguarded entries that are no longer view models in src/main", emptySet<String>(), unguarded.keys - viewModels)
    }

    private fun lineOf(code: String, offset: Int): Int = code.substring(0, offset).count { it == '\n' } + 1
}
