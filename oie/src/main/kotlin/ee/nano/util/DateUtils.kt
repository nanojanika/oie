package ee.nano.util

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.OffsetDateTime
import java.time.Year
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

object DateUtils {

    internal val isoFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd")
    private val displayFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val shortDisplayFormatter = DateTimeFormatter.ofPattern("dd.MM")
    private val instantFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm")
    private val basisFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    val APP_ZONE: ZoneId = ZoneId.of("Europe/Tallinn")

    fun today(clock: IClock): String = LocalDate.ofInstant(clock.nowInstant(), APP_ZONE).format(isoFormatter)

    fun currentHour(clock: IClock): Int = clock.nowInstant().atZone(APP_ZONE).hour

    fun daysAgo(clock: IClock, days: Int): String =
        LocalDate.ofInstant(clock.nowInstant(), APP_ZONE).minusDays(days.toLong()).format(isoFormatter)

    fun daysAhead(clock: IClock, days: Int): String =
        LocalDate.ofInstant(clock.nowInstant(), APP_ZONE).plusDays(days.toLong()).format(isoFormatter)

    fun dayKey(date: String): String {
        if (date.length <= ISO_DATE_LENGTH) return date
        return try {
            OffsetDateTime.parse(date).atZoneSameInstant(APP_ZONE).toLocalDate().format(isoFormatter)
        } catch (_: DateTimeException) {
            date.take(ISO_DATE_LENGTH)
        }
    }

    fun nextDay(iso: String): String = addDays(iso, 1)

    fun addDays(iso: String, days: Int): String {
        val date = LocalDate.parse(iso.take(10), isoFormatter)
        return date.plusDays(days.toLong()).format(isoFormatter)
    }

    fun daysBetween(iso1: String, iso2: String): Int {
        val d1 = LocalDate.parse(iso1.take(10), isoFormatter)
        val d2 = LocalDate.parse(iso2.take(10), isoFormatter)
        return ChronoUnit.DAYS.between(d1, d2).toInt()
    }

    fun isoToApiFormat(iso: String): String = isoToDisplay(iso)

    fun isoToDisplay(iso: String): String {
        return try {
            LocalDate.parse(iso.take(10), isoFormatter).format(displayFormatter)
        } catch (_: DateTimeException) {
            iso
        }
    }

    fun formatIsoInstantToLocalDisplay(iso: String, lang: AppLanguage = AppLanguage.ET): String? {
        return try {
            val instant = Instant.parse(iso)
            val dateTime = instant.atZone(APP_ZONE)
            val locale = if (lang == AppLanguage.EN) Locale.ENGLISH else Locale.forLanguageTag("et-EE")
            dateTime.format(instantFormatter.withLocale(locale))
        } catch (_: DateTimeException) {
            null
        }
    }

    fun isAfter(iso1: String, iso2: String): Boolean = try {
        Instant.parse(iso1).isAfter(Instant.parse(iso2))
    } catch (_: DateTimeException) {
        false
    }

    fun parseIsoUtcInstantToBasis(iso: String): String? {
        return try {
            val instant = Instant.parse(iso)
            instant.atZone(APP_ZONE).format(basisFormatter)
        } catch (_: DateTimeException) {
            null
        }
    }

    fun displayToIso(display: String): String? {
        return try {
            LocalDate.parse(display, displayFormatter).format(isoFormatter)
        } catch (_: DateTimeException) {
            null
        }
    }

    fun apiToIso(ddMmYyyy: String): String = displayToIso(ddMmYyyy) ?: ddMmYyyy

    val ESTONIAN_MONTHS_FULL = listOf(
        "jaanuar", "veebruar", "märts", "aprill", "mai", "juuni",
        "juuli", "august", "september", "oktoober", "november", "detsember"
    )

    val ENGLISH_MONTHS_FULL = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    val ESTONIAN_MONTHS_SHORT = listOf(
        "jaan", "veeb", "mär", "apr", "mai", "juun",
        "juul", "aug", "sept", "okt", "nov", "dets"
    )

    val ENGLISH_MONTHS_SHORT = listOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    fun formatFullDate(iso: String, lang: AppLanguage = AppLanguage.ET): String {
        val date = if (hasPlainIsoDateShape(iso)) plainIsoDate(iso) else formatterIsoDate(iso)
        return date?.let { fullDateText(it, lang) } ?: iso
    }

    private const val ISO_DATE_LENGTH = 10
    private const val ISO_YEAR_END = 4
    private const val ISO_MONTH_END = 7
    private const val DECIMAL_BASE = 10
    private const val LAST_MONTH = 12
    private const val LAST_DAY_OF_ANY_MONTH = 31

    private fun hasPlainIsoDateShape(iso: String): Boolean =
        iso.length >= ISO_DATE_LENGTH && (0 until ISO_DATE_LENGTH).all { i ->
            if (i == ISO_YEAR_END || i == ISO_MONTH_END) iso[i] == '-' else iso[i] in '0'..'9'
        }

    private fun plainIsoDate(iso: String): LocalDate? {
        val year = digitsValue(iso, 0, ISO_YEAR_END)
        val month = digitsValue(iso, ISO_YEAR_END + 1, ISO_MONTH_END)
        val day = digitsValue(iso, ISO_MONTH_END + 1, ISO_DATE_LENGTH)
        return if (month in 1..LAST_MONTH && day in 1..LAST_DAY_OF_ANY_MONTH) {
            LocalDate.of(year, month, minOf(day, Month.of(month).length(Year.isLeap(year.toLong()))))
        } else {
            null
        }
    }

    private fun digitsValue(text: String, from: Int, until: Int): Int =
        (from until until).fold(0) { value, i -> value * DECIMAL_BASE + (text[i] - '0') }

    private fun formatterIsoDate(iso: String): LocalDate? = try {
        LocalDate.parse(iso.take(ISO_DATE_LENGTH), isoFormatter)
    } catch (_: DateTimeException) {
        null
    }

    private fun fullDateText(date: LocalDate, lang: AppLanguage): String {
        val months = if (lang == AppLanguage.EN) ENGLISH_MONTHS_FULL else ESTONIAN_MONTHS_FULL
        val day = if (lang == AppLanguage.EN) "${date.dayOfMonth}" else "${date.dayOfMonth}."
        return "$day ${months.getOrElse(date.monthValue - 1) { date.month.name }} ${date.year}"
    }

    fun formatDisplayDate(iso: String, lang: AppLanguage = AppLanguage.ET): String = isoToDisplay(iso)

    fun formatMonthLabel(year: Int, month: Int, lang: AppLanguage = AppLanguage.ET): String {
        val months = if (lang == AppLanguage.EN) ENGLISH_MONTHS_FULL else ESTONIAN_MONTHS_FULL
        return "${months.getOrElse(month - 1) { month.toString() }} $year"
    }

    fun isoToShortDisplay(iso: String): String {
        return try {
            LocalDate.parse(iso.take(10), isoFormatter).format(shortDisplayFormatter)
        } catch (_: DateTimeException) {
            iso
        }
    }

    fun isoToUtcMillis(iso: String): Long? {
        return try {
            LocalDate.parse(iso.take(10), isoFormatter)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        } catch (_: DateTimeException) {
            null
        }
    }

    fun utcMillisToIso(millis: Long): String {
        return try {
            Instant.ofEpochMilli(millis)
                .atZone(ZoneOffset.UTC)
                .toLocalDate()
                .format(isoFormatter)
        } catch (_: DateTimeException) {
            ""
        }
    }

    fun generateDateSequence(start: String, end: String): Sequence<String> = sequence {
        if (start.isEmpty() || end.isEmpty() || start > end) return@sequence
        try {
            var current = LocalDate.parse(start.take(10), isoFormatter)
            val last = LocalDate.parse(end.take(10), isoFormatter)
            while (!current.isAfter(last)) {
                yield(current.format(isoFormatter))
                current = current.plusDays(1)
            }
        } catch (_: DateTimeException) {
        }
    }
}
