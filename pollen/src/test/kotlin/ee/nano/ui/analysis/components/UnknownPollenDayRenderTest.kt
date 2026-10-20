package ee.nano.ui.analysis.components

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnknownPollenDayRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun day(date: String, unknown: Boolean) = DailyEffectiveness(
        date = date,
        dominantPollen = null,
        pollenSeverity = PollenSeverity.NONE,
        hasSymptoms = false,
        symptoms = emptyList(),
        isMedicationDay = false,
        medications = emptyList(),
        isPollenUnknown = unknown
    )

    private fun setTimeline(analysis: EffectivenessAnalysis) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    EffectivenessTimeline(uiState = EffectivenessTimelineUiState.Success(analysis), onRetry = {})
                }
            }
        }
    }

    private fun setComparison(analysis: EffectivenessAnalysis) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    MedicationComparisonOverview(uiState = EffectivenessTimelineUiState.Success(analysis), onRetry = {})
                }
            }
        }
    }

    @Test
    fun `an unknown day shows its caption, TalkBack text and the legend`() {
        setTimeline(EffectivenessAnalysis(listOf(day("2026-09-01", unknown = true), day("2026-09-02", unknown = false)), emptyList()))

        composeRule.onNodeWithText("Unknown").assertIsDisplayed()
        composeRule.onNode(hasContentDescription("1 September 2026: Pollen: could not be loaded (Unknown)", substring = true))
            .assertIsDisplayed()
        composeRule.onNodeWithTag(TIMELINE_UNKNOWN_LEGEND_TAG)
            .assertIsDisplayed()
        composeRule.onNodeWithText(AppStrings.get("timeline.legend.unknown", AppLanguage.EN)).assertIsDisplayed()
    }

    @Test
    fun `no legend without an unknown day`() {
        setTimeline(EffectivenessAnalysis(listOf(day("2026-09-02", unknown = false)), emptyList()))

        assertTrue(composeRule.onAllNodesWithTag(TIMELINE_UNKNOWN_LEGEND_TAG).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `the comparison names a failed selected city`() {
        setComparison(
            EffectivenessAnalysis(
                listOf(day("2026-09-01", unknown = true)),
                emptyList(),
                unavailableStations = setOf(PollenStation.TARTU),
                selectedStation = PollenStation.TARTU
            )
        )

        composeRule.onNodeWithTag(MEDICATION_COMPARISON_UNAVAILABLE_NOTE_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Could not load pollen data for Tartu.", substring = true).assertIsDisplayed()
    }

    @Test
    fun `no comparison note when the selected city loaded`() {
        setComparison(
            EffectivenessAnalysis(
                listOf(day("2026-09-01", unknown = true)),
                emptyList(),
                unavailableStations = setOf(PollenStation.TALLINN),
                selectedStation = PollenStation.TARTU
            )
        )

        assertTrue(
            composeRule.onAllNodesWithTag(MEDICATION_COMPARISON_UNAVAILABLE_NOTE_TAG).fetchSemanticsNodes().isEmpty()
        )
    }
}
