package ee.nano.quality

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoSilentCatchSourceTest {

    private val allowedSilent = mapOf(
        "shared/src/commonMain/kotlin/ee/nano/util/AppLog.kt" to 2,
        "shared/src/commonMain/kotlin/ee/nano/sync/OutboxFlusher.kt" to 2,
    )

    private val allowedEmpty = mapOf(
        "shared/src/commonMain/kotlin/ee/nano/util/AppLog.kt" to 1,
        "shared/src/commonMain/kotlin/ee/nano/sync/OutboxFlusher.kt" to 1,
    )

    private val sources: List<RepoSource> by lazy { productionSources() }

    private fun path(file: RepoSource) = file.path

    private fun lineOf(text: String, index: Int) = text.substring(0, index).count { it == '\n' } + 1

    private fun body(text: String, open: Int): String {
        var depth = 0
        for (i in open until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return text.substring(open + 1, i)
            }
        }
        return text.substring(open + 1)
    }

    @Test
    fun `every broad catch logs, rethrows or hands the exception on`() {
        val broad = Regex("""catch\s*\(\s*(\w+)\s*:\s*((?:kotlin\.|java\.lang\.)?(?:Exception|Throwable|RuntimeException))\s*\)\s*\{""")
        val silent = mutableMapOf<String, MutableList<Int>>()
        sources.forEach { file ->
            val text = file.readText()
            broad.findAll(text).forEach { m ->
                val name = m.groupValues[1]
                val b = body(text, m.range.last)
                val handled = "AppLog." in b || Regex("""\bthrow\b""").containsMatchIn(b) ||
                    (name != "_" && Regex("""\b${Regex.escape(name)}\b""").containsMatchIn(b))
                if (!handled) silent.getOrPut(path(file)) { mutableListOf() } += lineOf(text, m.range.first)
            }
        }

        assertEquals(
            "Log the failure with AppLog.w, rethrow it or pass it on; silent: $silent",
            allowedSilent,
            silent.mapValues { it.value.size }
        )
    }

    @Test
    fun `no catch body is empty`() {
        val empty = Regex("""catch\s*\([^)]*\)\s*\{\s*\}""")
        val empties = sources.associate { file -> path(file) to empty.findAll(file.readText()).count() }.filterValues { it > 0 }

        assertEquals(
            "Log the failure; an empty catch is allowed only where a reason says why it is ignored",
            allowedEmpty,
            empties
        )
    }

    @Test
    fun `the scan sees the app code`() {
        assertTrue(sources.any { path(it) == "shared/src/commonMain/kotlin/ee/nano/util/DateUtils.kt" })
    }
}
