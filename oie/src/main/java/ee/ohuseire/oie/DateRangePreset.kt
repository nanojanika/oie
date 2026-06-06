package ee.ohuseire.oie

import java.text.SimpleDateFormat
import java.util.*

enum class DateRangePreset(val labelEt: String, val days: Int) {
    DAYS_7("7 päeva", 7),
    DAYS_30("30 päeva", 30),
    SEASON("Hooaeg", 90);

    fun toRange(): String {
        val fmt = SimpleDateFormat("dd.MM.yyyy", Locale.US)
        val end = Calendar.getInstance()
        val start = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -days) }
        return "${fmt.format(start.time)},${fmt.format(end.time)}"
    }
}
