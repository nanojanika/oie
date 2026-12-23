package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val EffectivenessStrings = mapOf(
    "timeline.error" to mapOf(AppLanguage.ET to "Viga andmete laadimisel", AppLanguage.EN to "Error loading data"),
    "timeline.error.range_too_long" to mapOf(
        AppLanguage.ET to "Analüüsiperiood on liiga pikk. Vali ajavahemik, mis ei ületa ühte aastat.",
        AppLanguage.EN to "Analysis period is too long. Select a range that does not exceed one year."
    ),
    "analysis.device_records_only" to mapOf(
        AppLanguage.ET to "Teistes seadmetes lisatud kirjeid ei õnnestunud laadida – võrdluses ja ajajoonel on ainult selle seadme kirjed.",
        AppLanguage.EN to "Records added on other devices could not be loaded – the comparison and timeline use only the records on this device."
    ),
    "timeline.retry" to mapOf(AppLanguage.ET to "Proovi uuesti", AppLanguage.EN to "Try again"),
    "timeline.empty" to mapOf(AppLanguage.ET to "Andmed puuduvad valitud vahemikus", AppLanguage.EN to "No data for selected range"),
    "timeline.pollen.none" to mapOf(AppLanguage.ET to "Ei ole", AppLanguage.EN to "None"),
    "timeline.pollen.unknown" to mapOf(AppLanguage.ET to "Tundmatu liik", AppLanguage.EN to "Unknown type"),
    "timeline.symptoms.recorded" to mapOf(AppLanguage.ET to "Sümptomid märgitud", AppLanguage.EN to "Symptoms recorded"),
    "timeline.symptoms.none" to mapOf(AppLanguage.ET to "Sümptomeid pole", AppLanguage.EN to "No symptoms recorded"),
    "timeline.medication.day" to mapOf(AppLanguage.ET to "Ravimipäev", AppLanguage.EN to "Medication day"),
    "timeline.medication.none" to mapOf(AppLanguage.ET to "Ravimita päev", AppLanguage.EN to "Day without medication"),
    "timeline.medication.active_course" to mapOf(
        AppLanguage.ET to "Ravimikuur käib, sel päeval annust pole",
        AppLanguage.EN to "Medication course running, no dose this day"
    ),
    "timeline.marked_day" to mapOf(AppLanguage.ET to "Päevamärge", AppLanguage.EN to "Marked day"),
    "timeline.accessibility" to mapOf(
        AppLanguage.ET to "{date}: Õietolm: {pollen} ({severity}), {symptoms}, {markedDay}, {medication}",
        AppLanguage.EN to "{date}: Pollen: {pollen} ({severity}), {symptoms}, {markedDay}, {medication}"
    ),
    "timeline.pollen.unavailable" to mapOf(AppLanguage.ET to "andmeid ei õnnestunud laadida", AppLanguage.EN to "could not be loaded"),
    "timeline.pollen.unavailable_value" to mapOf(
        AppLanguage.ET to "teadmata (andmeid ei õnnestunud laadida)",
        AppLanguage.EN to "unknown (data could not be loaded)"
    ),
    "timeline.severity.unknown" to mapOf(AppLanguage.ET to "Teadmata", AppLanguage.EN to "Unknown"),
    "timeline.legend.unknown" to mapOf(
        AppLanguage.ET to "Teadmata: selle päeva õietolmuandmeid ei õnnestunud laadida, päev jääb ravimivõrdlusest välja.",
        AppLanguage.EN to "Unknown: pollen data for this day could not be loaded, so the day is left out of the medication comparison."
    ),
    "analysis.effectiveness.selected_city_unavailable" to mapOf(
        AppLanguage.ET to "Õietolmuandmeid ei õnnestunud laadida: %1\$s. Kirjeteta päevad on ajajoonel teadmata ja jäävad võrdlusest välja.",
        AppLanguage.EN to "Could not load pollen data for %1\$s. Days without records are unknown on the timeline and left out of the comparison."
    )
)
