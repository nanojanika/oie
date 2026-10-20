package ee.nano.ui.forecast

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.FORECAST_INDICATORS
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForecastSpeciesInfoTest {

    @Test
    fun `estonian body lists forecast and measured-only species in indicator order`() {
        assertEquals(
            "Prognoositavad liigid: kask, kõrrelised, lepp ja puju. Prognoos puudub: Alternaria, kadakas, sarapuu ja malts.",
            forecastSpeciesInfoBody(AppLanguage.ET)
        )
    }

    @Test
    fun `english body lists forecast and measured-only species in indicator order`() {
        assertEquals(
            "Forecasted species: birch, grasses, alder and mugwort. No forecast for: Alternaria, juniper, hazel and goosefoot.",
            forecastSpeciesInfoBody(AppLanguage.EN)
        )
    }

    @Test
    fun `each measured species is in the list it belongs to`() {
        AppLanguage.entries.forEach { lang ->
            val (forecastSentence, missingSentence) = forecastSpeciesInfoBody(lang).split(". ", limit = 2)
            val forecastNames = namesIn(forecastSentence)
            val missingNames = namesIn(missingSentence)
            PollenIndicator.entries.forEach { indicator ->
                val name = indicator.displayName(lang).lowercase()
                val expected = if (indicator in FORECAST_INDICATORS) forecastNames else missingNames
                val other = if (indicator in FORECAST_INDICATORS) missingNames else forecastNames
                assertTrue("$name in the right list ($lang)", name in expected)
                assertTrue("$name not in the other list ($lang)", name !in other)
            }
            assertEquals(PollenIndicator.entries.size, forecastNames.size + missingNames.size)
        }
    }

    @Test
    fun `both templates carry the species placeholder`() {
        AppLanguage.entries.forEach { lang ->
            listOf("forecast.species_info.forecasted", "forecast.species_info.missing").forEach { key ->
                assertTrue("$key/$lang", AppStrings.get(key, lang).contains("{species}"))
            }
        }
    }

    private fun namesIn(sentence: String): List<String> = sentence.substringAfter(": ").trimEnd('.')
        .split(", ", " ja ", " and ").map { it.trim().lowercase() }
}
