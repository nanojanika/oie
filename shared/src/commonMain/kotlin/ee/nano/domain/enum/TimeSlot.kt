package ee.nano.domain.enum

import ee.nano.util.AppLanguage

enum class TimeSlot(val labelEt: String, val labelEn: String) {
    FULL_DAY("Kogu päev", "Full day"),
    MORNING("Hommik",     "Morning"),
    DAY("Päev",           "Day"),
    EVENING("Õhtu",       "Evening"),
    NIGHT("Öö",           "Night"),
    HOURLY("Tund",        "Hour");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}
