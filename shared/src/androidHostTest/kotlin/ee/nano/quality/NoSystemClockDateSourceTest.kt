package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoSystemClockDateSourceTest {

    private class Rule(val name: String, val regex: Regex, val onlyIn: String? = null)

    private val rules = listOf(
        Rule(
            "java.time now",
            Regex("""\b(Instant|LocalDate|LocalDateTime|LocalTime|ZonedDateTime|OffsetDateTime|OffsetTime|YearMonth|Year|MonthDay)\s*(\.\s*now\s*\(|::\s*now\b)"""),
        ),
        Rule("system Clock", Regex("""\bClock\s*(\.|::)\s*(system\w*|tick\w*|System)\b(?!\s*\.\s*now\s*\(\s*\)\s*\.\s*toEpochMilliseconds\b)""")),
        Rule("Calendar or Date", Regex("""\bCalendar\s*(\.|::)\s*getInstance\b|\bGregorianCalendar\s*\(|\bDate\s*\(\s*\)|\bNSDate\s*\(\s*\)""")),
        Rule("DefaultClock(", Regex("""\bDefaultClock\s*\(|::\s*DefaultClock\b""")),
        Rule(
            "System.currentTimeMillis",
            Regex("""\bSystem\s*(\.|::)\s*currentTimeMillis\b|\bClock\s*\.\s*System\s*\.\s*now\s*\(\s*\)\s*\.\s*toEpochMilliseconds\b"""),
        ),
        Rule("clock-less DateUtils day", Regex("""\bfun\s+(today|daysAgo|daysAhead)\s*\((?![^)]*\bIClock\b)"""), DATE_UTILS),
    )

    private data class Allowed(val path: String, val rule: String, val count: Int)

    private val allowlist = listOf(
        Allowed("$COMMON/util/Clock.kt", "system Clock", 1),
        Allowed("$COMMON/di/DataModule.kt", "DefaultClock(", 1),
        Allowed("$COMMON/di/metro/AppGraph.kt", "DefaultClock(", 1),
        Allowed("$COMMON/ui/common/LocalAppClock.kt", "DefaultClock(", 1),
        Allowed("$COMMON/domain/model/DiaryEntry.kt", TIMESTAMP, 1),
        Allowed("$COMMON/domain/model/MedicationEntry.kt", TIMESTAMP, 1),
        Allowed("$COMMON/domain/model/MedicationRecord.kt", TIMESTAMP, 1),
        Allowed("$COMMON/domain/model/MedicationTakenLog.kt", TIMESTAMP, 1),
        Allowed("$COMMON/domain/model/QuickMark.kt", TIMESTAMP, 1),
        Allowed("$COMMON/domain/model/SymptomMark.kt", TIMESTAMP, 1),
        Allowed("$COMMON/data/local/DiaryDatabase.kt", TIMESTAMP, 2),
        Allowed("$COMMON/data/remote/FirestoreMappers.kt", TIMESTAMP, 2),
        Allowed("$COMMON/data/repository/RowStamp.kt", TIMESTAMP, 1),
        Allowed("$COMMON/data/repository/CsvFileWriterImpl.kt", TIMESTAMP, 1),
        Allowed("$COMMON/sync/PendingRemoteCleanupFlusher.kt", TIMESTAMP, 1),
        Allowed("$COMMON/sync/SyncService.kt", TIMESTAMP, 1),
        Allowed("$ANDROID/ui/common/PlatformUi.android.kt", TIMESTAMP, 1),
        Allowed("$IOS/ui/common/PlatformUi.ios.kt", "Calendar or Date", 1),
        Allowed("$IOS/sync/IosInstallRecord.kt", "Calendar or Date", 1),
    )

    private fun uses(source: String, path: String = DATE_UTILS): Map<String, Int> {
        val code = kotlinWithoutCommentsAndLiterals(source, keepTemplateCode = true)
        return rules.filter { it.onlyIn == null || it.onlyIn == path }
            .associate { it.name to it.regex.findAll(code).count() }
            .filterValues { it > 0 }
    }

    @Test
    fun `no main source reads a date from the system clock`() {
        val sources = productionSources(setOf("kt", "java"))
        val known = DATE_UTILS
        assertTrue("The scan of the production source sets missed $known", known in sources.map { it.path })

        val found: Map<Pair<String, String>, Int> = sources.flatMap { file ->
            val path = file.path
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

        val kmp = """
            val a = Clock.System.now().toEpochMilliseconds()
            val b = kotlin.time.Clock.System.now()
            val c = NSDate()
            val d = Clock.System.todayIn(zone)
            val e = (NSDate().timeIntervalSince1970 * 1000).toLong()
            val f = clock.nowInstant().toEpochMilliseconds()
            val g = NSDate.dateWithTimeIntervalSince1970(0.0)
        """.trimIndent()
        assertEquals(mapOf("System.currentTimeMillis" to 1, "system Clock" to 2, "Calendar or Date" to 2), uses(kmp))
    }

    private companion object {
        const val COMMON = "shared/src/commonMain/kotlin/ee/nano"
        const val ANDROID = "shared/src/androidMain/kotlin/ee/nano"
        const val IOS = "shared/src/iosMain/kotlin/ee/nano"
        const val DATE_UTILS = "$COMMON/util/DateUtils.kt"
        const val TIMESTAMP = "System.currentTimeMillis"
    }
}
