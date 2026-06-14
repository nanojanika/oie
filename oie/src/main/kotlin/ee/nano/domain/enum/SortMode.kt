package ee.nano.domain.enum

import ee.nano.util.AppLanguage

enum class SortMode(val labelEt: String, val labelEn: String) {
    BY_VALUE("Väärtus", "Value"),
    BY_NAME("Nimi",     "Name"),
    BY_TREND("Trend",   "Trend");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}
