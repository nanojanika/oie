package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val OieStrings = mapOf(
    "oie.title"           to mapOf(AppLanguage.ET to "Õietolm",          AppLanguage.EN to "Pollen"),
    "oie.symptoms_selected_count" to mapOf(AppLanguage.ET to "{count} valitud", AppLanguage.EN to "{count} selected"),
    "oie.all_symptoms"    to mapOf(AppLanguage.ET to "Kõik",               AppLanguage.EN to "All"),
    "oie.marked_day_default" to mapOf(AppLanguage.ET to "Päevamärge",      AppLanguage.EN to "Marked day"),
    "oie.refresh"         to mapOf(AppLanguage.ET to "Uuenda andmeid",    AppLanguage.EN to "Refresh data"),
    "oie.collapse_header" to mapOf(AppLanguage.ET to "Ahenda päis",       AppLanguage.EN to "Collapse header"),
    "oie.expand_header"   to mapOf(AppLanguage.ET to "Laienda päis",      AppLanguage.EN to "Expand header"),
    "oie.start_date"      to mapOf(AppLanguage.ET to "Alguskuupäev",      AppLanguage.EN to "Start date"),
    "oie.end_date"        to mapOf(AppLanguage.ET to "Lõppkuupäev",       AppLanguage.EN to "End date"),
    "oie.symptoms"        to mapOf(AppLanguage.ET to "Sümptomid",         AppLanguage.EN to "Symptoms"),
    "oie.medications"     to mapOf(AppLanguage.ET to "💊 Ravimid",        AppLanguage.EN to "💊 Medications"),
    "oie.source.brand"    to mapOf(AppLanguage.ET to "Ohuseire.ee", AppLanguage.EN to "Ohuseire.ee"),
    "oie.disclaimer"      to mapOf(
        AppLanguage.ET to "Mõõdetud õietolmuandmed pärinevad Keskkonnauuringute Keskuse ohuseire.ee teenusest.",
        AppLanguage.EN to "Measured pollen data is provided through the Environmental Research Centre's ohuseire.ee service."
    ),
    "oie.source.latestMeasured" to mapOf(
        AppLanguage.ET to "Viimased mõõdetud andmed:",
        AppLanguage.EN to "Latest measured data:"
    ),
    "oie.trends.period_info" to mapOf(
        AppLanguage.ET to "Kuvatakse perioodiks {start} - {end}.",
        AppLanguage.EN to "Shown for period {start} - {end}."
    ),
    "oie.trends.single_period_info" to mapOf(
        AppLanguage.ET to "Kuvatakse {date}.",
        AppLanguage.EN to "Shown for {date}."
    ),
    "oie.mine"            to mapOf(AppLanguage.ET to "Minu",               AppLanguage.EN to "Mine"),
    "stats.period_summary"   to mapOf(AppLanguage.ET to "Perioodi kokkuvõte", AppLanguage.EN to "Period summary"),
    "stats.dominant"         to mapOf(AppLanguage.ET to "Domineeriv",         AppLanguage.EN to "Dominant"),
    "stats.peak_value"       to mapOf(AppLanguage.ET to "Tippväärtus",        AppLanguage.EN to "Peak value"),
    "stats.active_count"     to mapOf(AppLanguage.ET to "Aktiivsed",          AppLanguage.EN to "Active"),
    "stats.peak_date"        to mapOf(AppLanguage.ET to "Tipp kuupäev",       AppLanguage.EN to "Peak date"),
    "stats.rising"           to mapOf(AppLanguage.ET to "Tõusutrendis",       AppLanguage.EN to "Rising trend"),
    "stats.species"          to mapOf(AppLanguage.ET to "liik",               AppLanguage.EN to "species"),
    "stats.species.plural"   to mapOf(AppLanguage.ET to "liiki",              AppLanguage.EN to "species"),
    "severity.none"          to mapOf(AppLanguage.ET to "Ei tuvastatud", AppLanguage.EN to "Not detected"),
    "history.daily_readings" to mapOf(AppLanguage.ET to "Päevased mõõtmised", AppLanguage.EN to "Daily measurements"),
    "oie.info_about"       to mapOf(AppLanguage.ET to "Teave: {name}",   AppLanguage.EN to "About {name}"),
    "oie.source.open_site" to mapOf(AppLanguage.ET to "Ava ohuseire.ee", AppLanguage.EN to "Open ohuseire.ee")
)
