package ee.nano.util.strings

import ee.nano.util.AppLanguage

internal val ForecastStrings = mapOf(
    "forecast.title" to mapOf(AppLanguage.ET to "Prognoos", AppLanguage.EN to "Forecast"),
    "forecast.loading" to mapOf(AppLanguage.ET to "Laen prognoosi…", AppLanguage.EN to "Loading forecast…"),
    "forecast.empty.title" to mapOf(AppLanguage.ET to "Prognoos pole veel saadaval", AppLanguage.EN to "Forecast is not available yet"),
    "forecast.source.brand" to mapOf(AppLanguage.ET to "Open-Meteo / CAMS", AppLanguage.EN to "Open-Meteo / CAMS"),
    "forecast.source.modelForecast" to mapOf(
        AppLanguage.ET to "CAMS-i mudelprognoos, ei põhine ohuseire.ee mõõtmistel.",
        AppLanguage.EN to "CAMS model forecast, not based on ohuseire.ee measurements."
    ),
    "forecast.source.modelForecastFetched" to mapOf(
        AppLanguage.ET to "CAMS-i mudelprognoos, laaditud {date}; ei põhine ohuseire.ee mõõtmistel.",
        AppLanguage.EN to "CAMS model forecast, fetched {date}; not based on ohuseire.ee measurements."
    ),
    "forecast.value.missing" to mapOf(AppLanguage.ET to "Prognoos puudub", AppLanguage.EN to "No forecast"),
    "forecast.source.latestMeasuredForModel" to mapOf(
        AppLanguage.ET to "Viimased mõõdetud andmed:",
        AppLanguage.EN to "Latest measured data:"
    ),
    "forecast.label.forecasted" to mapOf(AppLanguage.ET to "prognoositud", AppLanguage.EN to "forecast"),
    "forecast.retry" to mapOf(AppLanguage.ET to "Proovi prognoosi uuesti", AppLanguage.EN to "Retry forecast"),
    "forecast.location.tallinn" to mapOf(AppLanguage.ET to "Tallinn", AppLanguage.EN to "Tallinn"),
    "forecast.location.tartu" to mapOf(AppLanguage.ET to "Tartu", AppLanguage.EN to "Tartu"),
    "forecast.location.parnu" to mapOf(AppLanguage.ET to "Pärnu", AppLanguage.EN to "Pärnu"),
    "forecast.location.johvi" to mapOf(AppLanguage.ET to "Jõhvi", AppLanguage.EN to "Jõhvi"),
    "forecast.location.kuressaare" to mapOf(AppLanguage.ET to "Kuressaare", AppLanguage.EN to "Kuressaare"),
    "forecast.day.today" to mapOf(AppLanguage.ET to "Täna", AppLanguage.EN to "Today"),
    "forecast.species_info.title" to mapOf(AppLanguage.ET to "Prognoosist", AppLanguage.EN to "About the forecast"),
    "forecast.species_info.forecasted" to mapOf(
        AppLanguage.ET to "Prognoositavad liigid: {species}.",
        AppLanguage.EN to "Forecasted species: {species}."
    ),
    "forecast.species_info.missing" to mapOf(
        AppLanguage.ET to "Prognoos puudub: {species}.",
        AppLanguage.EN to "No forecast for: {species}."
    ),
    "forecast.species_info.and" to mapOf(AppLanguage.ET to "ja", AppLanguage.EN to "and"),
    "forecast.horizon_info.body" to mapOf(
        AppLanguage.ET to "CAMS-i mudel prognoosib õietolmu kuni 4 päeva ette (täna ja järgmised 3 päeva), seega hilisemaid kuupäevi veel pole. Prognoos liigub iga päevaga ühe päeva võrra edasi.",
        AppLanguage.EN to "The CAMS model forecasts pollen up to 4 days ahead (today and the next 3 days), so later dates aren't available yet. The forecast moves forward by one day each day."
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
    "forecast.trends.period_info" to mapOf(
        AppLanguage.ET to "Prognoosi kuvatakse perioodiks {start} - {end}.",
        AppLanguage.EN to "Forecast shown for period {start} - {end}."
    ),
    "forecast.trends.single_period_info" to mapOf(
        AppLanguage.ET to "Kuvatakse {date}.",
        AppLanguage.EN to "Shown for {date}."
    ),
    "forecast.unavailable.no_data" to mapOf(AppLanguage.ET to "Kehtivat prognoosi ei leitud.", AppLanguage.EN to "No valid forecast was found."),
    "forecast.unavailable.no_species" to mapOf(
        AppLanguage.ET to "Lähipäevade prognoosis pole ühtegi kuvatavat liiki.",
        AppLanguage.EN to "The forecast has no species to show for the coming days."
    ),
    "forecast.unavailable.no_days_to_show" to mapOf(AppLanguage.ET to "Prognoosis pole kuvatavaid päevi.", AppLanguage.EN to "The forecast has no days to show."),
    "forecast.error.offline" to mapOf(AppLanguage.ET to "Prognoosi ei saanud laadida: ühendus puudub või on liiga aeglane.", AppLanguage.EN to "Couldn't load the forecast: no connection, or it is too slow."),
    "forecast.error.server" to mapOf(AppLanguage.ET to "Prognoosi ei saanud Open-Meteo teenusest kätte või rakendus ei suutnud seda lugeda. Proovi hiljem uuesti.", AppLanguage.EN to "The forecast could not be fetched from Open-Meteo or read by the app. Try again later."),
    "forecast.disclaimer" to mapOf(
        AppLanguage.ET to "Prognoos pärineb Open-Meteo teenusest ja põhineb CAMS-i mudelandmetel.",
        AppLanguage.EN to "The forecast is provided through Open-Meteo and is based on CAMS model data."
    ),
    "forecast.disclaimer.medical" to mapOf(
        AppLanguage.ET to "See ei asenda mõõdetud õietolmuandmeid ega meditsiinilist nõu.",
        AppLanguage.EN to "It does not replace measured pollen data or medical advice."
    ),
    "forecast.species.alder" to mapOf(AppLanguage.ET to "Lepp", AppLanguage.EN to "Alder"),
    "forecast.species.birch" to mapOf(AppLanguage.ET to "Kask", AppLanguage.EN to "Birch"),
    "forecast.species.grass" to mapOf(AppLanguage.ET to "Kõrrelised", AppLanguage.EN to "Grass"),
    "forecast.species.mugwort" to mapOf(AppLanguage.ET to "Puju", AppLanguage.EN to "Mugwort"),
)
