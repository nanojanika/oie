package ee.nano.ui.forecast

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenTrend
import ee.nano.domain.model.PollenDataPoint
import ee.nano.domain.model.PollenForecastDay
import ee.nano.domain.model.PollenForecastSnapshot
import ee.nano.domain.model.PollenForecastSpecies
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.PollenStats
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ForecastViewsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun estonianDayWithEveryVisibleSpeciesMissingSaysSoWithoutATotal() = assertAllMissing(AppLanguage.ET)

    @Test
    fun englishDayWithEveryVisibleSpeciesMissingSaysSoWithoutATotal() = assertAllMissing(AppLanguage.EN)

    @Test
    fun estonianMixedDayTotalsOnlyReadingsAndNamesTheMissingSpecies() = assertMixed(AppLanguage.ET)

    @Test
    fun englishMixedDayTotalsOnlyReadingsAndNamesTheMissingSpecies() = assertMixed(AppLanguage.EN)

    @Test
    fun estonianAllZeroDayIsNotDetectedWithAZeroTotal() = assertAllZero(AppLanguage.ET)

    @Test
    fun englishAllZeroDayIsNotDetectedWithAZeroTotal() = assertAllZero(AppLanguage.EN)

    @Test
    fun estonianTrendsShowAMissingRowForASpeciesWithoutAnyValue() = assertTrends(AppLanguage.ET)

    @Test
    fun englishTrendsShowAMissingRowForASpeciesWithoutAnyValue() = assertTrends(AppLanguage.EN)

    @Test
    fun trendsBannerWithoutAMeasuredDateShowsTheModelLineAndTheMedicalNote() {
        val lang = AppLanguage.ET
        val state = content(days = listOf(day("2026-05-11", species("BIRCH", 12.0))))
        setContent(lang) { TrendsView(state = state, lastMeasuredDate = null) }

        val modelLine = AppStrings.get("forecast.source.modelForecastFetched", lang).replace("{date}", "10.05.2026")
        composeRule.onNodeWithText(modelLine).assertIsDisplayed()
        composeRule.onNodeWithText(AppStrings.get("forecast.disclaimer.medical", lang)).assertIsDisplayed()
        composeRule.onNodeWithText(AppStrings.get("forecast.source.latestMeasuredForModel", lang), substring = true)
            .assertDoesNotExist()
    }

    @Test
    fun valuesViewRendersACardPerSelectableDay() {
        val lang = AppLanguage.ET
        val state = content(
            days = listOf(
                day("2026-05-11", species("BIRCH", 12.0)),
                day("2026-05-12", species("BIRCH", null))
            ),
            partialSpeciesKeys = listOf("GRASS", "MUGWORT")
        )
        setContent(lang) { ValuesView(state = state, lastMeasuredDate = "2026-05-10") }

        composeRule.onNodeWithText(AppStrings.get("forecast.disclaimer.medical", lang)).assertExists()
        val list = composeRule.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasText("11.05.2026"))
        composeRule.onNodeWithText("11.05.2026").assertIsDisplayed()
        composeRule.onNode(dayTotal(12, lang)).assertIsDisplayed()
        list.performScrollToNode(hasText("12.05.2026"))
        composeRule.onNodeWithText("12.05.2026").assertIsDisplayed()
        composeRule.onNodeWithText(missing(lang)).assertIsDisplayed()
        list.performScrollToNode(hasText(partialTitle(lang)))
        composeRule.onNodeWithText(partialTitle(lang)).assertIsDisplayed()
        composeRule.onNodeWithText(partialNames(lang)).assertIsDisplayed()
    }

    @Test
    fun unavailableSpeciesWithAValueCountsAsMissing() {
        val lang = AppLanguage.ET
        setContent(lang) {
            ForecastDayValueCard(
                day = day("2026-05-11", species("BIRCH", 30.0, isAvailable = false), species("GRASS", 5.0))
            )
        }

        composeRule.onNode(dayTotal(5, lang)).assertIsDisplayed()
        composeRule.onNodeWithText("${missing(lang)}: ${speciesName("BIRCH", lang)}").assertIsDisplayed()
        composeRule.onNodeWithText("30.0").assertDoesNotExist()
        composeRule.onNodeWithText(label("BIRCH", lang)).assertDoesNotExist()
    }

    @Test
    fun zeroReadingsWithOneMissingKeepTheZeroTotalButAreNotADetectedVerdict() {
        val lang = AppLanguage.ET
        setContent(lang) {
            ForecastDayValueCard(day = day("2026-05-11", species("BIRCH", 0.0), species("GRASS", null)))
        }

        composeRule.onNode(dayTotal(0, lang)).assertIsDisplayed()
        composeRule.onNodeWithText("${missing(lang)}: ${speciesName("GRASS", lang)}").assertIsDisplayed()
        composeRule.onNodeWithText(notDetected(lang)).assertDoesNotExist()
    }

    @Test
    fun zeroReadingChipIsDroppedAndTheRestAreSortedHighestFirst() {
        val lang = AppLanguage.ET
        setContent(lang) {
            ForecastDayValueCard(
                day = day("2026-05-11", species("BIRCH", 5.0), species("GRASS", 20.0), species("ALDER", 0.0))
            )
        }

        composeRule.onNode(dayTotal(25, lang)).assertIsDisplayed()
        composeRule.onNodeWithText(label("ALDER", lang)).assertDoesNotExist()
        composeRule.onNodeWithText("0.0").assertDoesNotExist()
        val grassLeft = composeRule.onNodeWithText("20.0").fetchSemanticsNode().boundsInRoot.left
        val birchLeft = composeRule.onNodeWithText("5.0").fetchSemanticsNode().boundsInRoot.left
        assertTrue("grass 20.0 at $grassLeft must come before birch 5.0 at $birchLeft", grassLeft < birchLeft)
    }

    @Test
    fun severalMissingSpeciesAreNamedCommaSeparatedInDayOrder() {
        val lang = AppLanguage.EN
        setContent(lang) {
            ForecastDayValueCard(
                day = day("2026-05-11", species("BIRCH", 3.0), species("GRASS", null), species("ALDER", null))
            )
        }

        composeRule.onNodeWithText(
            "${missing(lang)}: ${speciesName("GRASS", lang)}, ${speciesName("ALDER", lang)}"
        ).assertIsDisplayed()
        composeRule.onNode(dayTotal(3, lang)).assertIsDisplayed()
    }

    @Test
    fun dayWithEverySpeciesHiddenOrNoSpeciesSaysTheForecastIsMissing() {
        val lang = AppLanguage.ET
        setContent(lang) {
            Column {
                ForecastDayValueCard(day = day("2026-05-11", species("BIRCH", 12.0, visibility = "hidden")))
                ForecastDayValueCard(day = day("2026-05-12"))
            }
        }

        composeRule.onNodeWithText("11.05.2026").assertIsDisplayed()
        composeRule.onNodeWithText("12.05.2026").assertIsDisplayed()
        composeRule.onAllNodesWithText(missing(lang)).assertCountEquals(2)
        composeRule.onNode(anyDayTotal(lang)).assertDoesNotExist()
        composeRule.onNodeWithText(notDetected(lang)).assertDoesNotExist()
        composeRule.onNodeWithText("12.0").assertDoesNotExist()
    }

    @Test
    fun singleReadingBelowOneShowsItsChipAndATotalOfOne() {
        val lang = AppLanguage.ET
        setContent(lang) {
            ForecastDayValueCard(day = day("2026-05-11", species("BIRCH", 0.4)))
        }

        composeRule.onNodeWithText("0.4").assertIsDisplayed()
        composeRule.onNodeWithText(notDetected(lang)).assertDoesNotExist()
        composeRule.onNode(dayTotal(1, lang)).assertIsDisplayed()
        composeRule.onNode(dayTotal(0, lang)).assertDoesNotExist()
    }

    private fun assertAllMissing(lang: AppLanguage) {
        setContent(lang) {
            ForecastDayValueCard(
                day = day(
                    "2026-05-11",
                    species("BIRCH", null),
                    species("GRASS", null, isAvailable = true),
                    species("ALDER", 40.0, visibility = "hidden")
                )
            )
        }

        composeRule.onNodeWithText(missing(lang)).assertIsDisplayed()
        composeRule.onNode(anyDayTotal(lang)).assertDoesNotExist()
        composeRule.onNodeWithText(notDetected(lang)).assertDoesNotExist()
    }

    private fun assertMixed(lang: AppLanguage) {
        setContent(lang) {
            ForecastDayValueCard(
                day = day(
                    "2026-05-11",
                    species("BIRCH", 12.4),
                    species("GRASS", null),
                    species("ALDER", 40.0, visibility = "hidden")
                )
            )
        }

        composeRule.onNode(dayTotal(12, lang)).assertIsDisplayed()
        composeRule.onNodeWithText("${missing(lang)}: ${speciesName("GRASS", lang)}").assertIsDisplayed()
        composeRule.onNodeWithText(label("BIRCH", lang)).assertIsDisplayed()
        composeRule.onNodeWithText("12.4").assertIsDisplayed()
        composeRule.onNodeWithText(label("ALDER", lang)).assertDoesNotExist()
        composeRule.onNodeWithText(speciesName("ALDER", lang), substring = true).assertDoesNotExist()
        composeRule.onNodeWithText(notDetected(lang)).assertDoesNotExist()
    }

    private fun assertAllZero(lang: AppLanguage) {
        setContent(lang) {
            ForecastDayValueCard(
                day = day(
                    "2026-05-11",
                    species("BIRCH", 0.0),
                    species("GRASS", 0.0),
                    species("ALDER", null, visibility = "hidden")
                )
            )
        }

        composeRule.onNodeWithText(notDetected(lang)).assertIsDisplayed()
        composeRule.onNode(dayTotal(0, lang)).assertIsDisplayed()
        composeRule.onNodeWithText(missing(lang), substring = true).assertDoesNotExist()
    }

    private fun assertTrends(lang: AppLanguage) {
        val birchStats = PollenStats(
            indicatorId = PollenIndicator.BIRCH.id,
            maxValue = 42f,
            avgValue = 30f,
            peakDate = "2026-05-12",
            totalReadings = 2,
            trend = PollenTrend.UP,
            dataPoints = listOf(
                PollenDataPoint("2026-05-11", 18f, isForecast = true),
                PollenDataPoint("2026-05-12", 42f, isForecast = true)
            )
        )
        val grassStats = birchStats.copy(
            indicatorId = PollenIndicator.GRASS.id,
            maxValue = 0f,
            avgValue = 0f,
            peakDate = "",
            totalReadings = 0,
            trend = PollenTrend.STABLE,
            dataPoints = emptyList()
        )
        val state = content(
            days = listOf(
                day("2026-05-11", species("BIRCH", 18.0), species("GRASS", null)),
                day("2026-05-12", species("BIRCH", 42.0), species("GRASS", null))
            ),
            stats = mapOf("BIRCH" to birchStats, "GRASS" to grassStats),
            latestMeasurements = mapOf(
                "BIRCH" to PollenMeasurement(
                    measured = "2026-05-10 00:00:00",
                    value = "42.0",
                    station = PollenForecastLocation.TALLINN.mappedStationId,
                    indicator = PollenIndicator.BIRCH.id,
                    isForecast = true
                )
            ),
            sortedSpeciesKeys = listOf("BIRCH", "GRASS"),
            partialSpeciesKeys = listOf("GRASS", "MUGWORT")
        )
        setContent(lang) {
            Box(Modifier.requiredHeight(3000.dp)) {
                TrendsView(state = state, lastMeasuredDate = "2026-05-10")
            }
        }

        val birch = PollenIndicator.BIRCH.displayName(lang)
        composeRule.onNodeWithText(birch).assertExists()
        composeRule.onNodeWithText("42.0").assertExists()
        composeRule.onNode(hasText(speciesName("GRASS", lang)) and hasText(missing(lang))).assertExists()
        composeRule.onNodeWithText(partialTitle(lang)).assertExists()
        composeRule.onNodeWithText(partialNames(lang)).assertExists()
        composeRule.onNodeWithText(infoTitle(lang)).assertExists()
        composeRule.onAllNodesWithText(missing(lang)).assertCountEquals(1)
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

    private fun content(
        days: List<PollenForecastDay>,
        stats: Map<String, PollenStats> = emptyMap(),
        latestMeasurements: Map<String, PollenMeasurement> = emptyMap(),
        sortedSpeciesKeys: List<String> = emptyList(),
        partialSpeciesKeys: List<String> = emptyList()
    ) = PollenForecastUiState.Content(
        selectedLocation = PollenForecastLocation.TALLINN,
        locations = PollenForecastLocation.entries,
        snapshot = PollenForecastSnapshot(
            locationId = "tallinn",
            locationName = "Tallinn",
            source = "open-meteo",
            runId = "run-1",
            modelRunAt = "2026-05-10T00:00:00Z",
            validFrom = days.first().date,
            validTo = days.last().date,
            aggregationMethod = "daily_max",
            thresholdVersion = null,
            coverageStatus = "complete",
            partial = false,
            speciesDispositions = emptyMap(),
            missingSpecies = emptyList(),
            failedSpecies = emptyList(),
            failedLocations = emptyList(),
            days = days
        ),
        selectableDays = days,
        partialSpeciesKeys = partialSpeciesKeys,
        stats = stats,
        latestMeasurements = latestMeasurements,
        sortedSpeciesKeys = sortedSpeciesKeys
    )

    private fun day(date: String, vararg species: PollenForecastSpecies) =
        PollenForecastDay(date = date, validFrom = null, validTo = null, species = species.toList())

    private fun species(
        key: String,
        value: Double?,
        isAvailable: Boolean = value != null,
        visibility: String = "visible"
    ): PollenForecastSpecies {
        val indicator = PollenIndicator.fromSpeciesKey(key)!!
        return PollenForecastSpecies(
            speciesKey = key,
            labelEt = indicator.displayNameEt,
            labelEn = indicator.displayNameEn,
            value = value,
            unit = "grains/m3",
            trend = null,
            quality = null,
            isAvailable = isAvailable,
            disposition = null,
            visibility = visibility,
            forecastLabel = null
        )
    }

    private fun label(key: String, lang: AppLanguage) =
        PollenIndicator.fromSpeciesKey(key)!!.displayName(lang)

    private fun speciesName(key: String, lang: AppLanguage) =
        AppStrings.get("forecast.species.${key.lowercase()}", lang)

    private fun partialTitle(lang: AppLanguage) = AppStrings.get("forecast.partial.title", lang)

    private fun partialNames(lang: AppLanguage) = "${speciesName("GRASS", lang)}, ${speciesName("MUGWORT", lang)}"

    private fun infoTitle(lang: AppLanguage) = AppStrings.get("forecast.species_info.title", lang)

    private fun missing(lang: AppLanguage) = AppStrings.get("forecast.value.missing", lang)

    private fun notDetected(lang: AppLanguage) = AppStrings.get("severity.none", lang)
}
