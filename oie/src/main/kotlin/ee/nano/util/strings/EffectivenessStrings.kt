package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val EffectivenessStrings = mapOf(
    "timeline.error" to mapOf(AppLanguage.ET to "Viga andmete laadimisel", AppLanguage.EN to "Error loading data"),
    "timeline.error.range_too_long" to mapOf(
        AppLanguage.ET to "Analüüsiperiood on liiga pikk. Vali ajavahemik, mis ei ületa ühte aastat.",
        AppLanguage.EN to "Analysis period is too long. Select a range that does not exceed one year."
    ),
    "timeline.retry" to mapOf(AppLanguage.ET to "Proovi uuesti", AppLanguage.EN to "Try again"),
    "timeline.empty" to mapOf(AppLanguage.ET to "Andmed puuduvad valitud vahemikus", AppLanguage.EN to "No data for selected range"),
    "timeline.oie.none" to mapOf(AppLanguage.ET to "Ei ole", AppLanguage.EN to "None"),
    "timeline.oie.unknown" to mapOf(AppLanguage.ET to "Tundmatu liik", AppLanguage.EN to "Unknown type"),
    "timeline.symptoms.recorded" to mapOf(AppLanguage.ET to "Sümptomid märgitud", AppLanguage.EN to "Symptoms recorded"),
    "timeline.symptoms.none" to mapOf(AppLanguage.ET to "Sümptomeid pole", AppLanguage.EN to "No symptoms recorded"),
    "timeline.medication.taken" to mapOf(AppLanguage.ET to "Ravim võetud", AppLanguage.EN to "Medication taken"),
    "timeline.medication.not_taken" to mapOf(AppLanguage.ET to "Ravimit pole võetud", AppLanguage.EN to "Medication not taken"),
    "timeline.medication.active_course" to mapOf(AppLanguage.ET to "Ravimiperiood on aktiivne", AppLanguage.EN to "Medication course is active"),
    "timeline.marked_day" to mapOf(AppLanguage.ET to "Päevamärge", AppLanguage.EN to "Marked day"),
    "timeline.accessibility" to mapOf(
        AppLanguage.ET to "{date}: Õietolm: {oie} ({severity}), {symptoms}, {markedDay}, {medication}",
        AppLanguage.EN to "{date}: Pollen: {oie} ({severity}), {symptoms}, {markedDay}, {medication}"
    )
)
