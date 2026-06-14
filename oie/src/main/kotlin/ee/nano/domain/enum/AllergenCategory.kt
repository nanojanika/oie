package ee.nano.domain.enum

import ee.nano.util.AppLanguage

enum class AllergenCategory(val labelEt: String, val labelEn: String) {
    FOOD("Toit",         "Food"),
    ANIMAL("Loom",       "Animal"),
    CHEMICAL("Kemikaal", "Chemical"),
    DUST("Tolm",         "Dust"),
    MOLD("Hallitus",     "Mold"),
    OTHER("Muu",         "Other");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}
