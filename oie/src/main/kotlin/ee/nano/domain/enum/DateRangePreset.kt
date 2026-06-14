package ee.nano.domain.enum

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

import java.text.SimpleDateFormat
import java.util.*

enum class DateRangePreset(val labelEt: String, val labelEn: String, val days: Int) {
    DAYS_7("7 päeva",  "7 days",  7),
    DAYS_30("30 päeva", "30 days", 30),
    SEASON("Hooaeg",   "Season",  90);

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt

    fun toRange(): String {
        val fmt = SimpleDateFormat("dd.MM.yyyy", Locale.US)
        val end = Calendar.getInstance()
        val start = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -days) }
        return "${fmt.format(start.time)},${fmt.format(end.time)}"
    }
}
