package ee.nano.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

object DateUtils {

    private val isoFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val displayFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val shortDisplayFormatter = DateTimeFormatter.ofPattern("dd.MM")
    private val instantFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm")
    private val basisFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    private val estoniaZone = ZoneId.of("Europe/Tallinn")

    fun today(): String = LocalDate.now(estoniaZone).format(isoFormatter)

    fun today(clock: IClock): String = LocalDate.ofInstant(clock.nowInstant(), estoniaZone).format(isoFormatter)

    fun daysAgo(days: Int): String = LocalDate.now(estoniaZone).minusDays(days.toLong()).format(isoFormatter)

    fun daysAhead(days: Int): String = LocalDate.now(estoniaZone).plusDays(days.toLong()).format(isoFormatter)

    fun nextDay(iso: String): String = addDays(iso, 1)

    fun addDays(iso: String, days: Int): String {
        val date = LocalDate.parse(iso.take(10), isoFormatter)
        return date.plusDays(days.toLong()).format(isoFormatter)
    }

    fun addHoursToInstant(isoInstant: String, hours: Int): String = try {
        Instant.parse(isoInstant).plus(hours.toLong(), ChronoUnit.HOURS).toString()
    } catch (_: Exception) {
        isoInstant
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
        } catch (_: Exception) {
            iso
        }
    }

    fun formatIsoInstantToLocalDisplay(iso: String, lang: AppLanguage = AppLanguage.ET): String? {
        return try {
            val instant = Instant.parse(iso)
            val dateTime = instant.atZone(estoniaZone)
            val locale = if (lang == AppLanguage.EN) Locale.ENGLISH else Locale("et", "EE")
            dateTime.format(instantFormatter.withLocale(locale))
        } catch (_: Exception) {
            null
        }
    }

    fun nowIsoInstant(): String = Instant.now().toString()

    fun isAfter(iso1: String, iso2: String): Boolean = try {
        Instant.parse(iso1).isAfter(Instant.parse(iso2))
    } catch (_: Exception) {
        false
    }

    fun parseIsoUtcInstantToBasis(iso: String): String? {
        return try {
            val instant = Instant.parse(iso)
            instant.atZone(ZoneId.systemDefault()).format(basisFormatter)
        } catch (_: Exception) {
            null
        }
    }

    fun parseIsoUtcInstant(iso: String): Date? {
        return try {
            Date.from(Instant.parse(iso))
        } catch (_: Exception) {
            null
        }
    }

    fun displayToIso(display: String): String? {
        return try {
            LocalDate.parse(display, displayFormatter).format(isoFormatter)
        } catch (_: Exception) {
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
        return try {
            val date = LocalDate.parse(iso.take(10), isoFormatter)
            val months = if (lang == AppLanguage.EN) ENGLISH_MONTHS_FULL else ESTONIAN_MONTHS_FULL
            val monthName = months.getOrElse(date.monthValue - 1) { date.month.name }
            "${date.dayOfMonth}. $monthName ${date.year}"
        } catch (_: Exception) {
            iso
        }
    }

    fun formatDisplayDate(iso: String, lang: AppLanguage = AppLanguage.ET): String = isoToDisplay(iso)

    fun formatMonthLabel(year: Int, month: Int, lang: AppLanguage = AppLanguage.ET): String {
        val months = if (lang == AppLanguage.EN) ENGLISH_MONTHS_FULL else ESTONIAN_MONTHS_FULL
        return "${months.getOrElse(month - 1) { month.toString() }} $year"
    }

    fun isoToShortDisplay(iso: String): String {
        return try {
            LocalDate.parse(iso.take(10), isoFormatter).format(shortDisplayFormatter)
        } catch (_: Exception) {
            iso
        }
    }

    fun isoToUtcMillis(iso: String): Long? {
        return try {
            LocalDate.parse(iso.take(10), isoFormatter)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }

    fun utcMillisToIso(millis: Long): String {
        return try {
            if (millis !in -31557014167219200L..31556889864403199L) return ""
            Instant.ofEpochMilli(millis)
                .atZone(ZoneOffset.UTC)
                .toLocalDate()
                .format(isoFormatter)
        } catch (_: Exception) {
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
        } catch (_: Exception) {}
    }
}
