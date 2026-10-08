package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CancellationRethrowSourceTest {

    @Test
    fun `every broad catch in ui and sync rethrows cancellation first, outside the allowlist`() {
        val root = repoFile("oie/src/main/kotlin/ee/nano")
        val sources = listOf("ui", "sync").flatMap { dir ->
            root.resolve(dir).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        }
        assertTrue("Scanned only ${sources.size} files under $root", sources.size > MIN_SCANNED_FILES)

        val unguarded = sources.flatMap { file ->
            unguarded(file.readText()).map { "${file.relativeTo(root).invariantSeparatorsPath}#${it.function}" to it.line }
        }
        val counts = unguarded.groupingBy { it.first }.eachCount()

        assertEquals(
            "Add `catch (e: CancellationException) { throw e }` before the broad catch, or, when its try " +
                "cannot suspend, list its function in ALLOWED with the reason. Unguarded: $unguarded",
            ALLOWED,
            counts
        )
    }

    @Test
    fun `the scan flags only broad catches not directly after a rethrowing cancellation catch`() {
        val source = """
            fun one() { try { a() } catch (e: Exception) { } }
            fun two() { try { b() } catch (e: CancellationException) { throw e } catch (_: Exception) { } }
            suspend fun three() {
                try {
                    c("}")
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (t: Throwable) {
                }
            }
            fun four() { try { d() } catch (e: IOException) { } catch (e: Exception) { } }
            // try { e() } catch (e: Exception) { }
            fun five() {
                try { f() }
                catch (ce: CancellationException) { throw ce }
                catch (e: Exception) { }
            }
            fun six() { try { g() } catch (e: IllegalStateException) { } }
            fun seven() { try { h() } catch (e: CancellationException) { log(e) } catch (e: RuntimeException) { } }
            fun eight() { try { i() } catch (e: CancellationException) { if (x) throw e } catch (e: Exception) { } }
            fun nine() = runCatching { j() }
        """.trimIndent()

        assertEquals(
            listOf(1 to "one", 11 to "four", 18 to "six", 19 to "seven", 20 to "eight", 21 to "nine"),
            unguarded(source).map { it.line to it.function }
        )
    }

    private data class Site(val line: Int, val function: String)

    private fun unguarded(text: String): List<Site> {
        val code = withoutStringContents(kotlinWithoutComments(text))
        return (broadCatch.findAll(code).filterNot { followsCancellationRethrow(code, it.range.first) } + runCatching.findAll(code))
            .map { match ->
                val before = code.substring(0, match.range.first)
                Site(before.count { it == '\n' } + 1, functionName.findAll(before).lastOrNull()?.groupValues?.get(1) ?: "<top>")
            }
            .sortedBy { it.line }
            .toList()
    }

    private fun followsCancellationRethrow(code: String, catchAt: Int): Boolean {
        var i = catchAt - 1
        while (i >= 0 && code[i].isWhitespace()) i--
        if (i < 0 || code[i] != '}') return false
        val blockEnd = i
        var depth = 0
        while (i >= 0) {
            when (code[i]) {
                '}' -> depth++
                '{' -> if (--depth == 0) break
            }
            i--
        }
        if (i <= 0) return false
        val clause = cancellationCatchEnd.find(code.substring(0, i).trimEnd()) ?: return false
        return code.substring(i + 1, blockEnd).trim() == "throw ${clause.groupValues[1]}"
    }

    private fun withoutStringContents(code: String): String =
        stringLiteral.replace(code) { m -> m.value.first() + " ".repeat(m.value.length - 2) + m.value.last() }

    private companion object {
        const val MIN_SCANNED_FILES = 50
        val broadCatch = Regex(
            """\bcatch\s*\(\s*\w+\s*:\s*(?:kotlin\.|java\.lang\.)?(?:Exception|Throwable|RuntimeException|IllegalStateException)\s*\)"""
        )
        val runCatching = Regex("""\brunCatching\b""")
        val cancellationCatchEnd = Regex(
            """\bcatch\s*\(\s*(\w+)\s*:\s*(?:kotlinx\.coroutines\.|kotlin\.coroutines\.cancellation\.|java\.util\.concurrent\.)?CancellationException\s*\)$"""
        )
        val stringLiteral = Regex("\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'")
        val functionName = Regex("""\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(""")

        val ALLOWED = mapOf(
            "ui/oie/OieCard.kt#formatMeasuredTime" to 1,
            "ui/analysis/AnalysisDataScreen.kt#CsvExportEffects" to 1,
            "ui/diary/AddCustomMedicationDialog.kt#AddCustomMedicationDialog" to 1,
            "ui/diary/SymptomMarkCalendar.kt#closeNoteDialog" to 1,
            "sync/AccountDeletionController.kt#deleteAccount" to 1,
            "sync/AuthSyncManager.kt#signOutAndRestore" to 1,
            "sync/DiarySyncManager.kt#fetchSymptomMarks" to 1,
            "sync/FirestoreListenerManager.kt#mapOrSkip" to 1,
            "sync/ServerStamps.kt#readServerCopy" to 1,
            "sync/RelationSyncManager.kt#generatePairingCode" to 2,
            "sync/SyncService.kt#tryInit" to 1,
        )
    }
}
