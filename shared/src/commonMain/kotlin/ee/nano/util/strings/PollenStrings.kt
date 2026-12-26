package ee.nano.util.strings

import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET

internal val PollenStrings = mapOf(
    "pollen.title"           to mapOf(ET to "Õietolm",          EN to "Pollen"),
    "pollen.symptoms_selected_count" to mapOf(ET to "{count} valitud", EN to "{count} selected"),
    "pollen.all_symptoms"    to mapOf(ET to "Kõik",               EN to "All"),
    "pollen.marked_day_default" to mapOf(ET to "Päevamärge",      EN to "Marked day"),
    "pollen.refresh"         to mapOf(ET to "Uuenda andmeid",    EN to "Refresh data"),
    "pollen.start_date"      to mapOf(ET to "Alguskuupäev",      EN to "Start date"),
    "pollen.end_date"        to mapOf(ET to "Lõppkuupäev",       EN to "End date"),
    "pollen.symptoms"        to mapOf(ET to "Sümptomid",         EN to "Symptoms"),
    "pollen.medications"     to mapOf(ET to "💊 Ravimid",        EN to "💊 Medications"),
    "pollen.source.brand"    to mapOf(ET to "Ohuseire.ee", EN to "Ohuseire.ee"),
    "pollen.disclaimer"      to mapOf(
        ET to "Mõõdetud õietolmuandmed pärinevad Keskkonnauuringute Keskuse ohuseire.ee teenusest.",
        EN to "Measured pollen data is provided through the Environmental Research Centre's ohuseire.ee service."
    ),
    "pollen.error.source_server" to mapOf(
        ET to "Ohuseire.ee andmeallikas ei vasta praegu korrektselt, viga on andmeallika poolel. " +
            "Õietolmu prognoos on endiselt saadaval vaates Prognoos.",
        EN to "The Ohuseire.ee data source is not responding correctly right now; the problem is on the data source's side. " +
            "The pollen forecast is still available in the Forecast view."
    ),
    "pollen.saved_copy_notice" to mapOf(
        ET to "Ohuseire ei ole kättesaadav – kuvatakse seadmesse salvestatud andmeid kuni %s.",
        EN to "Ohuseire is unavailable – showing saved data up to %s."
    ),
    "pollen.source.latestMeasured" to mapOf(
        ET to "Viimased mõõdetud andmed:",
        EN to "Latest measured data:"
    ),
    "pollen.trends.period_info" to mapOf(
        ET to "Kuvatakse perioodiks {start} - {end}.",
        EN to "Shown for period {start} - {end}."
    ),
    "pollen.trends.single_period_info" to mapOf(
        ET to "Kuvatakse {date}.",
        EN to "Shown for {date}."
    ),
    "pollen.mine"            to mapOf(ET to "Minu",               EN to "Mine"),
    "stats.period_summary"   to mapOf(ET to "Perioodi kokkuvõte", EN to "Period summary"),
    "stats.dominant"         to mapOf(ET to "Domineeriv",         EN to "Dominant"),
    "stats.peak_value"       to mapOf(ET to "Tippväärtus",        EN to "Peak value"),
    "stats.active_count"     to mapOf(ET to "Aktiivsed",          EN to "Active"),
    "stats.peak_date"        to mapOf(ET to "Tipp kuupäev",       EN to "Peak date"),
    "stats.rising"           to mapOf(ET to "Tõusutrendis",       EN to "Rising trend"),
    "stats.species"          to mapOf(ET to "liik",               EN to "species"),
    "stats.species.plural"   to mapOf(ET to "liiki",              EN to "species"),
    "severity.none"          to mapOf(ET to "Ei tuvastatud", EN to "Not detected"),
    "history.daily_readings" to mapOf(ET to "Päevased mõõtmised", EN to "Daily measurements"),
    "pollen.info_about"       to mapOf(ET to "Teave: {name}",   EN to "About {name}"),
    "pollen.source.open_site" to mapOf(ET to "Ava ohuseire.ee", EN to "Open ohuseire.ee")
)
