package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AtomicStateFlowUpdateSourceTest {

    private data class Allowed(val path: String, val holder: String, val count: Int)

    private val allowlist = listOf(
        Allowed("main/kotlin/ee/nano/sync/SyncViewModel.kt", "_sharedStartDate", 1),
        Allowed("main/kotlin/ee/nano/sync/SyncViewModel.kt", "_sharedEndDate", 1),
        Allowed("main/kotlin/ee/nano/sync/SyncViewModel.kt", "_forecastTrendMarkedDates", 1),
        Allowed("main/kotlin/ee/nano/sync/SyncViewModel.kt", "_forecastMarkIconsByDate", 1),
    )

    @Test
    fun `no non-test source read-modify-writes a MutableStateFlow`() {
        val root = repoFile("oie/src")
        val sources = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file -> file.relativeTo(root).path.substringBefore(File.separatorChar).let { !it.startsWith("test") && !it.startsWith("androidTest") } }
            .associate { it.relativeTo(root).invariantSeparatorsPath to kotlinWithoutComments(it.readText()) }
        val diary = "main/kotlin/ee/nano/sync/DiarySyncManager.kt"
        assertTrue("The scan lost $diary or its holders", "_childrenQuickMarks" in mutableStateFlowNames(sources[diary].orEmpty()))

        val found = sources.flatMap { (path, code) -> readModifyWrites(code).map { Triple(path, it.holder, it.text) } }
        val allowed = allowlist.associate { (it.path to it.holder) to it.count }
        val counts = found.groupingBy { it.first to it.second }.eachCount()

        val offenders = found.filter { (path, holder, _) -> (counts[path to holder] ?: 0) > (allowed[path to holder] ?: 0) }
        assertTrue("Write these with update { … }: $offenders", offenders.isEmpty())
        val stale = allowed.filter { (key, count) -> (counts[key] ?: 0) < count }
        assertEquals("allowlist entries above their writes; lower or delete them", emptyMap<Pair<String, String>, Int>(), stale)
    }

    @Test
    fun `the scan catches each read-modify-write form and ignores the atomic and unrelated ones`() {
        val source = """
            class Loader(private val uiState: MutableStateFlow<State>) {
            private val _a = MutableStateFlow(0)
            private val _b: MutableStateFlow<Set<Int>> = MutableStateFlow(emptySet())
            val b: StateFlow<Set<Int>> = _b.asStateFlow()
            val chip = remember { mutableStateOf(setOf<Int>()) }
            fun f() {
                _a.value = _a.value + 1
                _b.value = _b.value - 3
                uiState.value = uiState.value.copy(zoom = 2f)
                this._a.value = this._a.value * 2
                _a.value += 1
                _a.value++
                _b.value = if (done) {
                    _b.value - 4
                } else emptySet()
                uiState.value =
                    uiState.value.copy(zoom = 1f)
                _a.value -= 1
                _a.value--
                _a.value = this._a.value + 1
                _b.value = b.value + 5
                _a.update { it + 1 }
                _b.value = emptySet()
                if (_a.value == _a.value) return
                chip.value = chip.value + 1
                // _a.value = _a.value + 1
                _a.value = 0
                    .plus(1)
                _b.value = setOf(1)
                log(_b.value)
            }
            fun g() {
                val current = uiState.value ?: return
                load()
                uiState.value = current.copy(zoom = 3f)
                val snapshot = b.value
                _b.value = snapshot + 1
                val other = _a.value
                _b.value = setOf(other)
            }
            fun h() {
                _b.value = snapshot
            }
            }
        """.trimIndent()

        val code = kotlinWithoutComments(source)
        assertEquals(setOf("uiState", "_a", "_b"), mutableStateFlowNames(code))
        assertEquals(
            listOf(7, 8, 9, 10, 11, 12, 13, 16, 18, 19, 20, 21, 35, 37),
            readModifyWrites(code).map { it.text.substringBefore(':').toInt() },
        )
        assertEquals(emptyList<Any>(), readModifyWrites("val chip = mutableStateOf(0)\nfun f() { chip.value = chip.value + 1 }"))
    }

    private data class Write(val holder: String, val text: String)

    private fun mutableStateFlowNames(code: String): Set<String> =
        DECLARATION.findAll(code).map { it.groupValues[1] }.toSet()

    private fun readModifyWrites(code: String): List<Write> {
        val flowNames = mutableStateFlowNames(code)
        val lines = code.split('\n')
        return lines.indices.flatMap { i ->
            ASSIGNMENT.findAll(lines[i]).mapNotNull { match ->
                val (holder, op) = match.destructured
                val name = holder.removePrefix("this.")
                val hit = name in flowNames && (
                    op != "=" || reads(name).containsMatchIn(statement(lines, i, match.range.last + 1)) ||
                        copiesInFunction(lines, i, name).any { Regex("""\b$it\b""").containsMatchIn(statement(lines, i, match.range.last + 1)) }
                    )
                if (hit) Write(name, "${i + 1}: ${lines[i].trim()}") else null
            }.toList()
        }
    }

    private fun reads(name: String): Regex {
        val base = Regex.escape(name.removePrefix("_"))
        return Regex("""(?<![\w.])(?:this\.)?_?$base\.value\b""")
    }

    private fun copiesInFunction(lines: List<String>, i: Int, name: String): List<String> {
        val start = (i - 1 downTo 0).firstOrNull { FUNCTION.containsMatchIn(lines[it]) } ?: 0
        val copy = Regex("""\bva[lr]\s+(\w+)\s*=\s*""" + reads(name).pattern)
        return (start until i).flatMap { j -> copy.findAll(lines[j]).map { it.groupValues[1] }.toList() }
    }

    private fun statement(lines: List<String>, i: Int, from: Int): String {
        val indent = lines[i].indentWidth()
        val continuation = lines.drop(i + 1).takeWhile { it.isBlank() || it.indentWidth() > indent }
        return (listOf(lines[i].substring(from)) + continuation).joinToString("\n")
    }

    private fun String.indentWidth() = takeWhile { it == ' ' || it == '\t' }.length

    private companion object {
        val DECLARATION = Regex("""\b(\w+)\s*(?::\s*(?:kotlinx\.coroutines\.flow\.)?MutableStateFlow\b|=\s*(?:kotlinx\.coroutines\.flow\.)?MutableStateFlow\s*[<(])""")
        val ASSIGNMENT = Regex("""(?<![\w.])((?:this\.)?\w+)\.value\s*(\+\+|--|[-+*/%]=|=(?!=))""")
        val FUNCTION = Regex("""(?:^|\s)fun\s""")
    }
}
