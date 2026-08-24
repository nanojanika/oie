package ee.nano.util



import androidx.compose.runtime.staticCompositionLocalOf

enum class AppLanguage { ET, EN }

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ET }

object AppStrings {

    fun get(key: String, lang: AppLanguage): String {
        val map = strings[key] ?: return key
        return map[lang] ?: map[AppLanguage.ET] ?: key
    }

    private val strings: Map<String, Map<AppLanguage, String>> = mapOf(

        "nav.oie"   to mapOf(AppLanguage.ET to "Õietolm",   AppLanguage.EN to "Oie"),
        "nav.forecast" to mapOf(AppLanguage.ET to "Prognoos", AppLanguage.EN to "Forecast"),
        "nav.diary"    to mapOf(AppLanguage.ET to "Päevik",    AppLanguage.EN to "Diary"),
        "nav.analysis" to mapOf(AppLanguage.ET to "Analüüs",   AppLanguage.EN to "Analysis"),
        "nav.settings" to mapOf(AppLanguage.ET to "Seaded",    AppLanguage.EN to "Settings"),

        "forecast.nav" to mapOf(AppLanguage.ET to "Prognoos", AppLanguage.EN to "Forecast"),
        "forecast.title" to mapOf(AppLanguage.ET to "Prognoos", AppLanguage.EN to "Forecast"),
        "forecast.loading" to mapOf(AppLanguage.ET to "Laen prognoosi…", AppLanguage.EN to "Loading forecast…"),
        "forecast.state.loading" to mapOf(AppLanguage.ET to "Laen prognoosi…", AppLanguage.EN to "Loading forecast…"),
        "forecast.state.empty" to mapOf(AppLanguage.ET to "Prognoos pole veel saadaval", AppLanguage.EN to "Forecast is not available yet"),
        "forecast.state.unavailable" to mapOf(AppLanguage.ET to "Prognoos pole saadaval", AppLanguage.EN to "Forecast unavailable"),
        "forecast.state.partial" to mapOf(AppLanguage.ET to "Osaline prognoos", AppLanguage.EN to "Partial forecast"),
        "forecast.state.retry" to mapOf(AppLanguage.ET to "Proovi prognoosi uuesti", AppLanguage.EN to "Retry forecast"),
        "forecast.empty.title" to mapOf(AppLanguage.ET to "Prognoos pole veel saadaval", AppLanguage.EN to "Forecast is not available yet"),
        "forecast.empty.body" to mapOf(
            AppLanguage.ET to "Õietolmu prognoos ei ole selle asukoha või päeva jaoks saadaval. Mõõdetud õietolmuandmed on vaates Õietolm.",
            AppLanguage.EN to "The oie forecast is not available for this location or day. Measured oie data remains available in Oie."
        ),
        "forecast.source.provider" to mapOf(AppLanguage.ET to "Allikas: Open-Meteo", AppLanguage.EN to "Source: Open-Meteo"),
        "forecast.source.model" to mapOf(AppLanguage.ET to "Open-Meteo prognoos", AppLanguage.EN to "Open-Meteo forecast"),
        "forecast.source.modelForecast" to mapOf(
            AppLanguage.ET to "Prognoosi arvutamiseks kasutatakse viimati mõõdetud andmeid.",
            AppLanguage.EN to "The forecast is calculated using the last measured data."
        ),
        "forecast.source.latestMeasuredForModel" to mapOf(
            AppLanguage.ET to "Viimased mõõdetud andmed:",
            AppLanguage.EN to "Latest measured data:"
        ),
        "forecast.label.forecasted" to mapOf(AppLanguage.ET to "prognoositud", AppLanguage.EN to "forecast"),
        "forecast.retry" to mapOf(AppLanguage.ET to "Proovi prognoosi uuesti", AppLanguage.EN to "Retry forecast"),
        "forecast.open_measured" to mapOf(AppLanguage.ET to "Ava mõõdetud õietolm", AppLanguage.EN to "Open measured oie"),
        "forecast.location" to mapOf(AppLanguage.ET to "Asukoht", AppLanguage.EN to "Location"),
        "forecast.location.selector" to mapOf(AppLanguage.ET to "Vali prognoosi linn", AppLanguage.EN to "Choose forecast city"),
        "forecast.location.tallinn" to mapOf(AppLanguage.ET to "Tallinn", AppLanguage.EN to "Tallinn"),
        "forecast.location.tartu" to mapOf(AppLanguage.ET to "Tartu", AppLanguage.EN to "Tartu"),
        "forecast.location.parnu" to mapOf(AppLanguage.ET to "Pärnu", AppLanguage.EN to "Pärnu"),
        "forecast.location.johvi" to mapOf(AppLanguage.ET to "Jõhvi", AppLanguage.EN to "Jõhvi"),
        "forecast.location.kuressaare" to mapOf(AppLanguage.ET to "Kuressaare", AppLanguage.EN to "Kuressaare"),
        "forecast.selected_day" to mapOf(AppLanguage.ET to "Päev", AppLanguage.EN to "Day"),
        "forecast.day.selector" to mapOf(AppLanguage.ET to "Vali prognoosi päev", AppLanguage.EN to "Choose forecast day"),
        "forecast.trends.selected_day" to mapOf(AppLanguage.ET to "Prognoos valitud päeval", AppLanguage.EN to "Forecast on selected day"),
        "forecast.trends.day_hint" to mapOf(
            AppLanguage.ET to "Vali päev, mille prognoosikaarte ja trende allpool näha.",
            AppLanguage.EN to "Choose the day to show in the forecast cards and trend context below."
        ),
        "forecast.trends.single_day_hint" to mapOf(
            AppLanguage.ET to "Allikas pakub praegu ainult seda prognoosipäeva.",
            AppLanguage.EN to "The source currently provides only this forecast day."
        ),
        "forecast.day.today" to mapOf(AppLanguage.ET to "Täna", AppLanguage.EN to "Today"),
        "forecast.day.tomorrow" to mapOf(AppLanguage.ET to "Homme", AppLanguage.EN to "Tomorrow"),
        "forecast.validity" to mapOf(AppLanguage.ET to "Kehtivus", AppLanguage.EN to "Validity"),
        "forecast.generated" to mapOf(AppLanguage.ET to "Uuendatud", AppLanguage.EN to "Generated"),
        "forecast.source" to mapOf(AppLanguage.ET to "Allikas", AppLanguage.EN to "Source"),
        "forecast.freshness.fresh" to mapOf(AppLanguage.ET to "Värske prognoos", AppLanguage.EN to "Fresh forecast"),
        "forecast.freshness.stale" to mapOf(AppLanguage.ET to "Aegunud prognoos", AppLanguage.EN to "Stale forecast"),
        "forecast.freshness.updated" to mapOf(AppLanguage.ET to "Uuendatud", AppLanguage.EN to "Updated"),
        "forecast.freshness.validFrom" to mapOf(AppLanguage.ET to "Kehtib alates", AppLanguage.EN to "Valid from"),
        "forecast.freshness.validTo" to mapOf(AppLanguage.ET to "Kehtib kuni", AppLanguage.EN to "Valid to"),
        "forecast.freshness.expectedNextUpdate" to mapOf(AppLanguage.ET to "Järgmine uuendus", AppLanguage.EN to "Expected next update"),
        "forecast.freshness.state" to mapOf(AppLanguage.ET to "Värskus", AppLanguage.EN to "Freshness"),
        "forecast.species_info.title" to mapOf(
            AppLanguage.ET to "Prognoositavad liigid",
            AppLanguage.EN to "Forecasted species"
        ),
        "forecast.species_info.body" to mapOf(
            AppLanguage.ET to "Prognoositavad liigid: lepp, kask, kõrrelised ja puju. Prognoos puudub liigil Alternaria.",
            AppLanguage.EN to "Forecasted species: alder, birch, grass, and mugwort. Forecast not available for Alternaria."
        ),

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
        "timeline.accessibility" to mapOf(
            AppLanguage.ET to "{date}: Õietolm: {oie} ({severity}), {symptoms}, {medication}",
            AppLanguage.EN to "{date}: Oie: {oie} ({severity}), {symptoms}, {medication}"
        ),
        "forecast.card.updated" to mapOf(AppLanguage.ET to "Uuendatud: ", AppLanguage.EN to "Updated: "),
        "forecast.card.day" to mapOf(AppLanguage.ET to "Prognoosipäev: ", AppLanguage.EN to "Forecast day: "),
        "forecast.date.future_only" to mapOf(
            AppLanguage.ET to "Prognoos näitab tänast ja tulevasi päevi. Minevikukuupäevi ei saa valida.",
            AppLanguage.EN to "The forecast covers today and future days. Past dates cannot be selected."
        ),
        "forecast.date.horizon_info" to mapOf(
            AppLanguage.ET to "Prognoos algab valitud asukohas mõõdetud andmetele järgnevast päevast. Kui Open-Meteo prognoos näitavad vähem päevi, kuvatakse ainult saadaval päevad.",
            AppLanguage.EN to "The forecast starts after the last measured day for the selected location. If the Open-Meteo forecast provides fewer days, only available days are shown."
        ),
        "forecast.preset.2days" to mapOf(AppLanguage.ET to "2 päeva", AppLanguage.EN to "2 days"),
        "forecast.preset.4days" to mapOf(AppLanguage.ET to "4 päeva", AppLanguage.EN to "4 days"),
        "forecast.fresh" to mapOf(AppLanguage.ET to "Värske prognoos", AppLanguage.EN to "Fresh forecast"),
        "forecast.stale.title" to mapOf(AppLanguage.ET to "Aegunud prognoos", AppLanguage.EN to "Stale forecast"),
        "forecast.stale.body" to mapOf(
            AppLanguage.ET to "Prognoos on märgitud aegunuks, kuid jääb veel kuvatavasse ajavahemikku.",
            AppLanguage.EN to "This forecast is marked stale but still falls within the display window."
        ),
        "forecast.partial.title" to mapOf(AppLanguage.ET to "Osalised andmed", AppLanguage.EN to "Partial data"),
        "forecast.partial.body" to mapOf(
            AppLanguage.ET to "Mõne oodatud liigi prognoos puudub:",
            AppLanguage.EN to "Forecast missing for some expected species:"
        ),
        "forecast.partial.footer" to mapOf(
            AppLanguage.ET to "Kuid ülejäänud read on kuvatavad.",
            AppLanguage.EN to "But remaining rows are available."
        ),
        "forecast.daily_forecast" to mapOf(
            AppLanguage.ET to "Väärtused",
            AppLanguage.EN to "Values"
        ),
        "forecast.visible_days_info" to mapOf(
            AppLanguage.ET to "Kuvatakse kõik {days} saadaval prognoosipäeva praegusest allikast. Päeva eraldi valida pole vaja.",
            AppLanguage.EN to "Showing all {days} available forecast days from the current source. No separate day selection is needed."
        ),
        "forecast.visible_day_info" to mapOf(
            AppLanguage.ET to "Kuvatakse ainus saadaval prognoosipäev praegusest allikast. Päeva eraldi valida pole vaja.",
            AppLanguage.EN to "Showing the only available forecast day from the current source. No separate day selection is needed."
        ),
        "forecast.trends.period_info" to mapOf(
            AppLanguage.ET to "Prognoosi kuvatakse perioodiks {start} - {end}.",
            AppLanguage.EN to "Forecast shown for period {start} - {end}."
        ),
        "forecast.trends.single_period_info" to mapOf(
            AppLanguage.ET to "Kuvatakse {date}.",
            AppLanguage.EN to "Shown for {date}."
        ),
        "forecast.unavailable.no_data" to mapOf(AppLanguage.ET to "Kehtivat prognoosi ei leitud.", AppLanguage.EN to "No valid forecast was found."),
        "forecast.unavailable.no_day" to mapOf(AppLanguage.ET to "Valitud päeva prognoos puudub.", AppLanguage.EN to "Forecast for the selected day is missing."),
        "forecast.unavailable.stale" to mapOf(AppLanguage.ET to "Prognoos on kuvamiseks liiga vana.", AppLanguage.EN to "The forecast is too old to display."),
        "forecast.unavailable.stale_expired" to mapOf(AppLanguage.ET to "Prognoos on kuvamiseks liiga vana.", AppLanguage.EN to "The forecast is too old to display."),
        "forecast.unavailable.no_coverage" to mapOf(AppLanguage.ET to "Selle päeva kohta pole kasutatavat katvust.", AppLanguage.EN to "No usable coverage for this day."),
        "forecast.unavailable.source_species" to mapOf(
            AppLanguage.ET to "Praegune prognoosiallikas seda liiki ei paku.",
            AppLanguage.EN to "Forecast not available from current source."
        ),
        "forecast.error.generic" to mapOf(AppLanguage.ET to "Prognoosi laadimine ebaõnnestus.", AppLanguage.EN to "Failed to load forecast data."),
        "error.troubleshoot" to mapOf(
            AppLanguage.ET to "Kontrolli internetiühendust ja proovi uuesti. Prognoosi andmed laaditakse Open-Meteo teenusest.",
            AppLanguage.EN to "Check your internet connection and try again. Forecast data loads from the Open-Meteo service."
        ),
        "forecast.disclaimer" to mapOf(
            AppLanguage.ET to "Prognoos pärineb Open-Meteo teenusest, see on mudelarvutus ega asenda mõõdetud õietolmuandmeid ega meditsiinilist nõu.",
            AppLanguage.EN to "Forecasts are provided by Open-Meteo. They are based on model calculations and do not replace measured oie data or medical advice."
        ),
        "forecast.disclaimer.et" to mapOf(
            AppLanguage.ET to "Prognoos pärineb Open-Meteo teenusest, see on mudelarvutus ega asenda mõõdetud õietolmuandmeid ega meditsiinilist nõu.",
            AppLanguage.EN to "Prognoos pärineb Open-Meteo teenusest, see on mudelarvutus ega asenda mõõdetud õietolmuandmeid ega meditsiinilist nõu."
        ),
        "forecast.disclaimer.en" to mapOf(
            AppLanguage.ET to "Forecasts are provided by Open-Meteo. They are based on model calculations and do not replace measured oie data or medical advice.",
            AppLanguage.EN to "Forecasts are provided by Open-Meteo. They are based on model calculations and do not replace measured oie data or medical advice."
        ),
        "forecast.risk.none" to mapOf(AppLanguage.ET to "Puudub", AppLanguage.EN to "None"),
        "forecast.risk.low" to mapOf(AppLanguage.ET to "Madal", AppLanguage.EN to "Low"),
        "forecast.risk.moderate" to mapOf(AppLanguage.ET to "Mõõdukas", AppLanguage.EN to "Moderate"),
        "forecast.risk.high" to mapOf(AppLanguage.ET to "Kõrge", AppLanguage.EN to "High"),
        "forecast.risk.very_high" to mapOf(AppLanguage.ET to "Väga kõrge", AppLanguage.EN to "Very high"),
        "forecast.risk.unknown" to mapOf(AppLanguage.ET to "Teadmata", AppLanguage.EN to "Unknown"),
        "forecast.concentration" to mapOf(AppLanguage.ET to "Kontsentratsioon", AppLanguage.EN to "Concentration"),
        "forecast.trend" to mapOf(AppLanguage.ET to "Trend", AppLanguage.EN to "Trend"),
        "forecast.value.unavailable" to mapOf(AppLanguage.ET to "Pole saadaval", AppLanguage.EN to "Unavailable"),
        "forecast.predicted" to mapOf(AppLanguage.ET to "prognoositud", AppLanguage.EN to "forecast"),
        "forecast.species.alder" to mapOf(AppLanguage.ET to "Lepp", AppLanguage.EN to "Alder"),
        "forecast.species.hazel" to mapOf(AppLanguage.ET to "Sarapuu", AppLanguage.EN to "Hazel"),
        "forecast.species.birch" to mapOf(AppLanguage.ET to "Kask", AppLanguage.EN to "Birch"),
        "forecast.species.grass" to mapOf(AppLanguage.ET to "Kõrrelised", AppLanguage.EN to "Grass"),
        "forecast.species.mugwort" to mapOf(AppLanguage.ET to "Puju", AppLanguage.EN to "Mugwort"),
        "forecast.species.detailTitle" to mapOf(AppLanguage.ET to "Liigi prognoosi detailid", AppLanguage.EN to "Species forecast details"),
        "forecast.species.closeDetail" to mapOf(AppLanguage.ET to "Sulge prognoosi detailid", AppLanguage.EN to "Close forecast details"),
        "forecast.species.unknownRisk" to mapOf(AppLanguage.ET to "Risk teadmata", AppLanguage.EN to "Risk unknown"),
        "forecast.species.concentrationUnavailable" to mapOf(AppLanguage.ET to "Kontsentratsioon pole saadaval", AppLanguage.EN to "Concentration unavailable"),
        "forecast.species.trendUnavailable" to mapOf(AppLanguage.ET to "Trend pole saadaval", AppLanguage.EN to "Trend unavailable"),
        "forecast.accessibility.source" to mapOf(AppLanguage.ET to "Prognoosi allikas", AppLanguage.EN to "Forecast source"),
        "forecast.accessibility.freshness" to mapOf(AppLanguage.ET to "Prognoosi värskus", AppLanguage.EN to "Forecast freshness"),
        "forecast.accessibility.severity" to mapOf(AppLanguage.ET to "Prognoositud riskitase", AppLanguage.EN to "Forecast risk level"),
        "forecast.accessibility.openDetail" to mapOf(AppLanguage.ET to "Ava liigi prognoosi detailid", AppLanguage.EN to "Open species forecast details"),
        "forecast.accessibility.closeDetail" to mapOf(AppLanguage.ET to "Sulge liigi prognoosi detailid", AppLanguage.EN to "Close species forecast details"),
        "forecast.accessibility.stale" to mapOf(AppLanguage.ET to "Aegunud prognoos", AppLanguage.EN to "Stale forecast"),
        "forecast.accessibility.partial" to mapOf(AppLanguage.ET to "Osaline prognoos", AppLanguage.EN to "Partial forecast"),
        "forecast.accessibility.unavailable" to mapOf(AppLanguage.ET to "Prognoos pole saadaval", AppLanguage.EN to "Forecast unavailable"),
        "forecast.accessibility.locationSelector" to mapOf(AppLanguage.ET to "Prognoosi linna valik", AppLanguage.EN to "Forecast city selector"),
        "forecast.accessibility.daySelector" to mapOf(AppLanguage.ET to "Prognoosi päeva valik", AppLanguage.EN to "Forecast day selector"),
        "forecast.accessibility.modelNote" to mapOf(AppLanguage.ET to "Open-Meteo prognoos", AppLanguage.EN to "Open-Meteo forecast"),

        "tab.trends"   to mapOf(AppLanguage.ET to "Trendid",   AppLanguage.EN to "Trends"),
        "tab.values"   to mapOf(AppLanguage.ET to "Väärtused", AppLanguage.EN to "Values"),

        "sort.value"   to mapOf(AppLanguage.ET to "Väärtus",   AppLanguage.EN to "Value"),
        "sort.name"    to mapOf(AppLanguage.ET to "Nimi",       AppLanguage.EN to "Name"),
        "sort.trend"   to mapOf(AppLanguage.ET to "Trend",      AppLanguage.EN to "Trend"),
        "sort.label"   to mapOf(AppLanguage.ET to "Järjesta",   AppLanguage.EN to "Sort by"),

        "legend.trend.title" to mapOf(AppLanguage.ET to "Trend", AppLanguage.EN to "Trend"),
        "legend.trend.up"    to mapOf(AppLanguage.ET to "Tõusev", AppLanguage.EN to "Rising"),
        "legend.trend.down"  to mapOf(AppLanguage.ET to "Langev", AppLanguage.EN to "Falling"),
        "legend.trend.stable" to mapOf(AppLanguage.ET to "Stabiilne", AppLanguage.EN to "Stable"),
        "legend.forecast.title" to mapOf(AppLanguage.ET to "Prognoosi legend", AppLanguage.EN to "Forecast legend"),
        "legend.oie.title" to mapOf(AppLanguage.ET to "Õietolmu legend", AppLanguage.EN to "Oie legend"),
        "legend.severity.low" to mapOf(AppLanguage.ET to "Madal (≤ 10 tk/m³)", AppLanguage.EN to "Low (≤ 10 grains/m³)"),
        "legend.severity.moderate" to mapOf(AppLanguage.ET to "Mõõdukas (10–30 tk/m³)", AppLanguage.EN to "Moderate (10–30 grains/m³)"),
        "legend.severity.high" to mapOf(AppLanguage.ET to "Kõrge (> 30 tk/m³)", AppLanguage.EN to "High (> 30 grains/m³)"),

        "diary.symptom"    to mapOf(AppLanguage.ET to "Sümptom",  AppLanguage.EN to "Symptom"),
        "diary.allergy"    to mapOf(AppLanguage.ET to "Allergia", AppLanguage.EN to "Allergy"),
        "diary.medication" to mapOf(AppLanguage.ET to "Ravim",    AppLanguage.EN to "Medication"),

        "preset.7days"  to mapOf(AppLanguage.ET to "7 päeva",  AppLanguage.EN to "7 days"),
        "preset.30days" to mapOf(AppLanguage.ET to "30 päeva", AppLanguage.EN to "30 days"),
        "preset.season" to mapOf(AppLanguage.ET to "3 kuud",    AppLanguage.EN to "3 months"),

        "severity.none"     to mapOf(AppLanguage.ET to "Ei tuvastatud", AppLanguage.EN to "Not detected"),
        "severity.low"      to mapOf(AppLanguage.ET to "Madal",         AppLanguage.EN to "Low"),
        "severity.moderate" to mapOf(AppLanguage.ET to "Mõõdukas",      AppLanguage.EN to "Moderate"),
        "severity.high"     to mapOf(AppLanguage.ET to "Kõrge",         AppLanguage.EN to "High"),
        "severity.very_high" to mapOf(AppLanguage.ET to "Väga kõrge",   AppLanguage.EN to "Very high"),

        "timeslot.fullday"  to mapOf(AppLanguage.ET to "Kogu päev", AppLanguage.EN to "Full day"),
        "timeslot.morning"  to mapOf(AppLanguage.ET to "Hommik",    AppLanguage.EN to "Morning"),
        "timeslot.day"      to mapOf(AppLanguage.ET to "Päev",      AppLanguage.EN to "Day"),
        "timeslot.evening"  to mapOf(AppLanguage.ET to "Õhtu",      AppLanguage.EN to "Evening"),
        "timeslot.night"    to mapOf(AppLanguage.ET to "Öö",        AppLanguage.EN to "Night"),
        "timeslot.hourly"   to mapOf(AppLanguage.ET to "Tund",      AppLanguage.EN to "Hour"),

        "reminder.days"     to mapOf(AppLanguage.ET to "Iga N päeva",    AppLanguage.EN to "Every N days"),
        "reminder.weekly"   to mapOf(AppLanguage.ET to "Iga nädal",      AppLanguage.EN to "Weekly"),
        "reminder.monthly"  to mapOf(AppLanguage.ET to "Iga kuu",        AppLanguage.EN to "Monthly"),
        "reminder.weekdays" to mapOf(AppLanguage.ET to "Nädalapäevad",   AppLanguage.EN to "Weekdays"),

        "med.status.completed" to mapOf(AppLanguage.ET to "Lõpetatud",   AppLanguage.EN to "Completed"),
        "med.status.active"    to mapOf(AppLanguage.ET to "Aktiivne",    AppLanguage.EN to "Active"),
        "med.status.planned"   to mapOf(AppLanguage.ET to "Planeeritud", AppLanguage.EN to "Planned"),

        "med.cat.antihistamine"  to mapOf(AppLanguage.ET to "Antihistamiin",  AppLanguage.EN to "Antihistamine"),
        "med.cat.nasal_spray"    to mapOf(AppLanguage.ET to "Ninasprei",      AppLanguage.EN to "Nasal spray"),
        "med.cat.eye_drops"      to mapOf(AppLanguage.ET to "Silmatilgad",    AppLanguage.EN to "Eye drops"),
        "med.cat.corticosteroid" to mapOf(AppLanguage.ET to "Kortikosteroid", AppLanguage.EN to "Corticosteroid"),
        "med.cat.decongestant"   to mapOf(AppLanguage.ET to "Dekongestant",   AppLanguage.EN to "Decongestant"),
        "med.cat.immunotherapy"  to mapOf(AppLanguage.ET to "Immunoteraapia", AppLanguage.EN to "Immunotherapy"),
        "med.cat.other"          to mapOf(AppLanguage.ET to "Muu",            AppLanguage.EN to "Other"),

        "indicator.alternaria" to mapOf(AppLanguage.ET to "Alternaria",  AppLanguage.EN to "Alternaria"),
        "indicator.juniper"    to mapOf(AppLanguage.ET to "Kadakas",     AppLanguage.EN to "Juniper"),
        "indicator.birch"      to mapOf(AppLanguage.ET to "Kask",        AppLanguage.EN to "Birch"),
        "indicator.grass"      to mapOf(AppLanguage.ET to "Kõrrelised",  AppLanguage.EN to "Grasses"),
        "indicator.alder"      to mapOf(AppLanguage.ET to "Lepp",        AppLanguage.EN to "Alder"),
        "indicator.mugwort"    to mapOf(AppLanguage.ET to "Puju",        AppLanguage.EN to "Mugwort"),
        "indicator.hazel"      to mapOf(AppLanguage.ET to "Sarapuu",     AppLanguage.EN to "Hazel"),
        "indicator.goosefoot"  to mapOf(AppLanguage.ET to "Malts",       AppLanguage.EN to "Goosefoot"),

        "indicator.alternaria.desc" to mapOf(
            AppLanguage.ET to "Alternaria sp. on laialt levinud hallitusseen, mille spooride kontsentratsioonid saavutavad oma kõrgpunkti välisõhus suve lõpu poole. Laialt levinud allergeen, võib tekitada astmat.",
            AppLanguage.EN to "Alternaria sp. is a widespread mold fungus whose spore concentrations peak in outdoor air toward the end of summer. A common allergen, it can trigger asthma."
        ),
        "indicator.juniper.desc" to mapOf(
            AppLanguage.ET to "Kadakas on okaspuude perekond, mille esinemine on Eestis tavaline, Loode-Eestis ja saartel sage. Õitseb maist juunini. Kadakas on nõrk allergeen.",
            AppLanguage.EN to "Juniper is a conifer genus that is common in Estonia, especially in northwest Estonia and the islands. It blooms from May to June. Juniper is a weak allergen."
        ),
        "indicator.birch.desc" to mapOf(
            AppLanguage.ET to "Kask on lehtpuude perekond, mille esinemine Eestis on sage. Kask on laialt levinud ja agressiivne allergeen, õitseb aprillist juunini, ristuv allergia tekib eriti õunte suhtes, kuid ka teiste puu- ja juurviljade suhtes.",
            AppLanguage.EN to "Birch is a deciduous tree genus that is common in Estonia. Birch is a widespread and aggressive allergen, blooming from April to June; cross-reactions occur especially with apples and other tree fruits and vegetables."
        ),
        "indicator.grass.desc" to mapOf(
            AppLanguage.ET to "Kõrrelised on suur rohttaimede sugukond. Erinevad liigid õitsevad maist kuni septembrini. Kõrrelised on tugevad allergeenid.",
            AppLanguage.EN to "Grasses are a large family of herbaceous plants. Different species bloom from May through September. Grasses are strong allergens."
        ),
        "indicator.alder.desc" to mapOf(
            AppLanguage.ET to "Lepp on heitlehiste lehtpuude perekond, mis esinemine Eestis on tavaline. Lepp õitseb märts-aprill, kuid mõnel aastal võib lepa õietolmu olla õhus juba veebruaris. Lepp on tugev allergeen.",
            AppLanguage.EN to "Alder is a genus of deciduous trees that is common in Estonia. Alder blooms in March–April, but in some years alder oie can be in the air as early as February. Alder is a strong allergen."
        ),
        "indicator.mugwort.desc" to mapOf(
            AppLanguage.ET to "Puju on rohttaimede perekond, mille liigid on Eestis kõikjal sagedad. Erinevad liigid õitsevad juulist septembrini. Puju on tugev allergeen.",
            AppLanguage.EN to "Mugwort is a genus of herbaceous plants whose species are common everywhere in Estonia. Different species bloom from July to September. Mugwort is a strong allergen."
        ),
        "indicator.hazel.desc" to mapOf(
            AppLanguage.ET to "Sarapuu on rohkesti harunev heitlehine kõrge põõsas, mis on kogu Eestis tavaline. Õitseb märtsis-aprillis enne lehistumist. Ristuv allergia võib tekkida teiste varajaste õitsejatega (kask, lepp). Inimesed, kes on väga tundlikud kase õietolmu suhtes, on sageli allergilised ka sarapuu õietolmule.",
            AppLanguage.EN to "Hazel is a bushy, multi-stemmed deciduous shrub that is common throughout Estonia. It blooms in March–April before leafing out. Cross-reactions may occur with other early bloomers (birch, alder). People highly sensitive to birch oie are often allergic to hazel oie as well."
        ),
        "indicator.goosefoot.desc" to mapOf(
            AppLanguage.ET to "Maltsalised on rohttaimede sugukond, mis on Eestis väga sage. Õitseb juulist septembrini. Malts on nõrk allergeen.",
            AppLanguage.EN to "Goosefoot is a family of herbaceous plants that is very common in Estonia. It blooms from July to September. Goosefoot is a weak allergen."
        ),

        "oie.title"           to mapOf(AppLanguage.ET to "Õietolm",          AppLanguage.EN to "Oie"),
        "oie.refresh"         to mapOf(AppLanguage.ET to "Uuenda andmeid",    AppLanguage.EN to "Refresh data"),
        "oie.collapse_header" to mapOf(AppLanguage.ET to "Ahenda päis",       AppLanguage.EN to "Collapse header"),
        "oie.expand_header"   to mapOf(AppLanguage.ET to "Laienda päis",      AppLanguage.EN to "Expand header"),
        "oie.hide_filters"    to mapOf(AppLanguage.ET to "Peida filtrid",     AppLanguage.EN to "Hide filters"),
        "oie.show_filters"    to mapOf(AppLanguage.ET to "Näita filtreid",    AppLanguage.EN to "Show filters"),
        "oie.start_date"      to mapOf(AppLanguage.ET to "Alguskuupäev",      AppLanguage.EN to "Start date"),
        "oie.end_date"        to mapOf(AppLanguage.ET to "Lõppkuupäev",       AppLanguage.EN to "End date"),
        "oie.symptoms"        to mapOf(AppLanguage.ET to "Sümptomid",         AppLanguage.EN to "Symptoms"),
        "oie.medications"     to mapOf(AppLanguage.ET to "💊 Ravimid",        AppLanguage.EN to "💊 Medications"),
        "oie.data_source"     to mapOf(AppLanguage.ET to "Andmed: ohuseire.ee", AppLanguage.EN to "Data: ohuseire.ee"),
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

        "loading"       to mapOf(AppLanguage.ET to "Laen andmeid…",                  AppLanguage.EN to "Loading data…"),
        "error.title"   to mapOf(AppLanguage.ET to "Andmete laadimine ebaõnnestus",  AppLanguage.EN to "Failed to load data"),
        "error.retry"   to mapOf(AppLanguage.ET to "Proovi uuesti",                  AppLanguage.EN to "Try again"),

        "season.title"    to mapOf(AppLanguage.ET to "Õietolmu hooaeg",    AppLanguage.EN to "Oie season"),
        "season.measured" to mapOf(AppLanguage.ET to "Mõõdetud: ",         AppLanguage.EN to "Measured: "),
        "season.unit"     to mapOf(AppLanguage.ET to "tk/m³",              AppLanguage.EN to "grains/m³"),
        "season.station"  to mapOf(AppLanguage.ET to "jaam",               AppLanguage.EN to "station"),

        "stats.max"      to mapOf(AppLanguage.ET to "Max",       AppLanguage.EN to "Max"),
        "stats.avg"      to mapOf(AppLanguage.ET to "Keskmine",  AppLanguage.EN to "Avg"),
        "stats.peak"     to mapOf(AppLanguage.ET to "Haripunkt", AppLanguage.EN to "Peak"),
        "stats.readings" to mapOf(AppLanguage.ET to "Mõõtmisi",  AppLanguage.EN to "Readings"),
        "stats.sort"     to mapOf(AppLanguage.ET to "Järjesta:",  AppLanguage.EN to "Sort:"),

        "chart.no_data" to mapOf(AppLanguage.ET to "Andmed puuduvad",  AppLanguage.EN to "No data available"),
        "chart.date"    to mapOf(AppLanguage.ET to "Kuupäev",           AppLanguage.EN to "Date"),
        "chart.value"   to mapOf(AppLanguage.ET to "Väärtus",           AppLanguage.EN to "Value"),

        "setup.welcome"         to mapOf(AppLanguage.ET to "Tere tulemast!",            AppLanguage.EN to "Welcome!"),
        "setup.subtitle"        to mapOf(AppLanguage.ET to "Räägi meile natuke enda kohta.", AppLanguage.EN to "Tell us a bit about yourself."),
        "setup.edit_profile"    to mapOf(AppLanguage.ET to "Muuda profiili",             AppLanguage.EN to "Edit profile"),
        "setup.edit_subtitle"   to mapOf(AppLanguage.ET to "Muuda oma nime ja avatari.", AppLanguage.EN to "Edit your name and avatar."),
        "setup.your_name"       to mapOf(AppLanguage.ET to "Sinu nimi",                 AppLanguage.EN to "Your name"),
        "setup.name_placeholder" to mapOf(AppLanguage.ET to "nt. Mari",                 AppLanguage.EN to "e.g. Mari"),
        "setup.choose_avatar"   to mapOf(AppLanguage.ET to "Vali avatar",               AppLanguage.EN to "Choose avatar"),
        "setup.role_question"   to mapOf(AppLanguage.ET to "Kes sa oled?",              AppLanguage.EN to "Who are you?"),
        "setup.role.child"      to mapOf(AppLanguage.ET to "Laps",                      AppLanguage.EN to "Child"),
        "setup.role.parent"     to mapOf(AppLanguage.ET to "Vanem",                     AppLanguage.EN to "Parent"),
        "setup.start_btn"       to mapOf(AppLanguage.ET to "Alusta",                    AppLanguage.EN to "Start"),
        "setup.save_btn"        to mapOf(AppLanguage.ET to "Salvesta",                  AppLanguage.EN to "Save"),
        "setup.cancel_btn"      to mapOf(AppLanguage.ET to "Tühista",                   AppLanguage.EN to "Cancel"),
        "setup.back"            to mapOf(AppLanguage.ET to "Tagasi",                    AppLanguage.EN to "Back"),

        "settings.title"             to mapOf(AppLanguage.ET to "Seaded",                AppLanguage.EN to "Settings"),
        "settings.setup_profile"     to mapOf(AppLanguage.ET to "Seadista profiil",      AppLanguage.EN to "Set up profile"),
        "settings.setup_profile_desc" to mapOf(
            AppLanguage.ET to "Lisa nimi ja avatar, et jälgida sümptomeid ning sünkroonida andmeid.",
            AppLanguage.EN to "Add a name and avatar to track symptoms and sync data."
        ),
        "settings.setup_btn"         to mapOf(AppLanguage.ET to "Seadista",              AppLanguage.EN to "Set up"),
        "settings.role.parent"       to mapOf(AppLanguage.ET to "Vanem",                 AppLanguage.EN to "Parent"),
        "settings.role.child"        to mapOf(AppLanguage.ET to "Laps",                  AppLanguage.EN to "Child"),
        "settings.edit_profile_cd"   to mapOf(AppLanguage.ET to "Muuda profiili",        AppLanguage.EN to "Edit profile"),
        "settings.firebase_warning"  to mapOf(
            AppLanguage.ET to "Firebase pole saadaval. Lisa Firebase projekti seadistus, et sünkroonimine lubada.",
            AppLanguage.EN to "Firebase is not available. Add Firebase project configuration to enable sync."
        ),
        "settings.share_with_parent" to mapOf(AppLanguage.ET to "Jaga vanemaga",         AppLanguage.EN to "Share with parent"),
        "settings.generate_code"     to mapOf(AppLanguage.ET to "Genereeri jagamiskood", AppLanguage.EN to "Generate sharing code"),
        "settings.share_code_btn"    to mapOf(AppLanguage.ET to "Jaga koodi vanemaga",   AppLanguage.EN to "Share code with parent"),
        "settings.default_view"      to mapOf(AppLanguage.ET to "Vali avavaade",       AppLanguage.EN to "Choose home view"),
        "settings.default_symptom"   to mapOf(AppLanguage.ET to "Enesetunde päevik",     AppLanguage.EN to "Well-being diary"),
        "settings.default_allergy"   to mapOf(AppLanguage.ET to "Allergia päevik",       AppLanguage.EN to "Allergy diary"),
        "settings.default_oie"    to mapOf(AppLanguage.ET to "Õietolm",               AppLanguage.EN to "Oie"),
        "settings.my_children"       to mapOf(AppLanguage.ET to "Minu lapsed",           AppLanguage.EN to "My children"),
        "settings.add_child"         to mapOf(AppLanguage.ET to "Lisa laps",             AppLanguage.EN to "Add child"),
        "settings.no_children"       to mapOf(AppLanguage.ET to "Ühtegi last pole veel seotud.", AppLanguage.EN to "No children linked yet."),
        "settings.managed_persons"   to mapOf(AppLanguage.ET to "Hallatavad isikud",     AppLanguage.EN to "Managed persons"),
        "settings.managed_persons_desc" to mapOf(
            AppLanguage.ET to "Lisa isikuid, kelle sümptomite andmeid hallatakse kohalikult selles seadmes (nt. vanem pereliige ilma nutitelefonita). Neil ei pea olema rakendust.",
            AppLanguage.EN to "Add persons whose symptom data is managed locally on this device (e.g. an older family member without a smartphone). They don't need the app."
        ),
        "settings.add_person"        to mapOf(AppLanguage.ET to "Lisa isik",             AppLanguage.EN to "Add person"),
        "settings.no_managed"        to mapOf(AppLanguage.ET to "Ühtegi hallatavat isikut pole lisatud.", AppLanguage.EN to "No managed persons added."),
        "settings.linked_parents"    to mapOf(AppLanguage.ET to "Vanemad, kes näevad mu andmeid", AppLanguage.EN to "Parents who see my data"),
        "settings.no_linked_parents" to mapOf(AppLanguage.ET to "Ühtegi vanemat pole veel seotud.", AppLanguage.EN to "No parents linked yet."),
        "settings.linked_parent_label" to mapOf(AppLanguage.ET to "Vanem",                      AppLanguage.EN to "Parent"),
        "settings.language"          to mapOf(AppLanguage.ET to "Vaikimisi keel / Default language", AppLanguage.EN to "Default language / Vaikimisi keel"),
        "settings.lang.et"           to mapOf(AppLanguage.ET to "🇪🇪",                 AppLanguage.EN to "🇪🇪"),
        "settings.lang.en"           to mapOf(AppLanguage.ET to "🇬🇧",               AppLanguage.EN to "🇬🇧"),
        "settings.attribution"       to mapOf(AppLanguage.ET to "Andmed päritolu: ohuseire.ee/oie", AppLanguage.EN to "Data source: ohuseire.ee/oie"),
        "settings.link_child_title"  to mapOf(AppLanguage.ET to "Lisa laps",             AppLanguage.EN to "Add child"),
        "settings.link_child_prompt" to mapOf(AppLanguage.ET to "Sisesta lapse jagamiskood:", AppLanguage.EN to "Enter child's sharing code:"),
        "settings.link_btn"          to mapOf(AppLanguage.ET to "Seo",                   AppLanguage.EN to "Link"),
        "settings.update_child_link_title" to mapOf(AppLanguage.ET to "Uuenda seost?",   AppLanguage.EN to "Update relation?"),
        "settings.update_child_link_body" to mapOf(
            AppLanguage.ET to "{child} on juba seotud. Kas soovid seose andmeid uuendada?",
            AppLanguage.EN to "{child} is already linked. Do you want to update the relation details?"
        ),
        "settings.update_child_link_confirm" to mapOf(AppLanguage.ET to "Uuenda",        AppLanguage.EN to "Update"),
        "settings.add_managed_title" to mapOf(AppLanguage.ET to "Lisa hallatav isik",    AppLanguage.EN to "Add managed person"),
        "settings.edit_managed_title" to mapOf(AppLanguage.ET to "Muuda hallatavat isikut", AppLanguage.EN to "Edit managed person"),
        "settings.name_label"        to mapOf(AppLanguage.ET to "Nimi",                  AppLanguage.EN to "Name"),
        "settings.name_placeholder"  to mapOf(AppLanguage.ET to "nt. Isa",               AppLanguage.EN to "e.g. Dad"),
        "settings.choose_avatar"     to mapOf(AppLanguage.ET to "Vali avatar",           AppLanguage.EN to "Choose avatar"),
        "settings.sharing_code_label" to mapOf(AppLanguage.ET to "Jagamiskood",          AppLanguage.EN to "Sharing code"),
        "settings.sharing_code_desc" to mapOf(
            AppLanguage.ET to "Anna see kood vanemale. Kood on ühe kasutuse jaoks.",
            AppLanguage.EN to "Give this code to the parent. The code is for one-time use."
        ),
        "settings.copy_code"         to mapOf(AppLanguage.ET to "Kopeeri",               AppLanguage.EN to "Copy"),
        "settings.refresh_code"      to mapOf(AppLanguage.ET to "Uuenda",                AppLanguage.EN to "Refresh"),
        "settings.pairing_success"   to mapOf(AppLanguage.ET to "Vanem lisas sind!",     AppLanguage.EN to "Parent has added you!"),
        "settings.pairing_failed"    to mapOf(AppLanguage.ET to "Ühendamine ebaõnnestus. Kas soovid uut koodi?", AppLanguage.EN to "Connecting failed. Do you want a new code?"),
        "settings.pairing_expired"   to mapOf(AppLanguage.ET to "Kood on aegunud.",      AppLanguage.EN to "Code has expired."),
        "settings.pairing_generate_new" to mapOf(AppLanguage.ET to "Genereeri uus kood", AppLanguage.EN to "Generate new code"),
        "settings.managed_person_label" to mapOf(AppLanguage.ET to "Hallatav isik",      AppLanguage.EN to "Managed person"),
        "settings.remove"            to mapOf(AppLanguage.ET to "Eemalda",               AppLanguage.EN to "Remove"),
        "settings.ok"                to mapOf(AppLanguage.ET to "OK",                    AppLanguage.EN to "OK"),
        "settings.cancel"            to mapOf(AppLanguage.ET to "Tühista",               AppLanguage.EN to "Cancel"),

        "calendar.title"               to mapOf(AppLanguage.ET to "Päevik",               AppLanguage.EN to "Diary"),
        "calendar.collapse_header"     to mapOf(AppLanguage.ET to "Ahenda päis",          AppLanguage.EN to "Collapse header"),
        "calendar.expand_header"       to mapOf(AppLanguage.ET to "Laienda päis",         AppLanguage.EN to "Expand header"),
        "calendar.prev_month"          to mapOf(AppLanguage.ET to "Eelmine kuu",          AppLanguage.EN to "Previous month"),
        "calendar.next_month"          to mapOf(AppLanguage.ET to "Järgmine kuu",         AppLanguage.EN to "Next month"),
        "calendar.prev_year"           to mapOf(AppLanguage.ET to "Eelmine aasta",        AppLanguage.EN to "Previous year"),
        "calendar.next_year"           to mapOf(AppLanguage.ET to "Järgmine aasta",       AppLanguage.EN to "Next year"),
        "calendar.symptom_day"         to mapOf(AppLanguage.ET to "Enesetunne märkus",      AppLanguage.EN to "Well-being note"),
        "calendar.no_entry"            to mapOf(AppLanguage.ET to "Selle päeva kohta pole päevikukannet.", AppLanguage.EN to "No diary entry for this day."),
        "calendar.delete_confirm"      to mapOf(AppLanguage.ET to "Kustuta päevikukanne", AppLanguage.EN to "Delete diary entry"),
        "calendar.delete_confirm_body" to mapOf(
            AppLanguage.ET to "Kas oled kindel, et soovid selle päeva päevikukande kustutada?",
            AppLanguage.EN to "Are you sure you want to delete the diary entry for this day?"
        ),
        "calendar.delete"              to mapOf(AppLanguage.ET to "Kustuta",              AppLanguage.EN to "Delete"),
        "calendar.cancel"              to mapOf(AppLanguage.ET to "Tühista",              AppLanguage.EN to "Cancel"),
        "calendar.legend.symptom"      to mapOf(AppLanguage.ET to "Sümptomipäev",         AppLanguage.EN to "Symptom day"),
        "calendar.legend.oie_high"  to mapOf(AppLanguage.ET to "Kõrge õietolm",        AppLanguage.EN to "High oie"),
        "calendar.legend.oie_mod"   to mapOf(AppLanguage.ET to "Mõõdukas õietolm",     AppLanguage.EN to "Moderate oie"),
        "calendar.legend.medication"   to mapOf(AppLanguage.ET to "Ravim aktiivseks",     AppLanguage.EN to "Active medication"),

        "med.title"               to mapOf(AppLanguage.ET to "Ravimid",             AppLanguage.EN to "Medications"),
        "med.add"                 to mapOf(AppLanguage.ET to "Lisa ravim",          AppLanguage.EN to "Add medication"),
        "med.no_medications"      to mapOf(AppLanguage.ET to "Ravimeid pole lisatud.", AppLanguage.EN to "No medications added."),
        "med.active"              to mapOf(AppLanguage.ET to "Aktiivsed",           AppLanguage.EN to "Active"),
        "med.completed"           to mapOf(AppLanguage.ET to "Lõpetatud",          AppLanguage.EN to "Completed"),
        "med.planned"             to mapOf(AppLanguage.ET to "Planeeritud",         AppLanguage.EN to "Planned"),
        "med.delete_confirm"      to mapOf(AppLanguage.ET to "Kustuta ravim",       AppLanguage.EN to "Delete medication"),
        "med.delete_confirm_body" to mapOf(
            AppLanguage.ET to "Kas oled kindel, et soovid selle ravimi kustutada?",
            AppLanguage.EN to "Are you sure you want to delete this medication?"
        ),
        "med.delete"              to mapOf(AppLanguage.ET to "Kustuta",             AppLanguage.EN to "Delete"),
        "med.cancel"              to mapOf(AppLanguage.ET to "Tühista",             AppLanguage.EN to "Cancel"),
        "med.ongoing"             to mapOf(AppLanguage.ET to "Jätkuv",             AppLanguage.EN to "Ongoing"),
        "med.reminder"            to mapOf(AppLanguage.ET to "Meeldetuletus",       AppLanguage.EN to "Reminder"),
        "med.start_date"          to mapOf(AppLanguage.ET to "Alguskuupäev",        AppLanguage.EN to "Start date"),
        "med.end_date"            to mapOf(AppLanguage.ET to "Lõppkuupäev",         AppLanguage.EN to "End date"),
        "med.reminder_time"       to mapOf(AppLanguage.ET to "Meeldetuletuse aeg",  AppLanguage.EN to "Reminder time"),
        "med.save"                to mapOf(AppLanguage.ET to "Salvesta",            AppLanguage.EN to "Save"),
        "med.cancel_btn"          to mapOf(AppLanguage.ET to "Tühista",             AppLanguage.EN to "Cancel"),
        "med.notification_title"  to mapOf(AppLanguage.ET to "Ravimi meeldetuletus", AppLanguage.EN to "Medication reminder"),
        "med.notification_text"   to mapOf(AppLanguage.ET to "Aeg võtta",           AppLanguage.EN to "Time to take"),

        "entry.title"            to mapOf(AppLanguage.ET to "Päevikusissekanne",   AppLanguage.EN to "Diary entry"),
        "entry.close"            to mapOf(AppLanguage.ET to "Sulge",               AppLanguage.EN to "Close"),
        "entry.time_period"      to mapOf(AppLanguage.ET to "Ajavahemik",          AppLanguage.EN to "Time period"),
        "entry.hour_label"       to mapOf(AppLanguage.ET to "Tund:",               AppLanguage.EN to "Hour:"),
        "entry.overall_severity" to mapOf(AppLanguage.ET to "Üldine tugevus",     AppLanguage.EN to "Overall severity"),
        "entry.notes"            to mapOf(AppLanguage.ET to "Märkmed",             AppLanguage.EN to "Notes"),
        "entry.notes_placeholder" to mapOf(AppLanguage.ET to "Vabatekst…",        AppLanguage.EN to "Free text…"),
        "entry.save"             to mapOf(AppLanguage.ET to "Salvesta",            AppLanguage.EN to "Save"),
        "entry.delete"           to mapOf(AppLanguage.ET to "Kustuta",             AppLanguage.EN to "Delete"),
        "entry.no_active_meds"   to mapOf(AppLanguage.ET to "Selle päeva jaoks pole aktiivseid ravimeid.", AppLanguage.EN to "No active medications for this day."),
        "entry.quick_marks"      to mapOf(AppLanguage.ET to "Kiirmärgised",        AppLanguage.EN to "Quick marks"),
        "entry.no_quick_marks"   to mapOf(AppLanguage.ET to "Selle päeva kiirmärgiseid pole.", AppLanguage.EN to "No quick marks for this day."),
        "entry.add_quick_mark"   to mapOf(AppLanguage.ET to "Lisa kiirmärgis",     AppLanguage.EN to "Add quick mark"),
        "entry.oie_today"     to mapOf(AppLanguage.ET to "Õietolm sel päeval", AppLanguage.EN to "Oie today"),
        "entry.medications"      to mapOf(AppLanguage.ET to "Ravimid",             AppLanguage.EN to "Medications"),

        "symptom.title"        to mapOf(AppLanguage.ET to "Sümptomid",           AppLanguage.EN to "Symptoms"),
        "symptom.add_custom"   to mapOf(AppLanguage.ET to "Lisa uus sümptom",     AppLanguage.EN to "Add custom symptom"),
        "symptom.add_dialog"   to mapOf(AppLanguage.ET to "Lisa sümptom",         AppLanguage.EN to "Add symptom"),
        "symptom.edit_dialog"  to mapOf(AppLanguage.ET to "Muuda sümptomit",      AppLanguage.EN to "Edit symptom"),
        "symptom.name_label"   to mapOf(AppLanguage.ET to "Nimi",                 AppLanguage.EN to "Name"),
        "symptom.icon_label"   to mapOf(AppLanguage.ET to "Ikoon",                AppLanguage.EN to "Icon"),
        "symptom.choose_emoji" to mapOf(AppLanguage.ET to "Vali emoji",           AppLanguage.EN to "Choose emoji"),
        "symptom.delete"       to mapOf(AppLanguage.ET to "Kustuta sümptom",      AppLanguage.EN to "Delete symptom"),
        "symptom.save"         to mapOf(AppLanguage.ET to "Salvesta",             AppLanguage.EN to "Save"),
        "symptom.cancel"       to mapOf(AppLanguage.ET to "Tühista",              AppLanguage.EN to "Cancel"),

        "symptom.name.sneezing"       to mapOf(AppLanguage.ET to "Aevastamine",         AppLanguage.EN to "Sneezing"),
        "symptom.name.runny_nose"     to mapOf(AppLanguage.ET to "Nohu",                AppLanguage.EN to "Runny nose"),
        "symptom.name.itching"        to mapOf(AppLanguage.ET to "Sügelus",             AppLanguage.EN to "Itching"),
        "symptom.name.cough"          to mapOf(AppLanguage.ET to "Köha",                AppLanguage.EN to "Cough"),
        "symptom.name.eye_redness"    to mapOf(AppLanguage.ET to "Silmade punetus",     AppLanguage.EN to "Eye redness"),
        "symptom.name.rash"           to mapOf(AppLanguage.ET to "Lööve",               AppLanguage.EN to "Rash"),
        "symptom.name.breathing"      to mapOf(AppLanguage.ET to "Hingamisraskused",    AppLanguage.EN to "Breathing difficulties"),
        "symptom.name.headache"       to mapOf(AppLanguage.ET to "Peavalu",             AppLanguage.EN to "Headache"),
        "symptom.name.fatigue"        to mapOf(AppLanguage.ET to "Väsimus",             AppLanguage.EN to "Fatigue"),
        "symptom.name.throat_itching" to mapOf(AppLanguage.ET to "Kurgu sügelus",       AppLanguage.EN to "Throat itching"),
        "symptom.name.nasal_congestion" to mapOf(AppLanguage.ET to "Nina ummistus",     AppLanguage.EN to "Nasal congestion"),
        "symptom.name.watery_eyes"    to mapOf(AppLanguage.ET to "Pisaravool",          AppLanguage.EN to "Watery eyes"),
        "symptom.name.inflammatory_nose" to mapOf(AppLanguage.ET to "Põletikuline nohu", AppLanguage.EN to "Inflammatory runny nose"),
        "symptom.name.nosebleed"         to mapOf(AppLanguage.ET to "Ninaverejooks",      AppLanguage.EN to "Nosebleed"),
        "symptom.name.fever"             to mapOf(AppLanguage.ET to "Palavik",           AppLanguage.EN to "Fever"),

        "analysis.title"         to mapOf(AppLanguage.ET to "Analüüs",            AppLanguage.EN to "Analysis"),
        "analysis.graph"         to mapOf(AppLanguage.ET to "Graafik",             AppLanguage.EN to "Graph"),
        "analysis.table"         to mapOf(AppLanguage.ET to "Tabel",              AppLanguage.EN to "Table"),
        "analysis.date_range"    to mapOf(AppLanguage.ET to "Ajavahemik",         AppLanguage.EN to "Time period"),
        "analysis.start_date"    to mapOf(AppLanguage.ET to "Alguskuupäev",       AppLanguage.EN to "Start date"),
        "analysis.end_date"      to mapOf(AppLanguage.ET to "Lõppkuupäev",        AppLanguage.EN to "End date"),
        "analysis.export"        to mapOf(AppLanguage.ET to "Ekspordi",           AppLanguage.EN to "Export"),
        "analysis.no_data"       to mapOf(AppLanguage.ET to "Andmeid pole",       AppLanguage.EN to "No data"),
        "analysis.data_not_available" to mapOf(AppLanguage.ET to "Andmete vaade pole saadaval", AppLanguage.EN to "Data view not available"),
        "analysis.collapse_header" to mapOf(AppLanguage.ET to "Ahenda päis",      AppLanguage.EN to "Collapse header"),
        "analysis.expand_header"   to mapOf(AppLanguage.ET to "Laienda päis",     AppLanguage.EN to "Expand header"),
        "analysis.hide_filters"    to mapOf(AppLanguage.ET to "Peida filtrid",    AppLanguage.EN to "Hide filters"),
        "analysis.show_filters"    to mapOf(AppLanguage.ET to "Näita filtreid",   AppLanguage.EN to "Show filters"),
        "analysis.filter_title"    to mapOf(AppLanguage.ET to "Filtrid",          AppLanguage.EN to "Filters"),
        "analysis.prognosed_label" to mapOf(AppLanguage.ET to "Prognoositud",    AppLanguage.EN to "Prognosed"),
        "analysis.allergies_header" to mapOf(AppLanguage.ET to "Allergiad", AppLanguage.EN to "Allergies"),

        "filter.sort"         to mapOf(AppLanguage.ET to "Järjesta:",              AppLanguage.EN to "Sort:"),

        "child_filter.own"    to mapOf(AppLanguage.ET to "Minu andmed",            AppLanguage.EN to "My data"),
        "context.person"      to mapOf(AppLanguage.ET to "Isik",                   AppLanguage.EN to "Person"),
        "context.period"      to mapOf(AppLanguage.ET to "Periood",                AppLanguage.EN to "Period"),
        "context.place"       to mapOf(AppLanguage.ET to "Koht",                   AppLanguage.EN to "Place"),
        "context.edit"        to mapOf(AppLanguage.ET to "Muuda",                  AppLanguage.EN to "Edit"),
        "context.managed"     to mapOf(AppLanguage.ET to "hallatav",               AppLanguage.EN to "managed"),
        "context.linked"      to mapOf(AppLanguage.ET to "jagatud",                AppLanguage.EN to "linked"),
        "context.no_period"   to mapOf(AppLanguage.ET to "Periood valimata",       AppLanguage.EN to "No period selected"),
        "context.summary_cd"  to mapOf(AppLanguage.ET to "Aktiivne kontekst",      AppLanguage.EN to "Active context"),

        "quickmark.title"     to mapOf(AppLanguage.ET to "Vali kiirmärgis",        AppLanguage.EN to "Choose quick mark"),
        "quickmark.time"      to mapOf(AppLanguage.ET to "Aeg",                    AppLanguage.EN to "Time"),
        "quickmark.cancel"    to mapOf(AppLanguage.ET to "Tühista",                AppLanguage.EN to "Cancel"),

        "analysis.all_indicators"       to mapOf(AppLanguage.ET to "Kõik indikaatorid",  AppLanguage.EN to "All indicators"),
        "analysis.quick_mark_header"    to mapOf(AppLanguage.ET to "✕ Enesetunne",          AppLanguage.EN to "✕ Well-being"),
        "analysis.select_all"     to mapOf(AppLanguage.ET to "Vali kõik",           AppLanguage.EN to "Select all"),
        "analysis.deselect_all"   to mapOf(AppLanguage.ET to "Eemalda kõik",        AppLanguage.EN to "Deselect all"),
        "analysis.sum_total"      to mapOf(AppLanguage.ET to "∑ Kokku",             AppLanguage.EN to "∑ Total"),
        "analysis.no_data_period" to mapOf(AppLanguage.ET to "Valitud perioodil pole andmeid", AppLanguage.EN to "No data for the selected period"),
        "analysis.zoom_out"       to mapOf(AppLanguage.ET to "Vähenda",             AppLanguage.EN to "Zoom out"),
        "analysis.zoom_in"        to mapOf(AppLanguage.ET to "Suurenda",            AppLanguage.EN to "Zoom in"),
        "analysis.csv_subject"    to mapOf(AppLanguage.ET to "Õietolmu andmed",     AppLanguage.EN to "Oie data"),
        "analysis.csv_export"     to mapOf(AppLanguage.ET to "Ekspordi CSV",        AppLanguage.EN to "Export CSV"),
        "analysis.csv_failed"     to mapOf(AppLanguage.ET to "CSV eksport ebaõnnestus", AppLanguage.EN to "CSV export failed"),
        "analysis.csv_chooser"    to mapOf(AppLanguage.ET to "Ekspordi CSV",        AppLanguage.EN to "Export CSV"),
        "analysis.export_setup_title" to mapOf(AppLanguage.ET to "Ekspordi arsti jaoks", AppLanguage.EN to "Export for doctor"),
        "analysis.export_privacy"  to mapOf(AppLanguage.ET to "Fail sisaldab valitud inimeste tervise- ja ravimiandmeid. Salvesta või jaga seda ainult usaldusväärsesse kohta.", AppLanguage.EN to "This file contains selected people's health and medication data. Save or share it only to a trusted place."),
        "analysis.export_preview_cd" to mapOf(AppLanguage.ET to "Ekspordi eelvaade", AppLanguage.EN to "Export preview"),
        "analysis.export_groups"   to mapOf(AppLanguage.ET to "Andmerühmad",        AppLanguage.EN to "Data groups"),
        "analysis.export_filename" to mapOf(AppLanguage.ET to "Failinimi",          AppLanguage.EN to "Filename"),
        "analysis.export_save"     to mapOf(AppLanguage.ET to "Salvesta / laadi alla", AppLanguage.EN to "Save / download"),
        "analysis.export_share"    to mapOf(AppLanguage.ET to "Jaga",               AppLanguage.EN to "Share"),
        "analysis.export_save_cd"  to mapOf(AppLanguage.ET to "Salvesta CSV fail seadmesse", AppLanguage.EN to "Save CSV file to device"),
        "analysis.export_share_cd" to mapOf(AppLanguage.ET to "Jaga CSV faili teise rakendusse", AppLanguage.EN to "Share CSV file to another app"),
        "analysis.export_save_success" to mapOf(AppLanguage.ET to "CSV salvestatud", AppLanguage.EN to "CSV saved"),
        "analysis.export_save_cancelled" to mapOf(AppLanguage.ET to "Salvestamine tühistatud", AppLanguage.EN to "Save cancelled"),
        "analysis.export_save_failed" to mapOf(AppLanguage.ET to "CSV salvestamine ebaõnnestus", AppLanguage.EN to "CSV save failed"),
        "analysis.export_share_started" to mapOf(AppLanguage.ET to "Jaga CSV-d", AppLanguage.EN to "Sharing CSV"),
        "analysis.export_share_failed" to mapOf(AppLanguage.ET to "CSV jagamine ebaõnnestus", AppLanguage.EN to "CSV share failed"),
        "analysis.export_show_advanced" to mapOf(AppLanguage.ET to "Vali mitu inimest", AppLanguage.EN to "Select multiple people"),
        "analysis.export_hide_advanced" to mapOf(AppLanguage.ET to "Peida mitme inimese valik", AppLanguage.EN to "Hide multi-person selection"),
        "analysis.export_active_person" to mapOf(AppLanguage.ET to "aktiivne", AppLanguage.EN to "active"),
        "analysis.export_group_oie" to mapOf(AppLanguage.ET to "õietolm", AppLanguage.EN to "oie"),
        "analysis.export_group_health" to mapOf(AppLanguage.ET to "sümptomid ja allergeenid", AppLanguage.EN to "symptoms and allergens"),
        "analysis.export_group_med_periods" to mapOf(AppLanguage.ET to "ravimiperioodid", AppLanguage.EN to "medication periods"),
        "analysis.export_group_med_taken" to mapOf(AppLanguage.ET to "ravimi võtmise logid", AppLanguage.EN to "medication taken logs"),
        "analysis.data_tab" to mapOf(AppLanguage.ET to "Andmed", AppLanguage.EN to "Data"),
        "analysis.correlation_tab" to mapOf(AppLanguage.ET to "Korrelatsioon", AppLanguage.EN to "Correlation"),
        "analysis.trends_tab" to mapOf(AppLanguage.ET to "Trendid", AppLanguage.EN to "Trends"),
        "analysis.table_tab" to mapOf(AppLanguage.ET to "Tabel", AppLanguage.EN to "Table"),
        "analysis.overlaps_tab" to mapOf(AppLanguage.ET to "Kattuvused", AppLanguage.EN to "Overlaps"),
        "analysis.oie_impact" to mapOf(AppLanguage.ET to "Sümptomid õietolmu päevadel", AppLanguage.EN to "Symptoms on oie days"),
        "analysis.wellbeing_impact" to mapOf(AppLanguage.ET to "Enesetunne õietolmu päevadel", AppLanguage.EN to "Well-being on oie days"),
        "analysis.symptom_oie.no_positive_values" to mapOf(
            AppLanguage.ET to "Positiivseid mõõdetud õietolmuväärtusi pole",
            AppLanguage.EN to "No positive measured oie values"
        ),
        "analysis.symptom_oie.accessibility" to mapOf(
            AppLanguage.ET to "{symptom}: {oie}, keskmine mõõdetud väärtus {value} {unit}",
            AppLanguage.EN to "{symptom}: {oie}, average measured value {value} {unit}"
        ),
        "analysis.dominant_trigger" to mapOf(AppLanguage.ET to "Peamine seos", AppLanguage.EN to "Main correlation"),
        "analysis.several_factors" to mapOf(AppLanguage.ET to "Mitmed tegurid", AppLanguage.EN to "Several factors"),
        "analysis.day_count" to mapOf(AppLanguage.ET to "{count}", AppLanguage.EN to "{count}"),
        "analysis.strength" to mapOf(AppLanguage.ET to "Tugevus", AppLanguage.EN to "Strength"),
        "analysis.none" to mapOf(AppLanguage.ET to "Puudub", AppLanguage.EN to "None"),
        "analysis.dominant_trigger_format" to mapOf(
            AppLanguage.ET to "{label}: {value}",
            AppLanguage.EN to "{label}: {value}"
        ),
        "analysis.count_with_breakdown" to mapOf(
            AppLanguage.ET to "{total} korda: {medicated} ravimiga, {nonMedicated} ravimita",
            AppLanguage.EN to "{total} times: {medicated} with medication, {nonMedicated} without"
        ),
        "analysis.exposure_info" to mapOf(
            AppLanguage.ET to "{exposed} korda mõõdetud",
            AppLanguage.EN to "{exposed} times measured"
        ),
        "analysis.accessibility.medicated_count" to mapOf(
            AppLanguage.ET to "{count} ravimiga",
            AppLanguage.EN to "{count} with medication"
        ),
        "analysis.no_symptoms_logged" to mapOf(
            AppLanguage.ET to "Sümptomeid pole märgitud",
            AppLanguage.EN to "No symptoms logged"
        ),
        "analysis.no_medication_logged" to mapOf(
            AppLanguage.ET to "Ravimeid pole märgitud",
            AppLanguage.EN to "No medication logged"
        ),
        "analysis.disclaimer" to mapOf(
            AppLanguage.ET to "Tulemused on personaalseks jälgimiseks",
            AppLanguage.EN to "Results are for personal tracking"
        ),
        "analysis.symptoms_and_wellbeing" to mapOf(AppLanguage.ET to "Sümptomid ja enesetunne", AppLanguage.EN to "Symptoms and well-being"),
        "analysis.color_legend.title" to mapOf(AppLanguage.ET to "Värvide tähendus", AppLanguage.EN to "Meaning of colors"),
        "analysis.color_legend.desc"  to mapOf(
            AppLanguage.ET to "Väärtus näitab positiivsete päevaste mõõtmiste keskmist kontsentratsiooni märkimise päevadel:",
            AppLanguage.EN to "The value is the average concentration across positive daily measurements on recorded days:"
        ),
        "analysis.color_legend.low"   to mapOf(AppLanguage.ET to "Madal kontsentratsioon (kuni 10 tk/m³)", AppLanguage.EN to "Low concentration (up to 10 grains/m³)"),
        "analysis.color_legend.mod"   to mapOf(AppLanguage.ET to "Mõõdukas kontsentratsioon (10–100 tk/m³)", AppLanguage.EN to "Moderate concentration (10–100 grains/m³)"),
        "analysis.color_legend.high"  to mapOf(AppLanguage.ET to "Kõrge kontsentratsioon (> 100 tk/m³)", AppLanguage.EN to "High concentration (> 100 grains/m³)"),
        "analysis.color_legend.very_high" to mapOf(AppLanguage.ET to "Väga kõrge kontsentratsioon (> 500 tk/m³)", AppLanguage.EN to "Very high concentration (> 500 grains/m³)"),

        "chart.symptom_day_mild"   to mapOf(AppLanguage.ET to "Sümptomipäev (kerge)", AppLanguage.EN to "Symptom day (mild)"),
        "chart.symptom_day_severe" to mapOf(AppLanguage.ET to "Sümptomipäev (tugev)", AppLanguage.EN to "Symptom day (severe)"),
        "chart.severity_mild"      to mapOf(AppLanguage.ET to "Kerge (0–3)",          AppLanguage.EN to "Mild (0–3)"),
        "chart.severity_moderate"  to mapOf(AppLanguage.ET to "Mõõdukas (4–6)",       AppLanguage.EN to "Moderate (4–6)"),
        "chart.severity_severe"    to mapOf(AppLanguage.ET to "Tugev (7–10)",         AppLanguage.EN to "Severe (7–10)"),
        "chart.quick_mark"         to mapOf(AppLanguage.ET to "Enesetunne",            AppLanguage.EN to "Well-being"),

        "calendar.legend.diary_entry" to mapOf(AppLanguage.ET to "Päevikusissekanne",  AppLanguage.EN to "Diary entry"),
        "calendar.legend.oie_low"  to mapOf(AppLanguage.ET to "Madal õietolm",      AppLanguage.EN to "Low oie"),
        "calendar.legend.oie"      to mapOf(AppLanguage.ET to "Õietolm",            AppLanguage.EN to "Oie"),
        "calendar.symptom_day_legend" to mapOf(AppLanguage.ET to "Enesetunde märge",    AppLanguage.EN to "Well-being mark"),
        "calendar.med_active_legend"  to mapOf(AppLanguage.ET to "Ravim (aktiivne)",   AppLanguage.EN to "Medication (active)"),
        "calendar.med_planned_legend" to mapOf(AppLanguage.ET to "Ravim (planeeritud)", AppLanguage.EN to "Medication (planned)"),

        "med.add_course"             to mapOf(AppLanguage.ET to "+ Lisa ravimikuur",   AppLanguage.EN to "+ Add medication course"),
        "med.unknown"                to mapOf(AppLanguage.ET to "Tundmatu ravim",      AppLanguage.EN to "Unknown medication"),
        "med.unknown_short"          to mapOf(AppLanguage.ET to "Tundmatu",            AppLanguage.EN to "Unknown"),
        "med.reminder_active"        to mapOf(AppLanguage.ET to "Meeldetuletus aktiivne", AppLanguage.EN to "Reminder active"),
        "med.taken_today"            to mapOf(AppLanguage.ET to "✓ Võetud täna",      AppLanguage.EN to "✓ Taken today"),
        "med.taken"                  to mapOf(AppLanguage.ET to "✓ Võetud",           AppLanguage.EN to "✓ Taken"),
        "med.mark_taken"             to mapOf(AppLanguage.ET to "Märgi võetuks",      AppLanguage.EN to "Mark as taken"),
        "med.undo_taken"             to mapOf(AppLanguage.ET to "Tühista",            AppLanguage.EN to "Undo"),
        "med.delete_course_title"    to mapOf(AppLanguage.ET to "Kustuta ravimikuur?",     AppLanguage.EN to "Delete medication course?"),
        "med.delete_course_confirm"  to mapOf(AppLanguage.ET to "Kustuta ravimikuur",      AppLanguage.EN to "Delete medication course"),
        "med.manage_courses"         to mapOf(AppLanguage.ET to "Halda võtmisi ja kuure",  AppLanguage.EN to "Manage doses and courses"),
        "med.manage_doses"           to mapOf(AppLanguage.ET to "Halda võtmisi",           AppLanguage.EN to "Manage doses"),
        "med.no_local_courses"       to mapOf(AppLanguage.ET to "Kohalikke ravimikuure pole.", AppLanguage.EN to "No local medication courses."),
        "med.delete_all_month_doses" to mapOf(AppLanguage.ET to "Kustuta kõik kuu võtmised", AppLanguage.EN to "Delete all doses for the month"),
        "med.delete_all"             to mapOf(AppLanguage.ET to "Kustuta kõik",        AppLanguage.EN to "Delete all"),
        "med.delete_course_btn"      to mapOf(AppLanguage.ET to "Kustuta ravimikuur",  AppLanguage.EN to "Delete medication course"),
        "med.add_new_course"         to mapOf(AppLanguage.ET to "+ Lisa ravimikuur",   AppLanguage.EN to "+ Add medication course"),

        "med.picker.edit_title"        to mapOf(AppLanguage.ET to "Muuda ravimikuuri",      AppLanguage.EN to "Edit medication course"),
        "med.picker.add_title"         to mapOf(AppLanguage.ET to "Lisa ravimikuur",        AppLanguage.EN to "Add medication course"),
        "med.picker.medication"        to mapOf(AppLanguage.ET to "Ravim",                  AppLanguage.EN to "Medication"),
        "med.picker.period"            to mapOf(AppLanguage.ET to "Periood",                AppLanguage.EN to "Period"),
        "med.picker.single_day"        to mapOf(AppLanguage.ET to "Ühekordne ravim",        AppLanguage.EN to "Single-day medication"),
        "med.picker.start_label"       to mapOf(AppLanguage.ET to "Algus (pp.kk.aaaa)",     AppLanguage.EN to "Start (dd.mm.yyyy)"),
        "med.picker.end_label"         to mapOf(AppLanguage.ET to "Lõpp (vabatahtlik, pp.kk.aaaa)", AppLanguage.EN to "End (optional, dd.mm.yyyy)"),
        "med.picker.pick_date"         to mapOf(AppLanguage.ET to "Vali kuupäev",           AppLanguage.EN to "Pick date"),
        "med.picker.status"            to mapOf(AppLanguage.ET to "Olek",                   AppLanguage.EN to "Status"),
        "med.picker.schedule"          to mapOf(AppLanguage.ET to "Graafik",                AppLanguage.EN to "Schedule"),
        "med.picker.frequency"         to mapOf(AppLanguage.ET to "Sagedus",                AppLanguage.EN to "Frequency"),
        "med.picker.freq_daily"        to mapOf(AppLanguage.ET to "Iga päev",               AppLanguage.EN to "Daily"),
        "med.picker.freq_every_2nd"    to mapOf(AppLanguage.ET to "Ülepäeviti",             AppLanguage.EN to "Every 2nd day"),
        "med.picker.freq_every_n"      to mapOf(AppLanguage.ET to "Iga {n} päeva järel",    AppLanguage.EN to "Every {n} days"),
        "med.picker.monthly_day"       to mapOf(AppLanguage.ET to "Päev kuus",              AppLanguage.EN to "Day of month"),
        "med.picker.reminder"          to mapOf(AppLanguage.ET to "Meeldetuletus",          AppLanguage.EN to "Reminder"),
        "med.picker.enable_reminder"   to mapOf(AppLanguage.ET to "Luba meeldetuletus",     AppLanguage.EN to "Enable reminder"),
        "med.picker.time_label"        to mapOf(AppLanguage.ET to "Kellaaeg (HH:mm)",       AppLanguage.EN to "Time (HH:mm)"),
        "med.picker.interval_label"    to mapOf(AppLanguage.ET to "Iga N päev",             AppLanguage.EN to "Every N days"),
        "med.picker.select_weekdays"   to mapOf(AppLanguage.ET to "Vali nädalapäev(ad)",    AppLanguage.EN to "Select weekday(s)"),
        "med.picker.at_time"           to mapOf(AppLanguage.ET to "kell",                   AppLanguage.EN to "at"),
        "med.picker.notes"             to mapOf(AppLanguage.ET to "Märkmed (valikuline)",   AppLanguage.EN to "Notes (optional)"),
        "med.picker.notes_placeholder" to mapOf(AppLanguage.ET to "nt. 10mg, 1 tablett…",  AppLanguage.EN to "e.g. 10mg, 1 tablet…"),
        "med.picker.add_new"           to mapOf(AppLanguage.ET to "Lisa uus",               AppLanguage.EN to "Add new"),

        "med.custom.title"        to mapOf(AppLanguage.ET to "Lisa uus ravim",        AppLanguage.EN to "Add new medication"),
        "med.custom.name_label"   to mapOf(AppLanguage.ET to "Ravimi nimi",           AppLanguage.EN to "Medication name"),
        "med.custom.dosage_label" to mapOf(AppLanguage.ET to "Annus (vabatahtlik)",   AppLanguage.EN to "Dosage (optional)"),
        "med.custom.category"     to mapOf(AppLanguage.ET to "Kategooria",            AppLanguage.EN to "Category"),

        "symptom.add_new"      to mapOf(AppLanguage.ET to "+ Lisa sümptom",     AppLanguage.EN to "+ Add symptom"),
        "symptom.dialog_title" to mapOf(AppLanguage.ET to "Lisa uus sümptom",   AppLanguage.EN to "Add new symptom"),
        "symptom.icon_input"   to mapOf(AppLanguage.ET to "Ikoon (emoji)",       AppLanguage.EN to "Icon (emoji)"),

        "quickmark.add_title"    to mapOf(AppLanguage.ET to "Lisa kiirmärgis",   AppLanguage.EN to "Add quick mark"),
        "quickmark.time_period"  to mapOf(AppLanguage.ET to "Ajavahemik",        AppLanguage.EN to "Time period"),
        "quickmark.choose_mark"  to mapOf(AppLanguage.ET to "Vali märgis",       AppLanguage.EN to "Choose mark"),
        "quickmark.add_custom"   to mapOf(AppLanguage.ET to "Lisa oma",          AppLanguage.EN to "Add custom"),
        "quickmark.custom_title" to mapOf(AppLanguage.ET to "Lisa oma märgis",   AppLanguage.EN to "Add custom mark"),
        "quickmark.custom_hint"  to mapOf(AppLanguage.ET to "Sisesta emoji (kopeerige kleepimine on OK):", AppLanguage.EN to "Enter emoji (copy-paste is OK):"),

        "stats.period_summary" to mapOf(AppLanguage.ET to "Perioodi kokkuvõte", AppLanguage.EN to "Period summary"),
        "stats.dominant"       to mapOf(AppLanguage.ET to "Domineeriv",         AppLanguage.EN to "Dominant"),
        "stats.peak_value"     to mapOf(AppLanguage.ET to "Tippväärtus",        AppLanguage.EN to "Peak value"),
        "stats.active_count"   to mapOf(AppLanguage.ET to "Aktiivsed",          AppLanguage.EN to "Active"),
        "stats.peak_date"      to mapOf(AppLanguage.ET to "Tipp kuupäev",       AppLanguage.EN to "Peak date"),
        "stats.rising"         to mapOf(AppLanguage.ET to "Tõusutrendis",       AppLanguage.EN to "Rising trend"),
        "stats.species"        to mapOf(AppLanguage.ET to "liik",               AppLanguage.EN to "species"),

        "notif.med_channel_name" to mapOf(AppLanguage.ET to "Ravimi meeldetuletused",    AppLanguage.EN to "Medication reminders"),
        "notif.med_channel_desc" to mapOf(AppLanguage.ET to "Meeldetuletused planeeritud ravimite võtmiseks", AppLanguage.EN to "Reminders for scheduled medications"),
        "notif.med_default_name" to mapOf(AppLanguage.ET to "Ravim",              AppLanguage.EN to "Medication"),
        "notif.med_body_default" to mapOf(AppLanguage.ET to "Aeg ravimit võtta",  AppLanguage.EN to "Time to take medication"),
        "notif.med_taken_btn"    to mapOf(AppLanguage.ET to "Võetud",             AppLanguage.EN to "Taken"),

        "csv.date_header"        to mapOf(AppLanguage.ET to "Kuupäev",    AppLanguage.EN to "Date"),
        "csv.symptom_header"     to mapOf(AppLanguage.ET to "Sümptom",    AppLanguage.EN to "Symptom"),
        "csv.medication_header"  to mapOf(AppLanguage.ET to "Ravim",      AppLanguage.EN to "Medication"),
        "csv.medication_periods_header" to mapOf(AppLanguage.ET to "Ravimiperioodid", AppLanguage.EN to "Medication periods"),
        "csv.medication_taken_header" to mapOf(AppLanguage.ET to "Ravim võetud", AppLanguage.EN to "Medication taken"),
        "csv.enesetunne_header"  to mapOf(AppLanguage.ET to "Enesetunne", AppLanguage.EN to "Well-being"),
        "csv.allergens_header"   to mapOf(AppLanguage.ET to "Allergeenid", AppLanguage.EN to "Allergens"),
        "csv.symptoms_detail_header" to mapOf(AppLanguage.ET to "Sümptomid", AppLanguage.EN to "Symptoms"),
        "csv.station_header"     to mapOf(AppLanguage.ET to "Jaam",       AppLanguage.EN to "Station"),
        "csv.ongoing"            to mapOf(AppLanguage.ET to "kestev",     AppLanguage.EN to "ongoing"),
        "csv.yes"                to mapOf(AppLanguage.ET to "Jah",        AppLanguage.EN to "Yes"),
        "csv.no"                 to mapOf(AppLanguage.ET to "Ei",         AppLanguage.EN to "No"),

        "oie.all_symptoms"        to mapOf(AppLanguage.ET to "Kõik",              AppLanguage.EN to "All"),
        "oie.monitored_symptom"   to mapOf(AppLanguage.ET to "Jälgitav sümptom",  AppLanguage.EN to "Monitored symptom"),
        "oie.wellbeing_default"   to mapOf(AppLanguage.ET to "Enesetunne",        AppLanguage.EN to "Well-being"),

        "month.full.1"  to mapOf(AppLanguage.ET to "jaanuar",   AppLanguage.EN to "January"),
        "month.full.2"  to mapOf(AppLanguage.ET to "veebruar",  AppLanguage.EN to "February"),
        "month.full.3"  to mapOf(AppLanguage.ET to "märts",     AppLanguage.EN to "March"),
        "month.full.4"  to mapOf(AppLanguage.ET to "aprill",    AppLanguage.EN to "April"),
        "month.full.5"  to mapOf(AppLanguage.ET to "mai",       AppLanguage.EN to "May"),
        "month.full.6"  to mapOf(AppLanguage.ET to "juuni",     AppLanguage.EN to "June"),
        "month.full.7"  to mapOf(AppLanguage.ET to "juuli",     AppLanguage.EN to "July"),
        "month.full.8"  to mapOf(AppLanguage.ET to "august",    AppLanguage.EN to "August"),
        "month.full.9"  to mapOf(AppLanguage.ET to "september", AppLanguage.EN to "September"),
        "month.full.10" to mapOf(AppLanguage.ET to "oktoober",  AppLanguage.EN to "October"),
        "month.full.11" to mapOf(AppLanguage.ET to "november",  AppLanguage.EN to "November"),
        "month.full.12" to mapOf(AppLanguage.ET to "detsember", AppLanguage.EN to "December"),

        "symmark.save"        to mapOf(AppLanguage.ET to "Salvesta",               AppLanguage.EN to "Save"),
        "symmark.edit"        to mapOf(AppLanguage.ET to "Muuda",                  AppLanguage.EN to "Edit"),
        "symmark.delete"      to mapOf(AppLanguage.ET to "Kustuta",                AppLanguage.EN to "Delete"),
        "symmark.cancel"      to mapOf(AppLanguage.ET to "Tühista",                AppLanguage.EN to "Cancel"),

        "action.ok"           to mapOf(AppLanguage.ET to "OK",                     AppLanguage.EN to "OK"),
        "action.cancel"       to mapOf(AppLanguage.ET to "Tühista",                AppLanguage.EN to "Cancel"),
        "action.save"         to mapOf(AppLanguage.ET to "Salvesta",               AppLanguage.EN to "Save"),
        "action.delete"       to mapOf(AppLanguage.ET to "Kustuta",                AppLanguage.EN to "Delete"),
        "action.edit"         to mapOf(AppLanguage.ET to "Muuda",                  AppLanguage.EN to "Edit"),
        "action.add"          to mapOf(AppLanguage.ET to "Lisa",                   AppLanguage.EN to "Add"),
        "action.close"        to mapOf(AppLanguage.ET to "Sulge",                  AppLanguage.EN to "Close"),
        "action.copy"         to mapOf(AppLanguage.ET to "Kopeeri",                AppLanguage.EN to "Copy"),
        "action.refresh"      to mapOf(AppLanguage.ET to "Uuenda",                 AppLanguage.EN to "Refresh"),
        "action.search"       to mapOf(AppLanguage.ET to "Otsi",                   AppLanguage.EN to "Search"),
        "action.remove"       to mapOf(AppLanguage.ET to "Eemalda",                AppLanguage.EN to "Remove"),
        "action.change_language" to mapOf(AppLanguage.ET to "Muuda keelt", AppLanguage.EN to "Change language"),

        "settings.role.change_btn"     to mapOf(AppLanguage.ET to "Muuda rolli vanemaks", AppLanguage.EN to "Change role to Parent"),
        "settings.role.request_sent"   to mapOf(AppLanguage.ET to "Taotlus saadetud",      AppLanguage.EN to "Request sent"),
        "settings.role.pending"        to mapOf(AppLanguage.ET to "Ootab kinnitust",       AppLanguage.EN to "Pending approval"),
        "settings.role.request_title"  to mapOf(AppLanguage.ET to "Rolli muutmise taotlus", AppLanguage.EN to "Role change request"),
        "settings.role.request_body"   to mapOf(
            AppLanguage.ET to "{name} soovib muuta oma rolli vanemaks. See eemaldab teievahelise seose.",
            AppLanguage.EN to "{name} wants to change their role to Parent. This will remove the link between you."
        ),
        "settings.role.approve"        to mapOf(AppLanguage.ET to "Kinnita",               AppLanguage.EN to "Approve"),
        "settings.role.deny"           to mapOf(AppLanguage.ET to "Lükka tagasi",           AppLanguage.EN to "Deny"),
        "settings.role.success"        to mapOf(AppLanguage.ET to "Roll muudetud!",         AppLanguage.EN to "Role changed!"),
        "settings.role.change_title" to mapOf(AppLanguage.ET to "Hakka lapsevanemaks?", AppLanguage.EN to "Become a Parent?"),
        "settings.role.change_body" to mapOf(AppLanguage.ET to "Sinu vanemale saadetakse kinnitamiseks päring. Kui see kinnitatakse, saad hallata oma peregruppi.", AppLanguage.EN to "A request will be sent to your parent for approval. If approved, you will be able to manage your own family group."),
        "settings.role.send_request_btn" to mapOf(AppLanguage.ET to "Saada päring", AppLanguage.EN to "Send Request"),

        "settings.account.delete_btn"  to mapOf(AppLanguage.ET to "Kustuta konto",          AppLanguage.EN to "Delete account"),
        "settings.account.delete_title" to mapOf(AppLanguage.ET to "Kustuta konto?",         AppLanguage.EN to "Delete account?"),
        "settings.account.delete_body" to mapOf(
            AppLanguage.ET to "See kustutab jäädavalt kõik sinu andmed ja logib sind välja. Seda tegevust ei saa tagasi võtta.",
            AppLanguage.EN to "This will permanently delete all your data and sign you out. This action cannot be undone."
        ),
        "settings.account.delete_confirm" to mapOf(AppLanguage.ET to "Kustuta lõplikult",    AppLanguage.EN to "Delete permanently"),
        "settings.account.blocked_by_children" to mapOf(
            AppLanguage.ET to "Kontot ei saa kustutada, kuna sul on seotud lapsi. Eemalda seosed kõigepealt.",
            AppLanguage.EN to "Account cannot be deleted because you have linked children. Remove links first."
        ),
        "settings.account.delete_request_sent" to mapOf(
            AppLanguage.ET to "Kustutamise päring saadetud vanemale.",
            AppLanguage.EN to "Deletion request sent to parent."
        ),
        "settings.account.delete_pending_approval" to mapOf(
            AppLanguage.ET to "Konto kustutamine ootab vanema kinnitust.",
            AppLanguage.EN to "Account deletion pending parent approval."
        ),
        "settings.account.delete_approved_title" to mapOf(
            AppLanguage.ET to "Kustutamine kinnitatud",
            AppLanguage.EN to "Deletion approved"
        ),
        "settings.unlink_child_title" to mapOf(
            AppLanguage.ET to "Eemalda laps?",
            AppLanguage.EN to "Remove child?"
        ),
        "settings.unlink_child_body" to mapOf(
            AppLanguage.ET to "Kas soovid eemaldada seose kasutajaga {name}? See ei kustuta tema kontot, kuid te ei näe enam üksteise andmeid.",
            AppLanguage.EN to "Do you want to remove the link with {name}? This will not delete their account, but you will no longer see each other's data."
        ),
        "settings.unlink_child_confirm" to mapOf(
            AppLanguage.ET to "Eemalda seos",
            AppLanguage.EN to "Remove link"
        ),
        "settings.account.delete_approved_body" to mapOf(
            AppLanguage.ET to "Sinu vanem on konto kustutamise kinnitanud. Võid nüüd konto lõplikult kustutada.",
            AppLanguage.EN to "Your parent has approved the account deletion. You can now delete your account permanently."
        ),
        "settings.account.parent_removed_title" to mapOf(
            AppLanguage.ET to "Seos eemaldatud",
            AppLanguage.EN to "Link removed"
        ),
        "settings.account.parent_removed_body" to mapOf(
            AppLanguage.ET to "Vanem on sinuga seotud konto eemaldanud.",
            AppLanguage.EN to "A parent has removed the link to your account."
        ),
        "settings.account.inactive_status" to mapOf(
            AppLanguage.ET to "Konto on deaktiveeritud",
            AppLanguage.EN to "Account is deactivated"
        ),
        "settings.account.inactive_msg" to mapOf(
            AppLanguage.ET to "See konto on ootel ja andmete muutmine pole lubatud.",
            AppLanguage.EN to "This account is inactive and data modification is not allowed."
        ),
        "settings.account.disconnect_confirm_title" to mapOf(
            AppLanguage.ET to "Katkesta seos?",
            AppLanguage.EN to "Disconnect?"
        ),
        "settings.account.disconnect_confirm_body" to mapOf(
            AppLanguage.ET to "Konto kustutamiseks pead esmalt seose vanemaga katkestama. Kas saata päring?",
            AppLanguage.EN to "To delete your account, you must first disconnect from your parent. Send request?"
        ),
        "settings.account.disconnect_btn" to mapOf(
            AppLanguage.ET to "Saada päring",
            AppLanguage.EN to "Send request"
        ),

        "notif.role_request_title" to mapOf(AppLanguage.ET to "Uus rolli taotlus",          AppLanguage.EN to "New role request"),
        "notif.role_request_body"  to mapOf(AppLanguage.ET to "{name} soovib saada vanemaks.", AppLanguage.EN to "{name} wants to become a parent."),
        "notif.delete_request_title" to mapOf(AppLanguage.ET to "Konto kustutamise päring", AppLanguage.EN to "Account deletion request"),
        "notif.delete_request_body"  to mapOf(AppLanguage.ET to "{name} soovib oma konto kustutada.", AppLanguage.EN to "{name} wants to delete their account."),
        "notif.delete_approved_title" to mapOf(AppLanguage.ET to "Kustutamine kinnitatud", AppLanguage.EN to "Deletion approved"),
        "notif.delete_approved_body"  to mapOf(AppLanguage.ET to "Sinu konto kustutamise päring on kinnitatud.", AppLanguage.EN to "Your account deletion request has been approved."),
        "notif.child_deletion_title" to mapOf(AppLanguage.ET to "Lapse konto kustutamine", AppLanguage.EN to "Child account deletion"),
        "notif.child_deletion_body"  to mapOf(AppLanguage.ET to "Lapse {name} konto kustutamine on kinnitatud.", AppLanguage.EN to "Child {name}'s account deletion has been approved."),
        "notif.removal_title" to mapOf(AppLanguage.ET to "Seos eemaldatud", AppLanguage.EN to "Link removed"),
        "notif.removal_body"  to mapOf(AppLanguage.ET to "Vanem eemaldas seose sinu kontoga.", AppLanguage.EN to "Parent removed the link to your account."),

        "diary.entry_for"       to mapOf(AppLanguage.ET to "Sisestus:",                               AppLanguage.EN to "Entry:"),
        "diary.data_for_person" to mapOf(AppLanguage.ET to "Andmed sisestatakse valitud isiku jaoks", AppLanguage.EN to "Data will be entered for the selected person"),

        "history.daily_readings" to mapOf(AppLanguage.ET to "Päevased mõõtmised", AppLanguage.EN to "Daily measurements"),

        "datepicker.cancel"        to mapOf(AppLanguage.ET to "Tühista",          AppLanguage.EN to "Cancel"),
        "datepicker.ok"            to mapOf(AppLanguage.ET to "OK",               AppLanguage.EN to "OK"),
        "datepicker.selected_date" to mapOf(AppLanguage.ET to "Valitud kuupäev",  AppLanguage.EN to "Selected date"),
        "datepicker.enter_date"    to mapOf(AppLanguage.ET to "Sisestatud kuupäev", AppLanguage.EN to "Entered date"),
        "datepicker.date_label"    to mapOf(AppLanguage.ET to "Kuupäev",          AppLanguage.EN to "Date"),



        "calendar.monitored_symptom_info" to mapOf(
            AppLanguage.ET to "Märgid pärinevad Allergia päevikust",
            AppLanguage.EN to "Marks come from the Allergy diary"
        ),
        "calendar.monitored_showing" to mapOf(
            AppLanguage.ET to "Näitab:",
            AppLanguage.EN to "Showing:"
        ),

        "symmark.wellbeing_hint" to mapOf(
            AppLanguage.ET to "Märgi päev, kui tunned end halvasti — see aitab leida seoseid õietolmuga",
            AppLanguage.EN to "Mark a day when you feel unwell — this helps find correlations with oie"
        ),

        "catalog.medications_section" to mapOf(AppLanguage.ET to "Ravimid",                    AppLanguage.EN to "Medications"),
        "catalog.symptoms_section"    to mapOf(AppLanguage.ET to "Allergia sümptomid",          AppLanguage.EN to "Allergy symptoms"),
        "catalog.add_medication"      to mapOf(AppLanguage.ET to "+ Lisa ravim",                AppLanguage.EN to "+ Add medication"),
        "catalog.add_symptom"         to mapOf(AppLanguage.ET to "+ Lisa sümptom",              AppLanguage.EN to "+ Add symptom"),
        "catalog.edit_medication"     to mapOf(AppLanguage.ET to "Muuda ravimit",               AppLanguage.EN to "Edit medication"),
        "catalog.edit_symptom"        to mapOf(AppLanguage.ET to "Muuda sümptomi",              AppLanguage.EN to "Edit symptom"),
        "catalog.delete_med_title"    to mapOf(AppLanguage.ET to "Kustuta ravim?",              AppLanguage.EN to "Delete medication?"),
        "catalog.delete_med_body"     to mapOf(
            AppLanguage.ET to "Kustutamine eemaldab ka kõik selle ravimiga seotud ravimikuurid ja meeldetuletused.",
            AppLanguage.EN to "Deleting will also remove all medication courses and reminders linked to this medicine."
        ),
        "catalog.delete_sym_title"    to mapOf(AppLanguage.ET to "Kustuta sümptom?",            AppLanguage.EN to "Delete symptom?"),
        "catalog.delete_sym_body"     to mapOf(
            AppLanguage.ET to "Kustutamine eemaldab selle sümptomi ka kõigist päevikusissekannetest.",
            AppLanguage.EN to "Deleting will also remove this symptom from all diary entries."
        ),
        "catalog.predefined"          to mapOf(AppLanguage.ET to "Vaikimisi",                   AppLanguage.EN to "Predefined"),
        "catalog.no_medications"      to mapOf(AppLanguage.ET to "Ravimeid pole lisatud.",       AppLanguage.EN to "No medications added."),
        "catalog.no_symptoms"         to mapOf(AppLanguage.ET to "Sümptomeid pole lisatud.",     AppLanguage.EN to "No symptoms added."),

        "analysis.symptom_context" to mapOf(
            AppLanguage.ET to "Sümptomitega päevi: {days} / {total}",
            AppLanguage.EN to "Days with symptoms: {days} / {total}"
        ),
        "analysis.logic_title" to mapOf(
            AppLanguage.ET to "Kuidas seoseid leitakse?",
            AppLanguage.EN to "How are potential interactions identified?"
        ),
        "analysis.logic_desc" to mapOf(
            AppLanguage.ET to "Märgitud sümptomeid on võrreldud õietolmu tasemetega ning esile on toodud kattuvustega päevad. Sümptomite all on näidatud õietolmu esinemiskorrad sümptomi märkimise ajal (kattuvus), õietolmu esinemiste arv kokku ning esinemiskorrad päevadel, mil võeti ravimeid (💊) ja mil mitte (🧪). Kattuvused võivad viidata võimalikele seostele, kuid ei tõenda põhjuslikkust.",
            AppLanguage.EN to "Recorded symptoms have been compared with oie levels, and days where they overlap are highlighted. Under symptoms, you can see oie occurrences at the time of symptom recording (overlap), total oie occurrences, and occurrences on days with medication (💊) and without (🧪). Overlaps may help to identify possible relationships, but they do not confirm causation."
        ),
        "analysis.missing_oie_data" to mapOf(
            AppLanguage.ET to "Valitud perioodil puuduvad mõõdetud õietolmu andmed, mistõttu ei saa leida seoseid sümptomite ja õietolmu vahel.",
            AppLanguage.EN to "Measured oie data is missing for the selected period, so associations between symptoms and oie cannot be identified."
        ),
        "analysis.horizontal_scroll_hint" to mapOf(
            AppLanguage.ET to "Libista horisontaalselt",
            AppLanguage.EN to "Slide horizontally"
        ),

        "analysis.overlaps.title" to mapOf(
            AppLanguage.ET to "Mis mõjutab sinu enesetunnet?",
            AppLanguage.EN to "What affects your well-being?"
        ),
        "analysis.overlaps.description" to mapOf(
            AppLanguage.ET to "Kattuvuste alt leiad peamised õietolmu liigid ja muud tegurid, mis võivad mõjutada sinu enesetunnet. Märgi päevikusse oma sümptomeid ja allergeene, et näha personaliseeritud analüüsi.",
            AppLanguage.EN to "Under Overlaps, you'll find the main types of oie and other factors that may affect your well-being. Mark your symptoms and allergens in the diary to see a personalized analysis."
        ),
        "analysis.overlaps.no_data_period.title" to mapOf(
            AppLanguage.ET to "Perioodil puuduvad andmed",
            AppLanguage.EN to "No data in period"
        ),
        "analysis.overlaps.no_data_period.description" to mapOf(
            AppLanguage.ET to "Sellel ajavahemikul ei ole sümptomeid ega enesetunde märkeid lisatud. Vali teine periood või lisa andmeid päevikusse.",
            AppLanguage.EN to "No symptoms or well-being marks have been added for this time interval. Choose another period or add data to the diary."
        ),
        "analysis.overlaps.button.diary" to mapOf(
            AppLanguage.ET to "Ava päevik",
            AppLanguage.EN to "Open Diary"
        ),

        "analysis.recorded_patterns_timeline" to mapOf(
            AppLanguage.ET to "Salvestatud mustrite ajajoon",
            AppLanguage.EN to "Recorded Patterns Timeline"
        ),
        "analysis.effectiveness.title" to mapOf(
            AppLanguage.ET to "Sümptomite võrdlus ravimipäevadel",
            AppLanguage.EN to "Symptom comparison on medication days"
        ),
        "analysis.effectiveness.medication_day" to mapOf(
            AppLanguage.ET to "Ravimiga",
            AppLanguage.EN to "With medication"
        ),
        "analysis.effectiveness.non_medication_day" to mapOf(
            AppLanguage.ET to "Ravimita",
            AppLanguage.EN to "Without medication"
        ),
        "analysis.effectiveness.avg_oie" to mapOf(
            AppLanguage.ET to "Keskmine õietolm: {value} {unit}",
            AppLanguage.EN to "Average oie: {value} {unit}"
        ),
        "analysis.effectiveness.action.view_details" to mapOf(
            AppLanguage.ET to "Vaata detaile",
            AppLanguage.EN to "View details"
        ),
        "analysis.effectiveness.all_symptoms" to mapOf(
            AppLanguage.ET to "Allergia sümptomid",
            AppLanguage.EN to "Allergy symptoms"
        ),
        "analysis.effectiveness.no_exposure_days" to mapOf(
            AppLanguage.ET to "Mõõdetud kokkupuutepäevi pole",
            AppLanguage.EN to "No measured exposure days"
        ),
        "analysis.effectiveness.progress_format" to mapOf(
            AppLanguage.ET to "{current}/{total} päeva",
            AppLanguage.EN to "{current}/{total} days"
        ),
        "analysis.effectiveness.diff_less" to mapOf(
            AppLanguage.ET to "{value} protsendipunkti vähem sümptomeid",
            AppLanguage.EN to "{value} percentage points fewer symptoms"
        ),
        "analysis.effectiveness.diff_more" to mapOf(
            AppLanguage.ET to "{value} protsendipunkti rohkem sümptomeid",
            AppLanguage.EN to "{value} percentage points more symptoms"
        ),
        "analysis.effectiveness.diff_same" to mapOf(
            AppLanguage.ET to "Sümptomite esinemise määr on sama",
            AppLanguage.EN to "Symptom overlap rate is the same"
        ),
        "analysis.effectiveness.detailed_overview" to mapOf(
            AppLanguage.ET to "Detailne ülevaade",
            AppLanguage.EN to "Detailed overview"
        ),
        "analysis.symptoms" to mapOf(
            AppLanguage.ET to "Sümptomid",
            AppLanguage.EN to "Symptoms"
        ),
        "analysis.effectiveness.interpretation.association" to mapOf(
            AppLanguage.ET to "märgitud sümptomite kattuvus õietolmuga kokkupuute päevadel",
            AppLanguage.EN to "recorded symptom overlap on oie-exposure days"
        ),
        "analysis.effectiveness.interpretation.worth_monitoring" to mapOf(
            AppLanguage.ET to "võib olla väärt jälgimist",
            AppLanguage.EN to "may be worth monitoring"
        ),
        "analysis.effectiveness.interpretation.disclaimer" to mapOf(
            AppLanguage.ET to "Salvestatud kattuvus ei tõesta põhjuslikku seost ega anna meditsiinilist nõu.",
            AppLanguage.EN to "Recorded overlap does not prove causation or provide medical advice."
        ),
        "analysis.effectiveness.diff_format" to mapOf(
            AppLanguage.ET to "{sign}{value} pp",
            AppLanguage.EN to "{sign}{value} pp"
        ),
        "analysis.effectiveness.diff_direction" to mapOf(
            AppLanguage.ET to "Ravimiga miinus ravimita",
            AppLanguage.EN to "With medication minus without medication"
        ),
        "analysis.effectiveness.diff_accessibility" to mapOf(
            AppLanguage.ET to "{direction}: {sign} {value} protsendipunkti",
            AppLanguage.EN to "{direction}: {sign} {value} percentage points"
        ),
        "analysis.effectiveness.sign.positive" to mapOf(
            AppLanguage.ET to "positiivne",
            AppLanguage.EN to "positive"
        ),
        "analysis.effectiveness.sign.negative" to mapOf(
            AppLanguage.ET to "negatiivne",
            AppLanguage.EN to "negative"
        ),
        "analysis.effectiveness.sign.zero" to mapOf(
            AppLanguage.ET to "null",
            AppLanguage.EN to "zero"
        ),
        "analysis.effectiveness.unknown_recorded_symptom" to mapOf(
            AppLanguage.ET to "Märgitud sümptom",
            AppLanguage.EN to "Recorded symptom"
        ),
        "analysis.effectiveness.count_format" to mapOf(
            AppLanguage.ET to "{numerator} / {denominator} (päeval sümptomid / kokkupuude)",
            AppLanguage.EN to "{numerator} / {denominator} (days with symptoms / exposure)"
        ),
        "analysis.effectiveness.no_exposure" to mapOf(
            AppLanguage.ET to "Mõõdetud kokkupuutepäevi pole",
            AppLanguage.EN to "No measured exposure days"
        ),
        "analysis.effectiveness.not_ready.title" to mapOf(
            AppLanguage.ET to "Võrdlus pole valmis",
            AppLanguage.EN to "Comparison not ready"
        ),
        "analysis.effectiveness.not_ready.body" to mapOf(
            AppLanguage.ET to "Vali pikem ajavahemik või lisa andmeid, et näha seoseid ravimite ja sümptomite vahel.",
            AppLanguage.EN to "Select a longer period or add more data to see associations between medication and symptoms."
        ),
        "analysis.effectiveness.legend.title" to mapOf(
            AppLanguage.ET to "Esiletõstetud päevad",
            AppLanguage.EN to "Highlighted days"
        ),
        "analysis.effectiveness.legend.overlap" to mapOf(
            AppLanguage.ET to "Sümptomitega kokkupuude",
            AppLanguage.EN to "Exposure with symptoms"
        ),
        "analysis.effectiveness.legend.exposure" to mapOf(
            AppLanguage.ET to "Ilma sümptomiteta kokkupuude",
            AppLanguage.EN to "Exposure without symptoms"
        ),
        "analysis.effectiveness.action.clear" to mapOf(
            AppLanguage.ET to "Tühista valik",
            AppLanguage.EN to "Clear selection"
        ),
        "analysis.effectiveness.selection.selected" to mapOf(
            AppLanguage.ET to "valitud",
            AppLanguage.EN to "selected"
        ),
        "analysis.effectiveness.selection.not_selected" to mapOf(
            AppLanguage.ET to "valimata",
            AppLanguage.EN to "not selected"
        ),
        "analysis.effectiveness.evidence.symptom_overlap" to mapOf(
            AppLanguage.ET to "sümptomitega kokkupuude",
            AppLanguage.EN to "symptom overlap"
        ),
        "analysis.effectiveness.evidence.exposure_only" to mapOf(
            AppLanguage.ET to "kokkupuude ilma sümptomiteta",
            AppLanguage.EN to "exposure without symptoms"
        ),
        "analysis.effectiveness.selected_oie" to mapOf(
            AppLanguage.ET to "Valitud õietolmu tõend",
            AppLanguage.EN to "Selected oie evidence"
        ),
    )

    fun weekdays(lang: AppLanguage): List<String> =
        if (lang == AppLanguage.EN) listOf("M", "T", "W", "T", "F", "S", "S")
        else                        listOf("E", "T", "K", "N", "R", "L", "P")

    fun translateSymptomName(estonianName: String, lang: AppLanguage): String {
        if (lang == AppLanguage.ET) return estonianName
        if (estonianName == "Märgitud sümptom") {
            return get("analysis.effectiveness.unknown_recorded_symptom", lang)
        }
        return symptomNameMap[estonianName] ?: estonianName
    }

    fun translateMedicationName(name: String, lang: AppLanguage, isCustom: Boolean = false): String {
        if (isCustom) return name
        val correctedName = medicationNameCorrections[name] ?: name
        if (lang == AppLanguage.ET) return correctedName
        return medicationNameMap[correctedName] ?: correctedName
    }

    private val symptomNameMap: Map<String, String> = mapOf(
        "Aevastamine"       to "Sneezing",
        "Nohu"              to "Runny nose",
        "Sügelus"           to "Itching",
        "Köha"              to "Cough",
        "Silmade punetus"   to "Eye redness",
        "Lööve"             to "Rash",
        "Hingamisraskused"  to "Breathing difficulties",
        "Peavalu"           to "Headache",
        "Väsimus"           to "Fatigue",
        "Kurgu sügelus"     to "Throat itching",
        "Nina ummistus"     to "Nasal congestion",
        "Pisaravool"        to "Watery eyes",
        "Põletikuline nohu" to "Inflammatory runny nose",
        "Ninaverejooks"     to "Nosebleed",
        "Palavik"           to "Fever"
    )

    private val medicationNameCorrections: Map<String, String> = mapOf(
        "Loratadiiin (Claritin)" to "Loratadiin (Claritin)",
        "Feksofenadiiin" to "Feksofenadiin",
        "Flutikasooon (Flixonase)" to "Flutikasoon (Flixonase)"
    )

    private val medicationNameMap: Map<String, String> = mapOf(
        "Tsetirisiin (Zyrtec)" to "Cetirizine (Zyrtec)",
        "Loratadiin (Claritin)" to "Loratadine (Claritin)",
        "Desloratadiin" to "Desloratadine",
        "Feksofenadiin" to "Fexofenadine",
        "Mometasoonfuroaat (Nasonex)" to "Mometasone furoate (Nasonex)",
        "Flutikasoon (Flixonase)" to "Fluticasone (Flixonase)",
        "Olopatadiin (Patanol)" to "Olopatadine (Patanol)",
        "Kromoglitsiinhape" to "Cromoglicic acid"
    )
}
