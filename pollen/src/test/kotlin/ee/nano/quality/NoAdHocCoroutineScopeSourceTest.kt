package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NoAdHocCoroutineScopeSourceTest {

    private class ScopeRule(val name: String, val regex: Regex)

    private val rules = listOf(
        ScopeRule("CoroutineScope(", Regex("""(?<![\w.])CoroutineScope\s*\(""")),
        ScopeRule("object : CoroutineScope", Regex("""\bobject\s*:\s*CoroutineScope\b""")),
        ScopeRule("MainScope(", Regex("""(?<![\w.])MainScope\s*\(""")),
        ScopeRule("GlobalScope", Regex("""(?<![\w.])GlobalScope\b""")),
        ScopeRule("Dispatchers.IO", Regex("""(?<![\w.])Dispatchers\.IO\b""")),
        ScopeRule("Dispatchers.Default", Regex("""(?<![\w.])Dispatchers\.Default\b""")),
        ScopeRule("Dispatchers.Unconfined", Regex("""(?<![\w.])Dispatchers\.Unconfined\b""")),
        ScopeRule("own thread pool", Regex("""\b(newSingleThreadContext|newFixedThreadPoolContext|asCoroutineDispatcher)\s*\(""")),
    )

    private data class Allowed(val path: String, val rule: String, val count: Int)

    private val allowlist = listOf(
        Allowed("main/kotlin/ee/nano/ui/common/UndoController.kt", "CoroutineScope(", 1),
    )

    private val testAllowlist = listOf(
        Allowed("test/kotlin/ee/nano/data/repository/PollenForecastRepositoryTest.kt", REAL_SCOPE, 3),
        Allowed("androidTest/kotlin/ee/nano/sync/DependentIdsServerConfirmationTest.kt", REAL_SCOPE, 1),
    )

    @Test
    fun `no test builds a stand-in scope on a real dispatcher`() {
        val root = repoFile("pollen/src")
        val sources = root.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filter { file -> file.relativeTo(root).path.substringBefore(File.separatorChar).let { it.startsWith("test") || it.startsWith("androidTest") } }
            .toList()
        assertTrue("Scanned only ${sources.size} test files under $root", sources.size > 100)

        val found: Map<Pair<String, String>, Int> = sources.flatMap { file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            testUses(file.readText()).map { (rule, count) -> (path to rule) to count }
        }.toMap()
        val allowed = testAllowlist.associate { (it.path to it.rule) to it.count }

        val offenders = found.filter { (key, count) -> count > (allowed[key] ?: 0) }
        assertTrue(
            "Use backgroundScope, a scope on a test dispatcher or virtualTimeAppScope() instead of: $offenders",
            offenders.isEmpty(),
        )
        val stale = allowed.filter { (key, count) -> (found[key] ?: 0) < count }
        assertEquals("allowlist entries above their uses; lower or delete them", emptyMap<Pair<String, String>, Int>(), stale)
    }

    @Test
    fun `the test rule catches real-dispatcher scopes and passes test-dispatcher ones`() {
        assertEquals(mapOf(REAL_SCOPE to 1), testUses("val s = CoroutineScope(Dispatchers.Unconfined)"))
        assertEquals(mapOf(REAL_SCOPE to 1), testUses("val s = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)"))
        assertEquals(mapOf(REAL_SCOPE to 1), testUses("f(CoroutineScope(Job()))"))
        assertEquals(mapOf(REAL_SCOPE to 2), testUses("CoroutineScope(SupervisorJob())\nCoroutineScope(Dispatchers.Default + Job())"))
        assertEquals(mapOf("GlobalScope" to 1), testUses("GlobalScope.launch { }"))

        assertEquals(emptyMap<String, Int>(), testUses("val s = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(scheduler))"))
        assertEquals(emptyMap<String, Int>(), testUses("val s = CoroutineScope(testDispatcher)"))
        assertEquals(emptyMap<String, Int>(), testUses("val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)"))
        assertEquals(emptyMap<String, Int>(), testUses("UndoController(CoroutineScope(Job().apply { cancel() }))"))
        assertEquals(emptyMap<String, Int>(), testUses("withContext(Dispatchers.IO) { }; async(Dispatchers.IO) { }"))
        assertEquals(emptyMap<String, Int>(), testUses("// CoroutineScope(Dispatchers.IO)\nval t = \"CoroutineScope(Job())\""))
    }

    private fun testUses(source: String): Map<String, Int> {
        val code = kotlinWithoutCommentsAndLiterals(source).replace("kotlinx.coroutines.", "")
        val realScopes = Regex("""(?<![\w.])CoroutineScope\s*\(""").findAll(code).count { isRealDispatcherContext(arguments(code, it.range.last)) }
        val global = Regex("""(?<![\w.])GlobalScope\b""").findAll(code).count()
        return mapOf(REAL_SCOPE to realScopes, "GlobalScope" to global).filterValues { it > 0 }
    }

    private fun arguments(code: String, open: Int): String {
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return code.substring(open + 1, i)
            }
        }
        return code.substring(open + 1)
    }

    private fun isRealDispatcherContext(context: String): Boolean =
        Regex("""(?<![\w.])Dispatchers\.(IO|Default|Unconfined)\b""").containsMatchIn(context) ||
            context.replace(Regex("""(?<![\w.])(SupervisorJob|Job)\s*\(\s*\)"""), "").replace("+", "").isBlank()

    @Test
    fun `outside di no source builds its own scope or hard-codes a dispatcher`() {
        val root = repoFile("pollen/src")
        val sources = root.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filter { file -> file.relativeTo(root).path.substringBefore(File.separatorChar).let { !it.startsWith("test") && !it.startsWith("androidTest") } }
            .filterNot { it.relativeTo(root).invariantSeparatorsPath.contains("/ee/nano/di/") }
            .toList()
        assertTrue("Scanned only ${sources.size} files under $root", sources.size > 100)

        val found: Map<Pair<String, String>, Int> = sources.flatMap { file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            uses(file.readText()).map { (rule, count) -> (path to rule) to count }
        }.toMap()
        val allowed = allowlist.associate { (it.path to it.rule) to it.count }

        val offenders = found.filter { (key, count) -> count > (allowed[key] ?: 0) }
        assertTrue(
            "Use the application scope and inject the dispatcher (coroutineModule) instead of: $offenders",
            offenders.isEmpty(),
        )
        val stale = allowed.filter { (key, count) -> (found[key] ?: 0) < count }
        assertEquals("allowlist entries above their uses; lower or delete them", emptyMap<Pair<String, String>, Int>(), stale)
    }

    @Test
    fun `the rules catch each ad-hoc form and ignore comments, types and injected use`() {
        assertEquals(setOf("CoroutineScope(", "Dispatchers.IO"), violations("val s = CoroutineScope(Dispatchers.IO)"))
        assertEquals(setOf("CoroutineScope(", "Dispatchers.Default"), violations("CoroutineScope(SupervisorJob() + Dispatchers.Default)"))
        assertEquals(setOf("GlobalScope"), violations("GlobalScope.launch { }"))
        assertEquals(setOf("MainScope("), violations("private val s = MainScope()"))
        assertEquals(setOf("Dispatchers.IO"), violations("withContext(Dispatchers.IO) { }"))
        assertEquals(setOf("Dispatchers.Unconfined"), violations("launch(Dispatchers.Unconfined) { }"))
        assertEquals(setOf("object : CoroutineScope"), violations("val s = object : CoroutineScope { override val coroutineContext = job }"))
        assertEquals(setOf("own thread pool"), violations("val d = Executors.newFixedThreadPool(2).asCoroutineDispatcher()"))
        assertEquals(setOf("own thread pool"), violations("val d = newSingleThreadContext(\"x\")"))
        assertEquals(setOf("Dispatchers.IO"), violations("withContext(kotlinx.coroutines.Dispatchers.IO) { }"))
        assertEquals(setOf("GlobalScope"), violations("kotlinx.coroutines.GlobalScope.launch { }"))
        assertEquals(setOf("CoroutineScope("), violations("val s = kotlinx.coroutines.CoroutineScope(job)"))
        assertEquals(setOf("Dispatchers.IO"), violations("import kotlinx.coroutines.Dispatchers.IO\nfun f() = withContext(IO) { }"))
        assertEquals(mapOf("Dispatchers.IO" to 2), uses("withContext(Dispatchers.IO) { }\nwithContext(Dispatchers.IO) { }"))

        assertEquals(emptySet<String>(), violations("class A(private val scope: CoroutineScope, io: CoroutineDispatcher)"))
        assertEquals(emptySet<String>(), violations("scope.launch(ioDispatcher) { withContext(Dispatchers.Main) { } }"))
        assertEquals(emptySet<String>(), violations("val s = rememberCoroutineScope()"))
        assertEquals(emptySet<String>(), violations("// CoroutineScope(Dispatchers.IO)\n/* GlobalScope */ val x = 1"))
        assertEquals(emptySet<String>(), violations("""val m = "*/*" ; val u = "a//b" """))
    }

    private companion object {
        const val REAL_SCOPE = "real-dispatcher CoroutineScope("
    }

    private fun violations(source: String): Set<String> = uses(source).keys

    private fun uses(source: String): Map<String, Int> {
        val code = kotlinWithoutComments(source).replace("kotlinx.coroutines.", "")
        return rules.associate { rule -> rule.name to rule.regex.findAll(code).count() }.filterValues { it > 0 }
    }
}
