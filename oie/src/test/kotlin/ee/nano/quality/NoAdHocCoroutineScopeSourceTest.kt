package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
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
        Allowed("main/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt", "Dispatchers.IO", 2),
    )

    @Test
    fun `outside di no source builds its own scope or hard-codes a dispatcher`() {
        val root = repoFile("oie/src")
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

    private fun violations(source: String): Set<String> = uses(source).keys

    private fun uses(source: String): Map<String, Int> {
        val code = kotlinWithoutComments(source).replace("kotlinx.coroutines.", "")
        return rules.associate { rule -> rule.name to rule.regex.findAll(code).count() }.filterValues { it > 0 }
    }
}
