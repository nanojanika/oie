package ee.nano.util

import java.util.Calendar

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

    fun isoToApiFormat(iso: String): String {
        val parts = iso.split("-")
        return if (parts.size == 3) "${parts[2]}.${parts[1]}.${parts[0]}" else iso
    }

    fun isoToDisplay(iso: String): String {
        val parts = iso.split("-")
        return if (parts.size == 3) "${parts[2]}.${parts[1]}.${parts[0]}" else iso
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

    fun formatDisplayDate(iso: String, lang: AppLanguage = AppLanguage.ET): String {
        if (iso.length < 10) return iso
        val p = iso.split("-")
        if (p.size < 3) return iso
        val months = if (lang == AppLanguage.EN) englishMonths else estonianMonths
        val monthName = months.getOrElse(p[1].toIntOrNull()?.minus(1) ?: -1) { p[1] }
        return "${p[2].trimStart('0')}. $monthName ${p[0]}"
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
