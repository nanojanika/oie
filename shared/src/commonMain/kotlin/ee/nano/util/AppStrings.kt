package ee.nano.util

import androidx.compose.runtime.staticCompositionLocalOf
import ee.nano.util.strings.AnalysisStrings
import ee.nano.util.strings.CommonStrings
import ee.nano.util.strings.DiaryStrings
import ee.nano.util.strings.EffectivenessStrings
import ee.nano.util.strings.ForecastStrings
import ee.nano.util.strings.MedicationNameCorrections
import ee.nano.util.strings.MedicationNameTranslations
import ee.nano.util.strings.MedicationStrings
import ee.nano.util.strings.NavStrings
import ee.nano.util.strings.NotificationStrings
import ee.nano.util.strings.OverlapFilterStrings
import ee.nano.util.strings.PollenStrings
import ee.nano.util.strings.SettingsStrings
import ee.nano.util.strings.SymptomNameTranslations

enum class AppLanguage { ET, EN }

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ET }

object AppStrings {

    fun get(key: String, lang: AppLanguage): String {
        val map = strings[key] ?: return key
        return map[lang] ?: map[AppLanguage.ET] ?: key
    }

    fun getPlural(key: String, count: Int, lang: AppLanguage): String {
        val pluralKey = "$key.plural"
        return if (count != 1 && strings.containsKey(pluralKey)) get(pluralKey, lang) else get(key, lang)
    }

    private val strings: Map<String, Map<AppLanguage, String>> =
        NavStrings +
            ForecastStrings +
            PollenStrings +
            DiaryStrings +
            MedicationStrings +
            AnalysisStrings +
            SettingsStrings +
            CommonStrings +
            NotificationStrings +
            EffectivenessStrings +
            OverlapFilterStrings

    fun weekdays(lang: AppLanguage): List<String> =
        if (lang == AppLanguage.EN) listOf("M", "T", "W", "T", "F", "S", "S")
        else                        listOf("E", "T", "K", "N", "R", "L", "P")

    fun translateSymptomName(estonianName: String, lang: AppLanguage): String {
        if (lang == AppLanguage.ET) return estonianName
        if (estonianName == "Märgitud sümptom") {
            return get("analysis.effectiveness.unknown_recorded_symptom", lang)
        }
        if (estonianName == "Päevamärge" || estonianName == "Enesetunne" || estonianName == "Well-being") {
            return get("pollen.marked_day_default", lang)
        }
        return SymptomNameTranslations[estonianName] ?: estonianName
    }

    fun translateMedicationName(name: String, lang: AppLanguage, isCustom: Boolean = false): String {
        if (isCustom) return name
        val correctedName = MedicationNameCorrections[name] ?: name
        if (lang == AppLanguage.ET) return correctedName
        return MedicationNameTranslations[correctedName] ?: correctedName
    }
}
