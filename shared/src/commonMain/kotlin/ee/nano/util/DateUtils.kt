package ee.nano.util

import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET
import kotlinx.datetime.DateTimeArithmeticException
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.daysUntil
import kotlinx.datetime.format.DateTimeComponents
import kotlinx.datetime.format.DateTimeFormat
import kotlinx.datetime.format.alternativeParsing
import kotlinx.datetime.format.char
import kotlinx.datetime.format.optional
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs

object DateUtils {

    internal val isoFormatter: DateTimeFormat<LocalDate> = LocalDate.Formats.ISO
    private fun displayText(date: LocalDate): String = "${twoDigits(date.day)}.${twoDigits(date.month.number)}.${yearOfEraText(date.year)}"
    private val shortDisplayFormatter: DateTimeFormat<LocalDate> = LocalDate.Format {
        day()
        char('.')
        monthNumber()
    }
    private fun basisText(dateTime: LocalDateTime): String =
        "${yearOfEraText(dateTime.year)}-${twoDigits(dateTime.month.number)}-${twoDigits(dateTime.day)} " +
            "${twoDigits(dateTime.hour)}:${twoDigits(dateTime.minute)}:${twoDigits(dateTime.second)}"

    private fun twoDigits(value: Int): String = value.toString().padStart(2, '0')

    private fun yearOfEraText(year: Int): String {
        val yearOfEra = if (year > 0) year else 1 - year
        val digits = yearOfEra.toString().padStart(4, '0')
        return if (yearOfEra > 9999) "+$digits" else digits
    }

    internal val ISO_OFFSET_DATE_TIME_LENIENT: DateTimeFormat<DateTimeComponents> = DateTimeComponents.Format {
        date(LocalDate.Formats.ISO)
        alternativeParsing({ char('t') }) { char('T') }
        hour()
        char(':')
        minute()
        optional {
            char(':')
            second()
            optional {
                char('.')
                secondFraction(1, 9)
            }
        }
        alternativeParsing({ offsetHours() }) { offset(UtcOffset.Formats.ISO) }
    }

    val APP_ZONE: TimeZone = TimeZoneContext.System.get("Europe/Tallinn")

    fun today(clock: IClock): String =
        isoFormatter.format(clock.nowInstant().toLocalDateTime(APP_ZONE).date)

    fun daysAgo(clock: IClock, days: Int): String =
        isoFormatter.format(clock.nowInstant().toLocalDateTime(APP_ZONE).date.minus(days, DateTimeUnit.DAY))

    fun dayKey(date: String): String {
        if (date.length <= ISO_DATE_LENGTH) return date
        return try {
            val instant = ISO_OFFSET_DATE_TIME_LENIENT.parse(date).toInstantUsingOffset()
            isoFormatter.format(instant.toLocalDateTime(APP_ZONE).date)
        } catch (_: IllegalArgumentException) {
            date.take(ISO_DATE_LENGTH)
        } catch (_: DateTimeArithmeticException) {
            date.take(ISO_DATE_LENGTH)
        }
    }

    fun nextDay(iso: String): String = addDays(iso, 1)

    fun addDays(iso: String, days: Int): String {
        val date = lenientIsoDateOrThrow(iso.take(10))
        return isoFormatter.format(date.plus(days, DateTimeUnit.DAY))
    }

    fun daysBetween(iso1: String, iso2: String): Int {
        val d1 = LocalDate.parse(iso1.take(10), isoFormatter)
        val d2 = LocalDate.parse(iso2.take(10), isoFormatter)
        return d1.daysUntil(d2)
    }

    fun isoToApiFormat(iso: String): String = isoToDisplay(iso)

    fun isoToDisplay(iso: String): String {
        return lenientIsoDate(iso.take(10))?.let { displayText(it) } ?: iso
    }

    fun parseIsoUtcInstantToBasis(iso: String): String? {
        return try {
            val instant = DateTimeComponents.Formats.ISO_DATE_TIME_OFFSET.parse(iso).toInstantUsingOffset()
            basisText(instant.toLocalDateTime(APP_ZONE))
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: DateTimeArithmeticException) {
            null
        }
    }

    fun displayToIso(display: String): String? {
        return lenientDisplayDate(display)?.let { isoFormatter.format(it) }
    }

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

    fun formatFullDate(iso: String, lang: AppLanguage = ET): String {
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
            LocalDate(year, month, minOf(day, lengthOfMonth(month, isLeapYear(year))))
        } else {
            null
        }
    }

    private fun digitsValue(text: String, from: Int, until: Int): Int =
        (from until until).fold(0) { value, i -> value * DECIMAL_BASE + (text[i] - '0') }

    private fun formatterIsoDate(iso: String): LocalDate? = lenientIsoDate(iso.take(ISO_DATE_LENGTH))

    private fun fullDateText(date: LocalDate, lang: AppLanguage): String {
        val months = if (lang == EN) ENGLISH_MONTHS_FULL else ESTONIAN_MONTHS_FULL
        val day = if (lang == EN) "${date.day}" else "${date.day}."
        return "$day ${months.getOrElse(date.month.number - 1) { date.month.name }} ${date.year}"
    }

    fun formatMonthLabel(year: Int, month: Int, lang: AppLanguage = ET): String {
        val months = if (lang == EN) ENGLISH_MONTHS_FULL else ESTONIAN_MONTHS_FULL
        return "${capitalizedMonthName(months.getOrElse(month - 1) { month.toString() })} $year"
    }

    fun capitalizedMonthName(name: String): String = name.replaceFirstChar { it.uppercaseChar() }

    fun shortMonthLabels(lang: AppLanguage = ET): List<String> =
        (if (lang == EN) ENGLISH_MONTHS_SHORT else ESTONIAN_MONTHS_SHORT).map(::capitalizedMonthName)

    fun isoToShortDisplay(iso: String): String {
        return lenientIsoDate(iso.take(10))?.let { shortDisplayFormatter.format(it) } ?: iso
    }

    fun isoToUtcMillis(iso: String): Long? {
        val date = lenientIsoDate(iso.take(10)) ?: return null
        return daysFromCivil(date.year, date.month.number, date.day) * MILLIS_PER_DAY
    }

    fun utcMillisToIso(millis: Long): String {
        val (year, month, day) = civilFromDays(millis.floorDiv(MILLIS_PER_DAY))
        return isoDateText(year, month, day)
    }

    fun generateDateSequence(start: String, end: String): Sequence<String> = sequence {
        if (start.isEmpty() || end.isEmpty() || start > end) return@sequence
        var current = lenientIsoDate(start.take(10)) ?: return@sequence
        val last = lenientIsoDate(end.take(10)) ?: return@sequence
        while (current <= last) {
            yield(isoFormatter.format(current))
            current = current.plus(1, DateTimeUnit.DAY)
        }
    }

    private const val MILLIS_PER_DAY = 86_400_000L
    private const val FEBRUARY = 2
    private const val FEBRUARY_DAYS = 28
    private const val FEBRUARY_LEAP_DAYS = 29
    private const val APRIL = 4
    private const val JUNE = 6
    private const val SEPTEMBER = 9
    private const val NOVEMBER = 11
    private const val SHORT_MONTH_DAYS = 30
    private const val DISPLAY_DAY_END = 2
    private const val DISPLAY_MONTH_END = 5
    private const val DISPLAY_YEAR_START = 6
    private const val MIN_YEAR_DIGITS = 4
    private const val MAX_YEAR_DIGITS = 19
    private const val MAX_YEAR_OF_ERA_DIGITS = 9
    private const val FIRST_FIVE_DIGIT_YEAR = 10_000L

    private fun lenientIsoDate(text: String): LocalDate? =
        if (text.length == ISO_DATE_LENGTH && hasPlainIsoDateShape(text)) plainIsoDate(text) else null

    private fun lenientIsoDateOrThrow(text: String): LocalDate = lenientIsoDate(text) ?: LocalDate.parse(text, isoFormatter)

    private fun lenientDisplayDate(display: String): LocalDate? {
        if (display.length <= DISPLAY_YEAR_START || display[DISPLAY_DAY_END] != '.' || display[DISPLAY_MONTH_END] != '.') return null
        val day = digitsValueOrNull(display, 0, DISPLAY_DAY_END) ?: return null
        val month = digitsValueOrNull(display, DISPLAY_DAY_END + 1, DISPLAY_MONTH_END) ?: return null
        val year = yearOfEraValue(display.substring(DISPLAY_YEAR_START)) ?: return null
        return if (month in 1..LAST_MONTH && day in 1..LAST_DAY_OF_ANY_MONTH) {
            LocalDate(year, month, minOf(day, lengthOfMonth(month, isLeapYear(year))))
        } else {
            null
        }
    }

    private fun digitsValueOrNull(text: String, from: Int, until: Int): Int? =
        if ((from until until).all { text[it] in '0'..'9' }) digitsValue(text, from, until) else null

    private fun yearOfEraValue(text: String): Int? {
        val positive = text.startsWith('+')
        val digits = if (positive) text.substring(1) else text
        if (digits.length !in MIN_YEAR_DIGITS..MAX_YEAR_DIGITS || !digits.all { it in '0'..'9' }) return null
        if (positive != (digits.length > MIN_YEAR_DIGITS)) return null
        val significant = digits.trimStart('0')
        if (significant.length > MAX_YEAR_OF_ERA_DIGITS) return null
        return digitsValue(significant, 0, significant.length).takeIf { it >= 1 }
    }

    private fun isLeapYear(year: Int): Boolean = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

    private fun lengthOfMonth(month: Int, leapYear: Boolean): Int = when (month) {
        FEBRUARY -> if (leapYear) FEBRUARY_LEAP_DAYS else FEBRUARY_DAYS
        APRIL, JUNE, SEPTEMBER, NOVEMBER -> SHORT_MONTH_DAYS
        else -> LAST_DAY_OF_ANY_MONTH
    }

    @Suppress("MagicNumber")
    private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
        val shifted = (if (month <= FEBRUARY) year - 1 else year).toLong()
        val era = (if (shifted >= 0) shifted else shifted - 399) / 400
        val yearOfEra = shifted - era * 400
        val dayOfYear = (153 * (if (month > FEBRUARY) month - 3 else month + 9) + 2) / 5 + day - 1
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era * 146097 + dayOfEra - 719468
    }

    @Suppress("MagicNumber")
    private fun civilFromDays(epochDay: Long): Triple<Long, Int, Int> {
        val shifted = epochDay + 719468
        val era = (if (shifted >= 0) shifted else shifted - 146096) / 146097
        val dayOfEra = shifted - era * 146097
        val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36524 - dayOfEra / 146096) / 365
        val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
        val monthFromMarch = (5 * dayOfYear + 2) / 153
        val day = dayOfYear - (153 * monthFromMarch + 2) / 5 + 1
        val month = if (monthFromMarch < 10) monthFromMarch + 3 else monthFromMarch - 9
        return Triple(yearOfEra + era * 400 + (if (month <= FEBRUARY) 1 else 0), month.toInt(), day.toInt())
    }

    private fun isoDateText(year: Long, month: Int, day: Int): String {
        val digits = abs(year).toString().padStart(ISO_YEAR_END, '0')
        val yearText = when {
            year < 0 -> "-$digits"
            year >= FIRST_FIVE_DIGIT_YEAR -> "+$digits"
            else -> digits
        }
        return "$yearText-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
    }
}
