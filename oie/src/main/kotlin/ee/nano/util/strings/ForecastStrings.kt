package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val ForecastStrings = mapOf(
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
    "forecast.source.provider" to mapOf(AppLanguage.ET to "Prognoosi allikas: Open-Meteo / CAMS", AppLanguage.EN to "Forecast source: Open-Meteo / CAMS"),
    "forecast.source.cams" to mapOf(
        AppLanguage.ET to "Prognoos pärineb Open-Meteo teenusest ja põhineb CAMS-i mudelandmetel.",
        AppLanguage.EN to "The forecast is provided through Open-Meteo and is based on CAMS model data."
    ),
    "forecast.source.brand" to mapOf(AppLanguage.ET to "Open-Meteo / CAMS", AppLanguage.EN to "Open-Meteo / CAMS"),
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
    "forecast.species_info.title" to mapOf(AppLanguage.ET to "Prognoositavad liigid", AppLanguage.EN to "Forecasted species"),
    "forecast.species_info.body" to mapOf(
        AppLanguage.ET to "Prognoositavad liigid: lepp, kask, kõrrelised ja puju. Prognoos puudub liigil Alternaria.",
        AppLanguage.EN to "Forecasted species: alder, birch, grass, and mugwort. Forecast not available for Alternaria."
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
    "forecast.daily_forecast" to mapOf(AppLanguage.ET to "Väärtused", AppLanguage.EN to "Values"),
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
    "forecast.disclaimer" to mapOf(
        AppLanguage.ET to "Prognoos pärineb Open-Meteo teenusest ja põhineb CAMS-i mudelandmetel.",
        AppLanguage.EN to "The forecast is provided through Open-Meteo and is based on CAMS model data."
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
    "forecast.accessibility.modelNote" to mapOf(AppLanguage.ET to "Open-Meteo prognoos", AppLanguage.EN to "Open-Meteo forecast")
)
