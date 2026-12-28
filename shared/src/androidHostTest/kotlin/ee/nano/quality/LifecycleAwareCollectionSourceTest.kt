package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LifecycleAwareCollectionSourceTest {

    @Test
    fun `no non-test source collects without the lifecycle or shares for the whole scope`() {
        val sources = productionSources()
        assertTrue("Scanned only ${sources.size} production files", sources.size > 100)

        val offenders = sources.flatMap { file -> violations(file.readText()).map { "${file.path}:$it" } }

        assertTrue(
            "Use collectAsStateWithLifecycle() and SharingStarted.WhileSubscribed(5.seconds) instead: $offenders",
            offenders.isEmpty()
        )
    }

    @Test
    fun `the scan finds every forbidden form and ignores comments and the lifecycle-aware call`() {
        val source = """
            import androidx.compose.runtime.collectAsState
            import androidx.lifecycle.compose.collectAsStateWithLifecycle
            val a by vm.a.collectAsState()
            val b by vm.b.collectAsStateWithLifecycle()
            val c by vm.c?.collectAsState (initial = 0)
            // val d by vm.d.collectAsState()
            /* .stateIn(scope, SharingStarted.Lazily, 0) */
            val e = f.stateIn(scope, SharingStarted.Lazily, 0)
            val g = f.stateIn(scope, SharingStarted.WhileSubscribed(5.seconds), 0)
            val h by vm.h.collectAsState<Int>(initial = 0)
            val i = vm.i.let(Flow<Int>::collectAsState)
            val j = f.shareIn(scope, SharingStarted.Eagerly)
            import kotlinx.coroutines.flow.SharingStarted.Companion.Lazily
        """.trimIndent()

        assertEquals(listOf(1, 3, 5, 8, 10, 11, 12, 13), violations(source))
    }

    private fun violations(text: String): List<Int> {
        val code = kotlinWithoutComments(text)
        return forbidden.flatMap { pattern -> pattern.findAll(code).map { lineOf(code, it.range.first) } }.sorted()
    }

    private fun lineOf(code: String, offset: Int): Int = code.substring(0, offset).count { it == '\n' } + 1

    private companion object {
        val forbidden = listOf(
            Regex("""\bcollectAsState\b"""),
            Regex("""\bSharingStarted\.(?:Companion\.)?(?:Lazily|Eagerly)\b""")
        )
    }
}
