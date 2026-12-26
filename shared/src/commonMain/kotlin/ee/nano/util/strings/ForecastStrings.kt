package ee.nano.util.strings

import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET

internal val ForecastStrings = mapOf(
    "forecast.title" to mapOf(ET to "Prognoos", EN to "Forecast"),
    "forecast.loading" to mapOf(ET to "Laen prognoosi…", EN to "Loading forecast…"),
    "forecast.empty.title" to mapOf(ET to "Prognoos pole veel saadaval", EN to "Forecast is not available yet"),
    "forecast.source.brand" to mapOf(ET to "Open-Meteo / CAMS", EN to "Open-Meteo / CAMS"),
    "forecast.source.modelForecast" to mapOf(
        ET to "CAMS-i mudelprognoos, ei põhine ohuseire.ee mõõtmistel.",
        EN to "CAMS model forecast, not based on ohuseire.ee measurements."
    ),
    "forecast.source.modelForecastFetched" to mapOf(
        ET to "CAMS-i mudelprognoos, laaditud {date}; ei põhine ohuseire.ee mõõtmistel.",
        EN to "CAMS model forecast, fetched {date}; not based on ohuseire.ee measurements."
    ),
    "forecast.value.missing" to mapOf(ET to "Prognoos puudub", EN to "No forecast"),
    "forecast.source.latestMeasuredForModel" to mapOf(
        ET to "Viimased mõõdetud andmed:",
        EN to "Latest measured data:"
    ),
    "forecast.label.forecasted" to mapOf(ET to "prognoositud", EN to "forecast"),
    "forecast.retry" to mapOf(ET to "Proovi prognoosi uuesti", EN to "Retry forecast"),
    "forecast.location.tallinn" to mapOf(ET to "Tallinn", EN to "Tallinn"),
    "forecast.location.tartu" to mapOf(ET to "Tartu", EN to "Tartu"),
    "forecast.location.parnu" to mapOf(ET to "Pärnu", EN to "Pärnu"),
    "forecast.location.johvi" to mapOf(ET to "Jõhvi", EN to "Jõhvi"),
    "forecast.location.kuressaare" to mapOf(ET to "Kuressaare", EN to "Kuressaare"),
    "forecast.day.today" to mapOf(ET to "Täna", EN to "Today"),
    "forecast.species_info.title" to mapOf(ET to "Prognoosist", EN to "About the forecast"),
    "forecast.species_info.forecasted" to mapOf(
        ET to "Prognoositavad liigid: {species}.",
        EN to "Forecasted species: {species}."
    ),
    "forecast.species_info.missing" to mapOf(
        ET to "Prognoos puudub: {species}.",
        EN to "No forecast for: {species}."
    ),
    "forecast.species_info.and" to mapOf(ET to "ja", EN to "and"),
    "forecast.horizon_info.body" to mapOf(
        ET to "CAMS-i mudel prognoosib õietolmu kuni 4 päeva ette (täna ja järgmised 3 päeva), seega hilisemaid kuupäevi veel pole. " +
            "Prognoos liigub iga päevaga ühe päeva võrra edasi.",
        EN to "The CAMS model forecasts pollen up to 4 days ahead (today and the next 3 days), so later dates aren't available yet. " +
            "The forecast moves forward by one day each day."
    ),
    "forecast.partial.title" to mapOf(ET to "Osalised andmed", EN to "Partial data"),
    "forecast.partial.body" to mapOf(
        ET to "Mõne oodatud liigi prognoos puudub:",
        EN to "Forecast missing for some expected species:"
    ),
    "forecast.partial.footer" to mapOf(
        ET to "Kuid ülejäänud read on kuvatavad.",
        EN to "But remaining rows are available."
    ),
    "forecast.daily_forecast" to mapOf(ET to "Väärtused", EN to "Values"),
    "forecast.trends.period_info" to mapOf(
        ET to "Prognoosi kuvatakse perioodiks {start} - {end}.",
        EN to "Forecast shown for period {start} - {end}."
    ),
    "forecast.trends.single_period_info" to mapOf(
        ET to "Kuvatakse {date}.",
        EN to "Shown for {date}."
    ),
    "forecast.unavailable.no_data" to mapOf(ET to "Kehtivat prognoosi ei leitud.", EN to "No valid forecast was found."),
    "forecast.unavailable.no_species" to mapOf(
        ET to "Lähipäevade prognoosis pole ühtegi kuvatavat liiki.",
        EN to "The forecast has no species to show for the coming days."
    ),
    "forecast.unavailable.no_days_to_show" to mapOf(ET to "Prognoosis pole kuvatavaid päevi.", EN to "The forecast has no days to show."),
    "forecast.error.offline" to mapOf(
        ET to "Prognoosi ei saanud laadida: ühendus puudub või on liiga aeglane.",
        EN to "Couldn't load the forecast: no connection, or it is too slow."
    ),
    "forecast.error.server" to mapOf(
        ET to "Prognoosi ei saanud Open-Meteo teenusest kätte või rakendus ei suutnud seda lugeda. Proovi hiljem uuesti.",
        EN to "The forecast could not be fetched from Open-Meteo or read by the app. Try again later."
    ),
    "forecast.disclaimer" to mapOf(
        ET to "Prognoos pärineb Open-Meteo teenusest ja põhineb CAMS-i mudelandmetel.",
        EN to "The forecast is provided through Open-Meteo and is based on CAMS model data."
    ),
    "forecast.disclaimer.medical" to mapOf(
        ET to "See ei asenda mõõdetud õietolmuandmeid ega meditsiinilist nõu.",
        EN to "It does not replace measured pollen data or medical advice."
    ),
    "forecast.species.alder" to mapOf(ET to "Lepp", EN to "Alder"),
    "forecast.species.birch" to mapOf(ET to "Kask", EN to "Birch"),
    "forecast.species.grass" to mapOf(ET to "Kõrrelised", EN to "Grass"),
    "forecast.species.mugwort" to mapOf(ET to "Puju", EN to "Mugwort"),
)
