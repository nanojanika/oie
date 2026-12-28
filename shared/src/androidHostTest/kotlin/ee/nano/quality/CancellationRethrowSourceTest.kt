package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CancellationRethrowSourceTest {

    @Test
    fun `every broad catch in ui, sync, notification, data and domain rethrows cancellation first, outside the allowlist`() {
        val sources = SCANNED_DIRS.flatMap { dir -> productionSourcesUnder(dir) }
        assertTrue("Scanned only ${sources.size} files under $SCANNED_DIRS", sources.size > MIN_SCANNED_FILES)

        val unguarded = sources.flatMap { file ->
            unguarded(file.readText()).map { "${file.packagePath}#${it.function}" to it.line }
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
            suspend fun ten() { try { k() } catch (e: Exception) { if (e is CancellationException) currentCoroutineContext().ensureActive() } }
            suspend fun eleven() { try { l() } catch (e: CancellationException) { ensureActive(); log(e) } catch (e: Exception) { } }
        """.trimIndent()

        assertEquals(
            listOf(1 to "one", 11 to "four", 18 to "six", 19 to "seven", 20 to "eight", 21 to "nine"),
            unguarded(source).map { it.line to it.function }
        )
    }

    private data class Site(val line: Int, val function: String)

    private fun unguarded(text: String): List<Site> {
        val code = withoutStringContents(kotlinWithoutComments(text))
        return (
            broadCatch.findAll(code).filterNot {
                followsCancellationRethrow(code, it.range.first) || startsWithActiveCheck(code, it)
            } + runCatching.findAll(code)
            )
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
        val handling = code.substring(i + 1, blockEnd).trim()
        return handling == "throw ${clause.groupValues[1]}" || activeCheckFirst.matchesAt(handling, 0)
    }

    private fun startsWithActiveCheck(code: String, catchClause: MatchResult): Boolean =
        activeCheck.matchesAt(code, catchClause.range.last + 1)

    private fun withoutStringContents(code: String): String =
        stringLiteral.replace(code) { m -> m.value.first() + " ".repeat(m.value.length - 2) + m.value.last() }

    private companion object {
        const val MIN_SCANNED_FILES = 50
        val SCANNED_DIRS = listOf("ui", "sync", "notification", "data", "domain")
        val activeCheckFirst = Regex("""(?:currentCoroutineContext\(\)\.)?ensureActive\(\)""")
        val activeCheck = Regex("""\s*\{\s*if \(\w+ is CancellationException\) currentCoroutineContext\(\)\.ensureActive\(\)""")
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
            "ui/analysis/CsvExportPlatform.android.kt#share" to 1,
            "sync/AccountDeletionController.kt#deleteAccount" to 1,
            "sync/AuthSyncManager.kt#signOutAndRestore" to 1,
            "sync/DiarySyncManager.kt#fetchSymptomMarks" to 1,
            "sync/FirestoreListenerManager.kt#mapOrSkip" to 1,
            "sync/FirestoreCompat.kt#getTimestampMillis" to 1,
            "sync/ServerStamps.kt#readServerCopy" to 1,
            "sync/RelationSyncManager.kt#generatePairingCode" to 2,
            "sync/SessionStart.kt#initFirebase" to 1,
            "sync/SessionStart.kt#start" to 1,
            "sync/FailedDeletionResend.kt#restoreUnqueued" to 1,
            "notification/DatabaseUpdateNotice.kt#openForResult" to 3,
            "notification/DiaryDatabaseOpenerImpl.kt#open" to 1,
            "notification/IosMedicationReminderScheduler.kt#loadPlan" to 2,
            "notification/IosMedicationReminderScheduler.kt#putLocked" to 1,
            "notification/IosReminderModels.kt#decodeOrNull" to 1,
            "notification/MedicationReminderReceiver.kt#handleAlarm" to 1,
            "notification/MedicationReminderScheduler.kt#cancelLegacyAlarm" to 1,
            "notification/MedicationReminderScheduler.kt#cancelReminder" to 1,
            "notification/ReminderFireLog.kt#clear" to 1,
            "notification/ReminderFireLog.kt#forget" to 1,
            "notification/ReminderFireLog.kt#forgetPerson" to 1,
            "notification/ReminderFireLog.kt#lastFired" to 1,
            "notification/ReminderFireLog.kt#record" to 1,
            "data/local/FileKeyValueStore.kt#dropLegacy" to 1,
            "data/local/FileKeyValueStore.kt#readLegacy" to 1,
            "data/local/UserProfileStore.kt#getThemeMode" to 1,
            "data/remote/FirestoreMappers.kt#getTimestampOrLong" to 1,
            "data/remote/FirestoreSnapshotCompat.kt#getLong" to 3,
            "data/remote/FirestoreSnapshotCompat.kt#getTextOrNull" to 1,
            "data/repository/CsvFileWriterImpl.kt#writeShareFile" to 1,
            "data/repository/PendingExportFileStoreImpl.kt#read" to 1,
            "data/repository/PendingExportFileStoreImpl.kt#write" to 1,
            "domain/usecase/SaveDiaryEntryUseCase.kt#save" to 1,
            "domain/usecase/ToggleDayMarkUseCase.kt#insertLocalSymptomMark" to 1,
        )
    }
}
