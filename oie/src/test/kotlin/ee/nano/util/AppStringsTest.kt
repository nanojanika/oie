package ee.nano.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AppStringsTest {

    @Test
    fun `forecast disclaimer text is exact in Estonian and English`() {
        assertEquals(
            "Prognoos pärineb Open-Meteo teenusest, see on mudelarvutus ega asenda mõõdetud õietolmuandmeid ega meditsiinilist nõu.",
            AppStrings.get("forecast.disclaimer", AppLanguage.ET)
        )
        assertEquals(
            "Forecasts are provided by Open-Meteo. They are based on model calculations and do not replace measured oie data or medical advice.",
            AppStrings.get("forecast.disclaimer", AppLanguage.EN)
        )
    }

    @Test
    fun `forecast source latest measured text is exact in Estonian and English`() {
        assertEquals(
            "Prognoosi arvutamiseks kasutatud viimased mõõdetud andmed:",
            AppStrings.get("forecast.source.latestMeasuredForModel", AppLanguage.ET)
        )
        assertEquals(
            "Last measured data used for forecast:",
            AppStrings.get("forecast.source.latestMeasuredForModel", AppLanguage.EN)
        )
    }

    @Test
    fun `forecast localization keys exist in both languages`() {
        val keys = listOf(
            "nav.forecast",
            "forecast.title",
            "forecast.source.modelForecast",
            "forecast.source.latestMeasuredForModel",
            "forecast.freshness.updated",
            "forecast.card.updated",
            "forecast.card.day",
            "forecast.date.future_only",
            "forecast.date.horizon_info",
            "forecast.preset.4days",
            "forecast.visible_days_info",
            "forecast.visible_day_info",
            "forecast.trends.period_info",
            "forecast.trends.single_period_info",
            "forecast.state.unavailable",
            "forecast.partial.title",
            "forecast.location.selector",
            "forecast.location.tallinn",
            "forecast.location.tartu",
            "forecast.location.parnu",
            "forecast.location.johvi",
            "forecast.location.kuressaare",
            "forecast.day.selector",
            "forecast.trends.selected_day",
            "forecast.trends.day_hint",
            "forecast.trends.single_day_hint",
            "forecast.day.today",
            "forecast.day.tomorrow",
            "forecast.species.detailTitle",
            "forecast.species.closeDetail",
            "forecast.species.unknownRisk",
            "forecast.species.concentrationUnavailable",
            "forecast.accessibility.openDetail",
            "forecast.accessibility.closeDetail",
            "forecast.accessibility.partial",
            "forecast.accessibility.unavailable"
        )

        keys.forEach { key ->
            assertNotEquals(key, AppStrings.get(key, AppLanguage.ET))
            assertNotEquals(key, AppStrings.get(key, AppLanguage.EN))
        }
    }

    @Test
    fun `timeline accessibility keys exist in both languages`() {
        val keys = listOf(
            "timeline.oie.none",
            "timeline.oie.unknown",
            "timeline.symptoms.recorded",
            "timeline.symptoms.none",
            "timeline.medication.taken",
            "timeline.medication.not_taken",
            "timeline.accessibility"
        )

        keys.forEach { key ->
            assertNotEquals(key, AppStrings.get(key, AppLanguage.ET))
            assertNotEquals(key, AppStrings.get(key, AppLanguage.EN))
        }
    }

    @Test
    fun `predefined medication names are corrected and localized`() {
        assertEquals(
            "Loratadiin (Claritin)",
            AppStrings.translateMedicationName("Loratadiiin (Claritin)", AppLanguage.ET)
        )
        assertEquals(
            "Loratadine (Claritin)",
            AppStrings.translateMedicationName("Loratadiiin (Claritin)", AppLanguage.EN)
        )
        assertEquals(
            "Mometasone furoate (Nasonex)",
            AppStrings.translateMedicationName("Mometasoonfuroaat (Nasonex)", AppLanguage.EN)
        )
        assertEquals(
            "My local blend",
            AppStrings.translateMedicationName("My local blend", AppLanguage.EN, isCustom = true)
        )
    }
}
