package ee.nano.quality

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReadOnlyStateFlowSourceTest {

    @Test
    fun `no non-private flow property exposes its mutable backing flow`() {
        val root = repoFile("pollen/src")
        val sources = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file -> file.relativeTo(root).path.substringBefore(File.separatorChar).let { it != "test" && it != "androidTest" } }
            .toList()
        assertTrue("Scanned only ${sources.size} files under $root", sources.size > 100)

        val offenders = sources.flatMap { file -> mutableExposures(file.readText()).map { "${file.relativeTo(root).path}: $it" } }

        assertTrue("Expose these through asStateFlow() / asSharedFlow(): $offenders", offenders.isEmpty())
    }

    @Test
    fun `the scan recognises every exposing form and ignores the read-only ones`() {
        val source = """
            val type = "*/*"
            val a: StateFlow<Int> = _a
            internal val b: StateFlow<Map<String, List<Long>>> =
                _b
            override val c: StateFlow<Boolean> get() = _c
            val d: StateFlow<Int>
                get() = _d
            private val e: StateFlow<Int> = _e
            val f: StateFlow<Int> = _f.asStateFlow()
            // val g: StateFlow<Int> = _g
            /* val h: StateFlow<Int> = _h */
            val i: StateFlow<Int> = _i.map { it }.stateIn(scope, SharingStarted.Eagerly, 0)
            protected val j: StateFlow<Int> = _j
            val k = _k
            val l: MutableStateFlow<Int> = MutableStateFlow(0)
            val m: kotlinx.coroutines.flow.StateFlow<Int> = _m
            @VisibleForTesting internal val n: StateFlow<Int>? = _n
            val o: StateFlow<Int> get() { return this._o }
            val p: SharedFlow<Int> = _p
            val q: SharedFlow<Int> = _q.asSharedFlow()
            private val r: MutableStateFlow<Int> = MutableStateFlow(0)
            val s = "val t: StateFlow<Int> = _t"
        """.trimIndent()

        assertEquals(listOf("a", "b", "c", "d", "j", "k", "l", "m", "n", "o", "p"), mutableExposures(source))
    }

    private fun mutableExposures(text: String): List<String> {
        val code = text
            .replace(Regex("\"\"\"[\\s\\S]*?\"\"\""), "\"\"")
            .replace(Regex(""""(?:\\.|[^"\\\n])*""""), "\"\"")
            .replace(Regex("""/\*[\s\S]*?\*/"""), " ")
            .replace(Regex("""//[^\n]*"""), " ")
        return exposures.flatMap { pattern -> pattern.findAll(code) }
            .filterNot { Regex("""\bprivate\b""").containsMatchIn(it.groupValues[1]) }
            .sortedBy { it.range.first }
            .map { it.groupValues[2] }
            .toList()
    }

    private companion object {
        const val DECLARATION = """^[ \t]*((?:@[\w:.]+(?:\([^)\n]*\))?[ \t]+|\w+[ \t]+)*)va[lr][ \t]+(\w+)[ \t]*"""
        const val BACKING = """\(?(?:this\.)?_\w+\)?"""

        val exposures = listOf(
            Regex(
                DECLARATION + """:[ \t]*(?:[\w.]+\.)?(?:State|Shared)Flow<[^\n=]*>\??""" +
                    """\s*(?:=\s*|get\(\)\s*=\s*|get\(\)\s*\{\s*return\s+)""" + BACKING + """\s*}?[ \t]*$""",
                RegexOption.MULTILINE
            ),
            Regex(DECLARATION + """:[ \t]*(?:[\w.]+\.)?Mutable(?:State|Shared)Flow<""", RegexOption.MULTILINE),
            Regex(DECLARATION + """=\s*""" + BACKING + """[ \t]*$""", RegexOption.MULTILINE)
        )
    }
}
