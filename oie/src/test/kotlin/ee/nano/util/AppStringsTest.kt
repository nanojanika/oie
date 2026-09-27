package ee.nano.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AppStringsTest {

    @Test
    fun `oie trends statistics are exact in Estonian and English`() {
        val translations = mapOf(
            "stats.period_summary" to ("Perioodi kokkuvõte" to "Period summary"),
            "stats.dominant" to ("Domineeriv" to "Dominant"),
            "stats.peak_value" to ("Tippväärtus" to "Peak value"),
            "stats.active_count" to ("Aktiivsed" to "Active"),
            "stats.peak_date" to ("Tipp kuupäev" to "Peak date"),
            "stats.rising" to ("Tõusutrendis" to "Rising trend"),
            "stats.species" to ("liik" to "species")
        )

        translations.forEach { (key, values) ->
            assertEquals(values.first, AppStrings.get(key, AppLanguage.ET))
            assertEquals(values.second, AppStrings.get(key, AppLanguage.EN))
        }
    }

    @Test
    fun `rising species count agrees with the Estonian partitive`() {
        assertEquals("liik", AppStrings.getPlural("stats.species", 1, AppLanguage.ET))
        assertEquals("liiki", AppStrings.getPlural("stats.species", 2, AppLanguage.ET))
        assertEquals("liiki", AppStrings.getPlural("stats.species", 0, AppLanguage.ET))
    }

    @Test
    fun `English species count keeps one form`() {
        assertEquals("species", AppStrings.getPlural("stats.species", 1, AppLanguage.EN))
        assertEquals("species", AppStrings.getPlural("stats.species", 7, AppLanguage.EN))
    }

    @Test
    fun `plural lookup falls back to the singular when no plural variant exists`() {
        assertEquals(
            AppStrings.get("stats.dominant", AppLanguage.ET),
            AppStrings.getPlural("stats.dominant", 5, AppLanguage.ET)
        )
    }

    @Test
    fun `forecast disclaimer text is exact in Estonian and English`() {
        assertEquals(
            "Prognoos pärineb Open-Meteo teenusest ja põhineb CAMS-i mudelandmetel.",
            AppStrings.get("forecast.disclaimer", AppLanguage.ET)
        )
        assertEquals(
            "The forecast is provided through Open-Meteo and is based on CAMS model data.",
            AppStrings.get("forecast.disclaimer", AppLanguage.EN)
        )
    }

    @Test
    fun `forecast species info is concise in Estonian and English`() {
        assertEquals(
            "Prognoositavad liigid",
            AppStrings.get("forecast.species_info.title", AppLanguage.ET)
        )
        assertEquals(
            "Forecasted species",
            AppStrings.get("forecast.species_info.title", AppLanguage.EN)
        )
        assertEquals(
            "Prognoositavad liigid: lepp, kask, kõrrelised ja puju. Prognoos puudub liigil Alternaria.",
            AppStrings.get("forecast.species_info.body", AppLanguage.ET)
        )
        assertEquals(
            "Forecasted species: alder, birch, grass, and mugwort. Forecast not available for Alternaria.",
            AppStrings.get("forecast.species_info.body", AppLanguage.EN)
        )
    }

    @Test
    fun `forecast source latest measured text is exact in Estonian and English`() {
        assertEquals(
            "Viimased mõõdetud andmed:",
            AppStrings.get("forecast.source.latestMeasuredForModel", AppLanguage.ET)
        )
        assertEquals(
            "Latest measured data:",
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
    fun `severity threshold sheet copy is localized`() {
        val keys = listOf(
            "severity.thresholds.title",
            "severity.thresholds.intro",
            "severity.thresholds.unit_note",
            "severity.thresholds.col_species",
            "severity.thresholds.source",
            "severity.thresholds.info_cd"
        )

        keys.forEach { key ->
            assertNotEquals(key, AppStrings.get(key, AppLanguage.ET))
            assertNotEquals(key, AppStrings.get(key, AppLanguage.EN))
            assertNotEquals(
                AppStrings.get(key, AppLanguage.ET),
                AppStrings.get(key, AppLanguage.EN)
            )
        }
    }

    @Test
    fun `threshold numbers never live in the string table`() {
        listOf("legend.severity.low", "legend.severity.moderate", "legend.severity.high",
               "analysis.color_legend.low", "analysis.color_legend.mod",
               "analysis.color_legend.high", "analysis.color_legend.very_high").forEach { key ->
            assertEquals(key, AppStrings.get(key, AppLanguage.ET))
        }
    }

    @Test
    fun `recorded patterns timeline title is localized`() {
        val key = "analysis.recorded_patterns_timeline"

        assertEquals("Salvestatud mustrite ajajoon", AppStrings.get(key, AppLanguage.ET))
        assertEquals("Recorded Patterns Timeline", AppStrings.get(key, AppLanguage.EN))
    }

    @Test
    fun `per symptom oie value copy is localized`() {
        val keys = listOf(
            "analysis.symptom_oie.no_positive_values",
            "analysis.symptom_oie.accessibility"
        )

        keys.forEach { key ->
            assertNotEquals(key, AppStrings.get(key, AppLanguage.ET))
            assertNotEquals(key, AppStrings.get(key, AppLanguage.EN))
        }
        assertEquals(
            "Positiivseid mõõdetud õietolmuväärtusi pole",
            AppStrings.get("analysis.symptom_oie.no_positive_values", AppLanguage.ET)
        )
        assertEquals(
            "No positive measured oie values",
            AppStrings.get("analysis.symptom_oie.no_positive_values", AppLanguage.EN)
        )
    }

    @Test
    fun `medication comparison copy stays associative and localized`() {
        val keys = listOf(
            "analysis.effectiveness.title",
            "analysis.effectiveness.interpretation.association",
            "analysis.effectiveness.interpretation.disclaimer",
            "analysis.effectiveness.diff_direction",
            "analysis.effectiveness.diff_accessibility",
            "analysis.effectiveness.sign.positive",
            "analysis.effectiveness.sign.negative",
            "analysis.effectiveness.sign.zero",
            "analysis.effectiveness.diff_less",
            "analysis.effectiveness.diff_more",
            "analysis.effectiveness.diff_same"
        )

        keys.forEach { key ->
            assertNotEquals(key, AppStrings.get(key, AppLanguage.ET))
            assertNotEquals(key, AppStrings.get(key, AppLanguage.EN))
        }
        assertEquals(
            "Recorded overlap does not prove causation or provide medical advice.",
            AppStrings.get("analysis.effectiveness.interpretation.disclaimer", AppLanguage.EN)
        )
        assertEquals(
            "Salvestatud kattuvus ei tõesta põhjuslikku seost ega anna meditsiinilist nõu.",
            AppStrings.get("analysis.effectiveness.interpretation.disclaimer", AppLanguage.ET)
        )
        assertEquals("Sümptomite võrdlus ravimipäevadel", AppStrings.get("analysis.effectiveness.title", AppLanguage.ET))
        assertEquals("Symptom comparison on medication days", AppStrings.get("analysis.effectiveness.title", AppLanguage.EN))
        assertEquals("Ravimiga miinus ravimita", AppStrings.get("analysis.effectiveness.diff_direction", AppLanguage.ET))
        assertEquals("With medication minus without medication", AppStrings.get("analysis.effectiveness.diff_direction", AppLanguage.EN))
        assertEquals(
            "recorded symptom overlap on oie-exposure days",
            AppStrings.get("analysis.effectiveness.interpretation.association", AppLanguage.EN)
        )
        assertEquals("Recorded symptom", AppStrings.translateSymptomName("Märgitud sümptom", AppLanguage.EN))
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
        assertEquals("My local blend", AppStrings.translateMedicationName("My local blend", AppLanguage.EN, isCustom = true))
    }

    @Test
    fun `source attribution labels are exact in Estonian and English`() {
        assertEquals("Mõõdetud andmed", AppStrings.get("oie.source.measured", AppLanguage.ET))
        assertEquals("Measured data", AppStrings.get("oie.source.measured", AppLanguage.EN))

        assertEquals("Mõõteandmete allikas: ohuseire.ee", AppStrings.get("oie.data_source", AppLanguage.ET))
        assertEquals("Measured data source: ohuseire.ee", AppStrings.get("oie.data_source", AppLanguage.EN))

        assertEquals(
            "Mõõdetud õietolmuandmed pärinevad Keskkonnauuringute Keskuse ohuseire.ee teenusest.",
            AppStrings.get("oie.disclaimer", AppLanguage.ET)
        )
        assertEquals(
            "Measured oie data is provided through the Environmental Research Centre's ohuseire.ee service.",
            AppStrings.get("oie.disclaimer", AppLanguage.EN)
        )

        assertEquals("Prognoosi allikas: Open-Meteo / CAMS", AppStrings.get("forecast.source.provider", AppLanguage.ET))
        assertEquals("Forecast source: Open-Meteo / CAMS", AppStrings.get("forecast.source.provider", AppLanguage.EN))

        assertEquals(
            "Prognoos pärineb Open-Meteo teenusest ja põhineb CAMS-i mudelandmetel.",
            AppStrings.get("forecast.source.cams", AppLanguage.ET)
        )
        assertEquals(
            "The forecast is provided through Open-Meteo and is based on CAMS model data.",
            AppStrings.get("forecast.source.cams", AppLanguage.EN)
        )
    }

    @Test
    fun `dominant trigger and overlap level terms are exact and neutral`() {
        assertEquals("Sagedasem kattuvus", AppStrings.get("analysis.dominant_trigger", AppLanguage.ET))
        assertEquals("Frequent overlap", AppStrings.get("analysis.dominant_trigger", AppLanguage.EN))
        assertEquals("Kattuvuse määr", AppStrings.get("analysis.strength", AppLanguage.ET))
        assertEquals("Overlap level", AppStrings.get("analysis.strength", AppLanguage.EN))
    }

    @Test
    fun `strong allergen hint is hedged in both languages`() {
        assertEquals(
            "Kui sama sagedusega kattuvuste seas on madalama tasemega õietolm eespool, võib see viidata tugevamale allergeenile — juba väike kogus võib sümptomeid põhjustada. See on tõenäosus, mitte kinnitus.",
            AppStrings.get("analysis.strong_allergen_hint", AppLanguage.ET)
        )
        assertEquals(
            "When oies overlap equally often, the one listed first at a lower level may be a stronger allergen — even a small amount could trigger symptoms. This is a likelihood, not a confirmation.",
            AppStrings.get("analysis.strong_allergen_hint", AppLanguage.EN)
        )
    }

    @Test
    fun `read-only diary and write rejection strings exist in both languages`() {
        assertEquals(
            "Kasutaja Mari konto on suletud, seega tema päevikut ei saa muuta.",
            AppStrings.get("calendar.child_inactive_msg", AppLanguage.ET).replace("{name}", "Mari")
        )
        assertEquals(
            "The account of Mari is closed, so their diary can't be changed.",
            AppStrings.get("calendar.child_inactive_msg", AppLanguage.EN).replace("{name}", "Mari")
        )
        assertEquals("Päevamärkeid ei saa praegu muuta.", AppStrings.get("calendar.monitored_symptom_info", AppLanguage.ET))
        assertEquals("Day marks can't be changed right now.", AppStrings.get("calendar.monitored_symptom_info", AppLanguage.EN))
        assertEquals(
            "Muudatust ei salvestatud: server keeldus sellest (puudub õigus).",
            AppStrings.get("sync.write_rejected", AppLanguage.ET)
        )
        assertEquals(
            "The change was not saved: the server rejected it (no permission).",
            AppStrings.get("sync.write_rejected", AppLanguage.EN)
        )
    }

    @Test
    fun `keys that used to show raw on screen resolve in Estonian and English`() {
        val translations = mapOf(
            "csv.marked_day_header" to ("Päevamärge" to "Marked day"),
            "oie.mine" to ("Minu" to "Mine"),
            "allergen.level_info" to (
                "Liuguriga märgi, kui tugevalt sümptomit tundsid: 1 – kerge, 5 – väga tugev." to
                    "Use the slider to mark how strongly you felt the symptom: 1 – mild, 5 – very strong."
                ),
            "context.no_period" to ("valimata" to "not selected"),
            "allergen.name_label" to ("Allergeen" to "Allergen")
        )

        translations.forEach { (key, values) ->
            assertEquals(values.first, AppStrings.get(key, AppLanguage.ET))
            assertEquals(values.second, AppStrings.get(key, AppLanguage.EN))
        }
    }

    @Test
    fun `reworded Estonian and English texts read as specified`() {
        val translations = mapOf(
            "settings.account.delete_body" to (
                "See kustutab jäädavalt kõik sinu andmed ja logib sind välja. Seda tegevust ei saa tagasi võtta." to
                    "This will permanently delete all your data and sign you out. This action cannot be undone."
                ),
            "catalog.edit_symptom" to ("Muuda sümptomit" to "Edit symptom"),
            "forecast.date.horizon_info" to (
                "Prognoos algab valitud asukohas viimasele mõõdetud päevale järgnevast päevast. " +
                    "Kui Open-Meteo prognoos hõlmab vähem päevi, kuvatakse ainult olemasolevad päevad." to
                    "The forecast starts after the last measured day for the selected location. " +
                    "If the Open-Meteo forecast provides fewer days, only available days are shown."
                ),
            "quickmark.custom_hint" to (
                "Sisesta emoji (võid selle ka kopeerida ja kleepida):" to "Enter an emoji (copy and paste works too):"
                ),
            "calendar.legend.medication" to ("Aktiivne ravim" to "Active medication"),
            "analysis.prognosed_label" to ("Prognoositud" to "Forecast"),
            "severity.thresholds.unit_note" to (
                "Kõik väärtused ühikus {unit} — õietolmuteradena, Alternaria puhul eostena." to
                    "All values in {unit} — oie grains, or spores for Alternaria."
                ),
            "entry.quick_marks_hint" to (
                "Vali kellaaeg või kogu päev; salvestub kohe." to "Choose a time of day or the whole day; saves immediately."
                )
        )

        translations.forEach { (key, values) ->
            assertEquals(values.first, AppStrings.get(key, AppLanguage.ET))
            assertEquals(values.second, AppStrings.get(key, AppLanguage.EN))
        }
    }

    @Test
    fun `texts that used to be hard-coded in one language resolve in both`() {
        val translations = mapOf(
            "error.generic" to ("Midagi läks valesti." to "Something went wrong."),
            "settings.attribution" to (
                "Allikad: ohuseire.ee (mõõdetud), Open-Meteo / CAMS (prognoos)" to
                    "Sources: ohuseire.ee (measured), Open-Meteo / CAMS (forecast)"
                ),
            "oie.symptoms_selected_count" to ("{count} valitud" to "{count} selected"),
            "analysis.indicators_selected_count" to ("{selected}/{total} indikaatorit" to "{selected}/{total} indicators"),
            "notif.system_channel_name" to ("Konto ja seoste muudatused" to "Account and link changes"),
            "diary.person_chip.linked_child" to ("seotud laps" to "linked child")
        )

        translations.forEach { (key, values) ->
            assertEquals(values.first, AppStrings.get(key, AppLanguage.ET))
            assertEquals(values.second, AppStrings.get(key, AppLanguage.EN))
        }
    }
}
