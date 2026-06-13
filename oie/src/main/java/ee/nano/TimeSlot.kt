package ee.nano

enum class TimeSlot(val labelEt: String, val labelEn: String) {
    FULL_DAY("Kogu päev", "Full day"),
    MORNING("Hommik",     "Morning"),
    DAY("Päev",           "Day"),
    EVENING("Õhtu",       "Evening"),
    NIGHT("Öö",           "Night"),
    HOURLY("Tund",        "Hour");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}

enum class AllergenCategory(val labelEt: String, val labelEn: String) {
    FOOD("Toit",         "Food"),
    ANIMAL("Loom",       "Animal"),
    CHEMICAL("Kemikaal", "Chemical"),
    DUST("Tolm",         "Dust"),
    MOLD("Hallitus",     "Mold"),
    OTHER("Muu",         "Other");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}
