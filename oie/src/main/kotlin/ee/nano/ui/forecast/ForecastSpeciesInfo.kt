package ee.nano.ui.forecast

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.FORECAST_INDICATORS
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

internal fun forecastSpeciesInfoBody(lang: AppLanguage): String {
    val (forecasted, missing) = OieIndicator.entries.partition { it in FORECAST_INDICATORS }
    return listOf("forecast.species_info.forecasted" to forecasted, "forecast.species_info.missing" to missing)
        .filter { (_, indicators) -> indicators.isNotEmpty() }
        .joinToString(" ") { (key, indicators) -> AppStrings.get(key, lang).replace("{species}", proseList(indicators, lang)) }
}

private val LATIN_GENERA = setOf(OieIndicator.ALTERNARIA)

private fun proseList(indicators: List<OieIndicator>, lang: AppLanguage): String {
    val names = indicators.map { if (it in LATIN_GENERA) it.displayName(lang) else it.displayName(lang).lowercase() }
    if (names.size < 2) return names.joinToString()
    return names.dropLast(1).joinToString(", ") + " " + AppStrings.get("forecast.species_info.and", lang) + " " + names.last()
}
