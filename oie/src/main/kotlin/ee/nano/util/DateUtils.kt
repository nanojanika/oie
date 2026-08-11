package ee.nano.util

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DateUtils {

    fun today(): String {
        val c = Calendar.getInstance()
        return "%04d-%02d-%02d".format(
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun daysAgo(days: Int): String {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_YEAR, -days)
        return "%04d-%02d-%02d".format(
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun daysAhead(days: Int): String {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_YEAR, days)
        return "%04d-%02d-%02d".format(
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun nextDay(iso: String): String {
        return addDays(iso, 1)
    }

    fun addDays(iso: String, days: Int): String {
        val dateOnly = iso.take(10)
        val parts = dateOnly.split("-")
        if (parts.size != 3) return iso
        val cal = Calendar.getInstance()
        cal.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt(), 0, 0, 0)
        cal.add(Calendar.DAY_OF_MONTH, days)
        return "%04d-%02d-%02d".format(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun daysBetween(iso1: String, iso2: String): Int {
        val d1 = iso1.take(10).split("-")
        val d2 = iso2.take(10).split("-")
        if (d1.size != 3 || d2.size != 3) return 0
        
        val c1 = Calendar.getInstance().apply {
            set(d1[0].toInt(), d1[1].toInt() - 1, d1[2].toInt(), 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val c2 = Calendar.getInstance().apply {
            set(d2[0].toInt(), d2[1].toInt() - 1, d2[2].toInt(), 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        
        val msDiff = c2.timeInMillis - c1.timeInMillis
        return (msDiff / (24 * 60 * 60 * 1000L)).toInt()
    }

    fun isoToApiFormat(iso: String): String {
        val parts = iso.split("-")
        return if (parts.size == 3) "${parts[2]}.${parts[1]}.${parts[0]}" else iso
    }

    fun isoToDisplay(iso: String): String {
        val parts = iso.split("-")
        return if (parts.size == 3) "${parts[2]}.${parts[1]}.${parts[0]}" else iso
    }

    fun parseIsoUtcInstant(iso: String): Date? {
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        return patterns.firstNotNullOfOrNull { pattern ->
            val format = SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val position = ParsePosition(0)
            val parsed = format.parse(iso, position)
            parsed?.takeIf { position.index == iso.length }
        }
    }

    fun formatIsoInstantToLocalDisplay(iso: String, lang: AppLanguage = AppLanguage.ET): String? {
        val date = parseIsoUtcInstant(iso) ?: return null
        val locale = if (lang == AppLanguage.EN) Locale.ENGLISH else Locale("et", "EE")
        return SimpleDateFormat("dd.MM.yyyy, HH:mm", locale).format(date)
    }

    fun displayToIso(display: String): String? {
        val parts = display.split(".")
        if (parts.size != 3) return null
        val day   = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val year  = parts[2].toIntOrNull() ?: return null
        if (day   < 1 || day   > 31)   return null
        if (month < 1 || month > 12)   return null
        if (year  < 2000 || year > 2100) return null
        return "%04d-%02d-%02d".format(year, month, day)
    }

    fun apiToIso(ddMmYyyy: String): String {
        val parts = ddMmYyyy.split(".")
        return if (parts.size == 3) "${parts[2]}-${parts[1]}-${parts[0]}" else ddMmYyyy
    }

    private val estonianMonths = listOf(
        "jaanuar", "veebruar", "märts", "aprill", "mai", "juuni",
        "juuli", "august", "september", "oktoober", "november", "detsember"
    )

    private val englishMonths = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    fun formatFullDate(iso: String, lang: AppLanguage = AppLanguage.ET): String {
        if (iso.length < 10) return iso
        val datePart = iso.substring(0, 10)
        val parts = datePart.split("-")
        if (parts.size != 3) return iso
        val year  = parts[0].toIntOrNull() ?: return iso
        val month = parts[1].toIntOrNull() ?: return iso
        val day   = parts[2].toIntOrNull() ?: return iso
        if (month !in 1..12) return iso
        val months = if (lang == AppLanguage.EN) englishMonths else estonianMonths
        val monthName = months.getOrElse(month - 1) { month.toString() }
        return "$day. $monthName $year"
    }

    fun formatDisplayDate(iso: String, lang: AppLanguage = AppLanguage.ET): String {
        if (iso.length < 10) return iso
        val p = iso.split("-")
        if (p.size < 3) return iso
        return "${p[2]}.${p[1]}.${p[0]}"
    }

    fun formatMonthLabel(year: Int, month: Int, lang: AppLanguage = AppLanguage.ET): String {
        val months = if (lang == AppLanguage.EN) englishMonths else estonianMonths
        return "${months.getOrElse(month - 1) { month.toString() }} $year"
    }

    fun isoToShortDisplay(iso: String): String {
        val parts = iso.split("-")
        return if (parts.size == 3) "${parts[2]}.${parts[1]}" else iso
    }

    fun isoToUtcMillis(iso: String): Long? {
        val parts = iso.split("-")
        if (parts.size != 3) return null
        val year  = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val day   = parts[2].toIntOrNull() ?: return null
        return Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            set(year, month - 1, day, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun utcMillisToIso(millis: Long): String {
        val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        cal.timeInMillis = millis
        return "%04d-%02d-%02d".format(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun generateDateSequence(start: String, end: String): Sequence<String> = sequence {
        if (start.isEmpty() || end.isEmpty() || start > end) return@sequence
        val cal = Calendar.getInstance()
        val parts = start.split("-")
        if (parts.size != 3) return@sequence
        cal.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt(), 0, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        while (true) {
            val iso = "%04d-%02d-%02d".format(
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH)
            )
            if (iso > end) break
            yield(iso)
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
    }
}
