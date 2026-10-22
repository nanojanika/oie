package ee.nano.ui.forecast

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.PollenForecastDay
import ee.nano.domain.model.PollenForecastSpecies
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ForecastDayCardBehaviourTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `a lone reading below one shows its chip and a total of one`() {
        setContent(AppLanguage.ET) {
            ForecastDayValueCard(day = day("2026-05-11", species("BIRCH", 0.4)))
        }

        composeRule.onNodeWithText("0.4").assertExists()
        composeRule.onNodeWithContentDescription("Kokku 1, Madal").assertExists()
        composeRule.onNode(dayTotal(0, AppLanguage.ET)).assertDoesNotExist()
    }

    @Test
    fun `an all-zero day keeps a zero total`() {
        setContent(AppLanguage.ET) {
            ForecastDayValueCard(day = day("2026-05-11", species("BIRCH", 0.0), species("GRASS", 0.0)))
        }

        composeRule.onNodeWithContentDescription("Kokku 0, Ei tuvastatud").assertExists()
        composeRule.onNodeWithText(AppStrings.get("severity.none", AppLanguage.ET)).assertExists()
    }

    @Test
    fun `a day with no visible species says the forecast is missing in Estonian`() =
        assertNoVisibleSpecies(AppLanguage.ET, "Prognoos puudub")

    @Test
    fun `a day with no visible species says the forecast is missing in English`() =
        assertNoVisibleSpecies(AppLanguage.EN, "No forecast")

    @Test
    fun `a hidden species beside a missing visible one shows the note once`() {
        setContent(AppLanguage.ET) {
            ForecastDayValueCard(
                day = day("2026-05-11", species("BIRCH", 12.0, visibility = "hidden"), species("GRASS", null))
            )
        }

        composeRule.onAllNodesWithText("Prognoos puudub").assertCountEquals(1)
        composeRule.onNode(anyDayTotal(AppLanguage.ET)).assertDoesNotExist()
    }

    private fun assertNoVisibleSpecies(lang: AppLanguage, text: String) {
        setContent(lang) {
            Column {
                ForecastDayValueCard(day = day("2026-05-11", species("BIRCH", 12.0, visibility = "hidden")))
                ForecastDayValueCard(day = day("2026-05-12"))
            }
        }

        composeRule.onNodeWithText("11.05.2026").assertExists()
        composeRule.onNodeWithText("12.05.2026").assertExists()
        composeRule.onAllNodesWithText(text).assertCountEquals(2)
        composeRule.onNode(anyDayTotal(lang)).assertDoesNotExist()
        composeRule.onNodeWithText(AppStrings.get("severity.none", lang)).assertDoesNotExist()
        composeRule.onNodeWithText("12.0").assertDoesNotExist()
    }

    private fun dayTotal(total: Int, lang: AppLanguage) = hasContentDescription(
        AppStrings.get("severity.day_total_cd", lang).substringBefore("{level}").replace("{total}", "$total"),
        substring = true
    )

    private fun anyDayTotal(lang: AppLanguage) =
        hasContentDescription(AppStrings.get("severity.day_total_cd", lang).substringBefore("{total}"), substring = true)

    private fun setContent(lang: AppLanguage, content: @Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme { content() }
            }
        }
    }

    private fun day(date: String, vararg species: PollenForecastSpecies) =
        PollenForecastDay(date = date, validFrom = null, validTo = null, species = species.toList())

    private fun species(key: String, value: Double?, visibility: String = "visible"): PollenForecastSpecies {
        val indicator = PollenIndicator.fromSpeciesKey(key)!!
        return PollenForecastSpecies(
            speciesKey = key,
            labelEt = indicator.displayNameEt,
            labelEn = indicator.displayNameEn,
            value = value,
            unit = "grains/m3",
            trend = null,
            quality = null,
            isAvailable = value != null,
            disposition = null,
            visibility = visibility,
            forecastLabel = null
        )
    }
}
