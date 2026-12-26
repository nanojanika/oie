package ee.nano.util.strings

import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET

internal val EffectivenessStrings = mapOf(
    "timeline.error" to mapOf(ET to "Viga andmete laadimisel", EN to "Error loading data"),
    "timeline.error.range_too_long" to mapOf(
        ET to "Analüüsiperiood on liiga pikk. Vali ajavahemik, mis ei ületa ühte aastat.",
        EN to "Analysis period is too long. Select a range that does not exceed one year."
    ),
    "analysis.device_records_only" to mapOf(
        ET to "Teistes seadmetes lisatud kirjeid ei õnnestunud laadida – võrdluses ja ajajoonel on ainult selle seadme kirjed.",
        EN to "Records added on other devices could not be loaded – the comparison and timeline use only the records on this device."
    ),
    "timeline.retry" to mapOf(ET to "Proovi uuesti", EN to "Try again"),
    "timeline.empty" to mapOf(ET to "Andmed puuduvad valitud vahemikus", EN to "No data for selected range"),
    "timeline.pollen.none" to mapOf(ET to "Ei ole", EN to "None"),
    "timeline.pollen.unknown" to mapOf(ET to "Tundmatu liik", EN to "Unknown type"),
    "timeline.symptoms.recorded" to mapOf(ET to "Sümptomid märgitud", EN to "Symptoms recorded"),
    "timeline.symptoms.none" to mapOf(ET to "Sümptomeid pole", EN to "No symptoms recorded"),
    "timeline.medication.day" to mapOf(ET to "Ravimipäev", EN to "Medication day"),
    "timeline.medication.none" to mapOf(ET to "Ravimita päev", EN to "Day without medication"),
    "timeline.medication.active_course" to mapOf(
        ET to "Ravimikuur käib, sel päeval annust pole",
        EN to "Medication course running, no dose this day"
    ),
    "timeline.marked_day" to mapOf(ET to "Päevamärge", EN to "Marked day"),
    "timeline.accessibility" to mapOf(
        ET to "{date}: Õietolm: {pollen} ({severity}), {symptoms}, {markedDay}, {medication}",
        EN to "{date}: Pollen: {pollen} ({severity}), {symptoms}, {markedDay}, {medication}"
    ),
    "timeline.pollen.unavailable" to mapOf(ET to "andmeid ei õnnestunud laadida", EN to "could not be loaded"),
    "timeline.pollen.unavailable_value" to mapOf(
        ET to "teadmata (andmeid ei õnnestunud laadida)",
        EN to "unknown (data could not be loaded)"
    ),
    "timeline.severity.unknown" to mapOf(ET to "Teadmata", EN to "Unknown"),
    "timeline.legend.unknown" to mapOf(
        ET to "Teadmata: selle päeva õietolmuandmeid ei õnnestunud laadida, päev jääb ravimivõrdlusest välja.",
        EN to "Unknown: pollen data for this day could not be loaded, so the day is left out of the medication comparison."
    ),
    "analysis.effectiveness.selected_city_unavailable" to mapOf(
        ET to "Õietolmuandmeid ei õnnestunud laadida: %1\$s. Kirjeteta päevad on ajajoonel teadmata ja jäävad võrdlusest välja.",
        EN to "Could not load pollen data for %1\$s. Days without records are unknown on the timeline and left out of the comparison."
    )
)
