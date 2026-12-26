package ee.nano.domain.enum

import ee.nano.util.AppLanguage

enum class DiarySubTab(val key: String, val labelEt: String, val labelEn: String) {
    SYMPTOM("symptom", "Päevamärge", "Marked day"),
    ALLERGY("allergy", "Sümptom",    "Symptom"),
    MEDICATION("medication", "Ravim", "Medication");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt

    companion object {
        val DEFAULT = SYMPTOM

        fun fromKey(key: String?): DiarySubTab = entries.find { it.key == key } ?: DEFAULT
    }
}
