package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutCommentsAndLiterals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoDeviceZoneDateSourceTest {

    private val forbidden = listOf(
        Regex("""\bZoneId\s*\.\s*systemDefault\b"""),
        Regex("""::\s*systemDefault\b"""),
        Regex("""\bTimeZone\s*(\.|::)\s*getDefault\b"""),
        Regex("""\bClock\s*\.\s*systemDefaultZone\b"""),
        Regex("""\bCalendar\s*\.\s*getInstance\b"""),
        Regex("""\bGregorianCalendar\b"""),
        Regex("""\bSimpleDateFormat\b"""),
        Regex("""\bDate\s*\("""),
        Regex("""\bandroid\s*\.\s*text\s*\.\s*format\s*\.\s*DateFormat\b"""),
        Regex("""\bformatDateTime\s*\("""),
        Regex("""\bDateFormat\s*\.\s*get\w*Instance\b"""),
        Regex("""\b(LocalDate|LocalDateTime|LocalTime|ZonedDateTime|OffsetDateTime|OffsetTime|YearMonth|Year|MonthDay)\s*\.\s*now\s*\(\s*\)"""),
        Regex("""\bTimeZone\s*(\.|::)\s*currentSystemDefault\b"""),
        Regex("""\bcurrentTimeZone\b"""),
        Regex("""\bNSTimeZone\s*\.\s*(systemTimeZone|localTimeZone|defaultTimeZone)\b"""),
        Regex("""\bNSCalendar\s*\.\s*(currentCalendar|autoupdatingCurrentCalendar)\b"""),
        Regex("""\bNSDateFormatter\s*\(""")
    )

    private fun violations(source: String): List<Int> {
        val code = kotlinWithoutCommentsAndLiterals(source, keepTemplateCode = true)
        return forbidden.flatMap { rule -> rule.findAll(code).map { match -> code.substring(0, match.range.first).count { it == '\n' } + 1 } }
            .distinct()
            .sorted()
    }

    @Test
    fun `no app source reads the device zone`() {
        val sources = productionSources(setOf("kt", "java"))
        val known = "shared/src/commonMain/kotlin/ee/nano/util/DateUtils.kt"
        assertTrue("The scan of the production source sets missed $known", known in sources.map { it.path })

        val offenders = sources.flatMap { file ->
            val text = file.readText()
            val lines = text.lines()
            violations(text).map { "${file.path}:$it: ${lines[it - 1].trim()}" }
        }

        assertTrue("Take app dates from DateUtils.APP_ZONE, not the device zone:\n${offenders.joinToString("\n")}", offenders.isEmpty())
    }

    @Test
    fun `the scan catches every device-zone form and ignores comments and literals`() {
        val source = """
            val a = ZoneId.systemDefault()
            val b = ZoneId::systemDefault
            val c = TimeZone.getDefault()
            val d = TimeZone::getDefault
            val e = Clock.systemDefaultZone()
            val f = Calendar.getInstance()
            val g = GregorianCalendar()
            val h = SimpleDateFormat("yyyy")
            val i = Date()
            val j = android.text.format.DateFormat.is24HourFormat(context)
            val k = DateUtils.formatDateTime(context, 0L, 0)
            val l = DateFormat.getDateTimeInstance()
            val m = LocalDate.now()
            val n = YearMonth . now ( )
            val o = MonthDay.now()
            val p = LocalDateTime
                .now()
            val q = "*/*"; val r = ZoneId.systemDefault()
            // val s = ZoneId.systemDefault()
            /* val t = LocalDate.now() */
            val u = "LocalDate.now() and SimpleDateFormat"
            val v = LocalDate.now(DateUtils.APP_ZONE)
            val w = Instant.now()
            val x = toDate()
            val y = isRealIsoDate("2026-05-10")
            val z = DateUtils.today(clock)
        """.trimIndent()

        assertEquals((1..16).toList() + 18, violations(source))

        val kmp = """
            val a = TimeZone.currentSystemDefault()
            val b = Clock.System.todayIn(kotlinx.datetime.TimeZone.currentSystemDefault())
            val c = NSTimeZone.systemTimeZone
            val d = NSTimeZone.localTimeZone
            val e = NSCalendar.currentCalendar
            val f = NSDateFormatter()
            val g = TimeZoneContext.System.currentTimeZone()
            val h = TimeZoneContext.System.get("Europe/Tallinn")
            val i = Clock.System.todayIn(DateUtils.APP_ZONE)
            // val j = TimeZone.currentSystemDefault()
            val k = "NSTimeZone.localTimeZone"
        """.trimIndent()
        assertEquals((1..7).toList(), violations(kmp))
    }
}
