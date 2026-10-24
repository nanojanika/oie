package ee.nano.ui.pollen

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.PollenTrend
import ee.nano.domain.model.PollenDataPoint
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
class PollenCurrentTabTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun estonianTabShowsACardPerSpeciesInSortedOrderWithStationAndDates() = assertCurrentTab(AppLanguage.ET)

    @Test
    fun englishTabShowsACardPerSpeciesInSortedOrderWithStationAndDates() = assertCurrentTab(AppLanguage.EN)

    private fun assertCurrentTab(lang: AppLanguage) {
        val station = PollenStation.TARTU
        val state = PollenUiState.Success(
            measurements = listOf(
                measurement(PollenIndicator.BIRCH, "2026-05-09 00:00:00", "80"),
                measurement(PollenIndicator.BIRCH, "2026-05-10 00:00:00", "120"),
                measurement(PollenIndicator.GRASS, "2026-05-10 00:00:00", "5")
            ),
            stats = mapOf(
                PollenIndicator.BIRCH.id to PollenStats(
                    indicatorId = PollenIndicator.BIRCH.id,
                    maxValue = 300f,
                    avgValue = 150f,
                    peakDate = "2026-05-01",
                    totalReadings = 3,
                    trend = PollenTrend.DOWN,
                    dataPoints = listOf(
                        PollenDataPoint("2026-05-01", 300f),
                        PollenDataPoint("2026-05-09", 80f),
                        PollenDataPoint("2026-05-10", 120f)
                    )
                )
            ),
            sortedIndicatorIds = listOf(PollenIndicator.GRASS.id, PollenIndicator.BIRCH.id),
            station = station,
            lastMeasuredDate = "2026-05-10"
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    CurrentTab(
                        state = state,
                        selectedPreset = DateRangePreset.DAYS_30,
                        station = station,
                        lastMeasuredDate = state.lastMeasuredDate
                    )
                }
            }
        }

        composeRule.onNodeWithText(
            "${AppStrings.get("pollen.source.brand", lang)}  •  ${station.name(lang)}"
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            "${AppStrings.get("pollen.source.latestMeasured", lang)} 10.05.2026"
        ).assertIsDisplayed()

        val grass = PollenIndicator.GRASS.displayName(lang)
        val birch = PollenIndicator.BIRCH.displayName(lang)
        val list = composeRule.onNode(hasScrollToNodeAction())

        list.performScrollToNode(hasText(grass))
        composeRule.onNodeWithText(grass).assertIsDisplayed()
        val afterGrass = tops(grass, birch)
        list.performScrollToNode(hasText(birch))
        composeRule.onNodeWithText(birch).assertIsDisplayed()
        val afterBirch = tops(grass, birch)
        val compared = listOfNotNull(afterGrass, afterBirch)
        assertTrue("the two cards were never composed together", compared.isNotEmpty())
        compared.forEach { (grassTop, birchTop) ->
            assertTrue("grass card ($grassTop) must come before birch ($birchTop)", grassTop < birchTop)
        }

        composeRule.onNodeWithText("120").assertIsDisplayed()
        composeRule.onNodeWithText("80").assertDoesNotExist()
        composeRule.onNodeWithText("300").assertDoesNotExist()
        val unit = AppStrings.get("season.unit", lang)
        composeRule.onNodeWithText("300 $unit  •  01.05.2026").assertExists()
        composeRule.onAllNodesWithText(formatMeasuredTime("2026-05-10 00:00:00", lang)).assertCountEquals(2)
    }

    private fun tops(grass: String, birch: String): Pair<Float, Float>? {
        val g = composeRule.onAllNodesWithText(grass).fetchSemanticsNodes().singleOrNull() ?: return null
        val b = composeRule.onAllNodesWithText(birch).fetchSemanticsNodes().singleOrNull() ?: return null
        return g.boundsInRoot.top to b.boundsInRoot.top
    }

    private fun measurement(indicator: PollenIndicator, measured: String, value: String) = PollenMeasurement(
        measured = measured,
        value = value,
        station = PollenStation.TARTU.id,
        indicator = indicator.id
    )
}
