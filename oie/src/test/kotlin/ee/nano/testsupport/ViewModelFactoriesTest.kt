package ee.nano.testsupport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewModelFactoriesTest {

    private val guarded = listOf(
        "CorrelationViewModel", "OieForecastViewModel", "EffectivenessTimelineViewModel", "CalendarViewModel",
        "OieViewModel", "AnalysisDataViewModel", "SyncViewModel", "SyncService",
    )

    private val directConstruction = guarded.joinToString("|").let { names -> Regex("""\b(?:$names)\s*\(|::(?:$names)\b""") }

    private val exempt = setOf(
        "test/kotlin/ee/nano/testsupport/ViewModelFactories.kt",
        "test/kotlin/ee/nano/testsupport/ViewModelFactoriesTest.kt",
    )

    @Test
    fun `tests build view models and sync service only through the factories`() {
        val src = repoFile("oie/src")
        val offenders = repoFile("oie/src/test").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filterNot { it.relativeTo(src).invariantSeparatorsPath in exempt }
            .flatMap { file ->
                val code = kotlinWithoutComments(file.readText())
                directConstruction.findAll(code).map { "${file.relativeTo(src).invariantSeparatorsPath}:${lineOf(code, it.range.first)}" }
            }
            .toList()

        assertEquals("Build these through ee.nano.testsupport's factories (ViewModelFactories.kt) instead of: $offenders", emptyList<String>(), offenders)
    }

    @Test
    fun `the check catches every construction form and lets other uses through`() {
        val mustCatch = listOf(
            "val vm = CorrelationViewModel(dao, getMergedOieData)",
            "val vm = OieForecastViewModel(\n    repository = repo,",
            "syncService = SyncService (context, testScope, profileStore, dao)",
            "ee.nano.sync.SyncViewModel(profileStore, dao, contextRepo, syncService)",
            "val make = ::CalendarViewModel",
        )
        val mustAllow = listOf(
            "mockk<SyncService>(relaxed = true)",
            "CalendarViewModel.resolveTakenEntryIds(logs, entries, day)",
            "private lateinit var syncService: SyncService",
            "SyncService::class.java",
            "class SyncServiceRoleTest {",
            "sourceFile(\"src/main/kotlin/ee/nano/ui/analysis/AnalysisDataViewModel.kt\")",
            "koin.get<EffectivenessTimelineViewModel>()",
            "// CalendarViewModel(dao, oieRepo, application)",
            "val viewModel = calendarViewModel(dao = dao, oieRepo = oieRepo, application = application)",
        )

        val missed = mustCatch.filterNot { directConstruction.containsMatchIn(kotlinWithoutComments(it)) }
        val flagged = mustAllow.filter { directConstruction.containsMatchIn(kotlinWithoutComments(it)) }

        assertEquals(emptyList<String>(), missed)
        assertEquals(emptyList<String>(), flagged)
    }

    @Test
    fun `every guarded type still exists and has a factory`() {
        val main = repoFile("oie/src/main/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }
            .joinToString("\n") { kotlinWithoutComments(it.readText()) }
        val undeclared = guarded.filterNot { Regex("""\bclass\s+$it\s*\(""").containsMatchIn(main) }
        assertEquals("guarded names no longer declared as classes in src/main; update the guard", emptyList<String>(), undeclared)

        val factories = kotlinWithoutComments(repoFile("oie/src/test/kotlin/ee/nano/testsupport/ViewModelFactories.kt").readText())
        val unconstructed = guarded.filterNot { Regex("""\b$it\s*\(""").containsMatchIn(factories) }
        assertTrue("ViewModelFactories.kt constructs none of: $unconstructed", unconstructed.isEmpty())
    }

    private fun lineOf(code: String, offset: Int): Int = code.substring(0, offset).count { it == '\n' } + 1
}
