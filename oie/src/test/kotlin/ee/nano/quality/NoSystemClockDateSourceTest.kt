package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NoSystemClockDateSourceTest {

    private class Rule(val name: String, val regex: Regex, val onlyIn: String? = null)

    private val rules = listOf(
        Rule(
            "java.time now",
            Regex("""\b(Instant|LocalDate|LocalDateTime|LocalTime|ZonedDateTime|OffsetDateTime|OffsetTime|YearMonth|Year|MonthDay)\s*(\.\s*now\s*\(|::\s*now\b)"""),
        ),
        Rule("system Clock", Regex("""\bClock\s*(\.|::)\s*(system\w*|tick\w*|System)\b""")),
        Rule("Calendar or Date", Regex("""\bCalendar\s*(\.|::)\s*getInstance\b|\bGregorianCalendar\s*\(|\bDate\s*\(\s*\)""")),
        Rule("DefaultClock(", Regex("""\bDefaultClock\s*\(|::\s*DefaultClock\b""")),
        Rule("System.currentTimeMillis", Regex("""\bSystem\s*(\.|::)\s*currentTimeMillis\b""")),
        Rule("clock-less DateUtils day", Regex("""\bfun\s+(today|daysAgo|daysAhead)\s*\((?![^)]*\bIClock\b)"""), DATE_UTILS),
    )

    private data class Allowed(val path: String, val rule: String, val count: Int)

    private val allowlist = listOf(
        Allowed("main/kotlin/ee/nano/util/Clock.kt", "java.time now", 1),
        Allowed("main/kotlin/ee/nano/di/DataModule.kt", "DefaultClock(", 1),
        Allowed("main/kotlin/ee/nano/ui/common/LocalAppClock.kt", "DefaultClock(", 1),
        Allowed("main/kotlin/ee/nano/domain/model/DiaryEntry.kt", TIMESTAMP, 1),
        Allowed("main/kotlin/ee/nano/domain/model/MedicationEntry.kt", TIMESTAMP, 1),
        Allowed("main/kotlin/ee/nano/domain/model/MedicationRecord.kt", TIMESTAMP, 1),
        Allowed("main/kotlin/ee/nano/domain/model/MedicationTakenLog.kt", TIMESTAMP, 1),
        Allowed("main/kotlin/ee/nano/domain/model/QuickMark.kt", TIMESTAMP, 1),
        Allowed("main/kotlin/ee/nano/domain/model/SymptomMark.kt", TIMESTAMP, 1),
        Allowed("main/kotlin/ee/nano/data/local/DiaryDatabase.kt", TIMESTAMP, 2),
        Allowed("main/kotlin/ee/nano/data/remote/FirestoreMappers.kt", TIMESTAMP, 2),
        Allowed("main/kotlin/ee/nano/data/repository/RowStamp.kt", TIMESTAMP, 1),
        Allowed("main/kotlin/ee/nano/data/repository/CsvFileWriterImpl.kt", TIMESTAMP, 1),
        Allowed("main/kotlin/ee/nano/domain/sync/RemoteWriteRouter.kt", TIMESTAMP, 2),
        Allowed("main/kotlin/ee/nano/sync/PendingRemoteCleanupFlusher.kt", TIMESTAMP, 1),
        Allowed("main/kotlin/ee/nano/sync/SyncService.kt", TIMESTAMP, 1),
        Allowed("main/kotlin/ee/nano/sync/OwnRecordsListeners.kt", TIMESTAMP, 1),
        Allowed("main/kotlin/ee/nano/ui/diary/CalendarViewModel.kt", TIMESTAMP, 1),
    )

    private fun uses(source: String, path: String = DATE_UTILS): Map<String, Int> {
        val code = kotlinWithoutCommentsAndLiterals(source, keepTemplateCode = true)
        return rules.filter { it.onlyIn == null || it.onlyIn == path }
            .associate { it.name to it.regex.findAll(code).count() }
            .filterValues { it > 0 }
    }

    @Test
    fun `no main source reads a date from the system clock`() {
        val root = repoFile("oie/src")
        val sources = root.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filter { file -> file.relativeTo(root).path.substringBefore(File.separatorChar).let { !it.startsWith("test") && !it.startsWith("androidTest") } }
            .toList()
        val known = File(root, DATE_UTILS)
        assertTrue("The scan of $root missed $known", known in sources)

        val found: Map<Pair<String, String>, Int> = sources.flatMap { file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            uses(file.readText(), path).map { (rule, count) -> (path to rule) to count }
        }.toMap()
        val allowed = allowlist.associate { (it.path to it.rule) to it.count }

        val offenders = found.filter { (key, count) -> count > (allowed[key] ?: 0) }
        val stale = allowed.filter { (key, count) -> (found[key] ?: 0) < count }
        assertTrue(
            "Take the date from the injected IClock (DateUtils.today(clock), LocalAppClock in a composable): $offenders",
            offenders.isEmpty(),
        )
        assertTrue("Allowlist entries above their uses; lower or delete them: $stale", stale.isEmpty())
    }

    @Test
    fun `the scan catches every system-clock form and ignores comments and literals`() {
        val source = """
            val a = Instant.now()
            val b = LocalDate.now(DateUtils.APP_ZONE)
            val c = ZonedDateTime . now ( zone )
            val d = YearMonth::now
            val e = Clock.systemUTC()
            val f = Clock.system(DateUtils.APP_ZONE)
            val g = Clock::systemDefaultZone
            val h = DefaultClock()
            fun today(): String = ""
            fun daysAgo(days: Int): String = ""
            // val i = Instant.now()
            val j = "LocalDate.now(zone) and DefaultClock()"
            val k = DateUtils.today(clock)
            fun today(clock: IClock): String = ""
            fun daysAgo(clock: IClock, days: Int): String = ""
            val l = clock.nowInstant()
            class DefaultClock : IClock
            val m = Instant.ofEpochMilli(0L)
            val n = kotlin.time.Clock.System.now()
            val o = Calendar.getInstance()
            val p = GregorianCalendar()
            val q = java.util.Date()
            val r = ee.nano.util.DefaultClock()
            val s = ::DefaultClock
            val t = System.currentTimeMillis()
            val u = java.lang.System::currentTimeMillis
            val v = timestamp.toDate()
        """.trimIndent()

        assertEquals(
            mapOf(
                "java.time now" to 4, "system Clock" to 4, "Calendar or Date" to 3, "DefaultClock(" to 3,
                "System.currentTimeMillis" to 2, "clock-less DateUtils day" to 2,
            ),
            uses(source),
        )
    }

    private companion object {
        const val DATE_UTILS = "main/kotlin/ee/nano/util/DateUtils.kt"
        const val TIMESTAMP = "System.currentTimeMillis"
    }
}
