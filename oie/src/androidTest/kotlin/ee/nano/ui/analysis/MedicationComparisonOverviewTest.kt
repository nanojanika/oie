package ee.nano.ui.analysis

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.ext.junit.runners.AndroidJUnit4
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.*
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.ui.analysis.components.MedicationComparisonOverview
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MedicationComparisonOverviewTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun showsRatePercentageWhenComparable() {
        val analysis = EffectivenessAnalysis(
            timeline = emptyList(),
            oieComparisons = listOf(
                OieComparison(
                    indicator = OieIndicator.BIRCH,
                    evidence = ComparisonEvidence.Comparable(
                        medicationStats = MedicationCohortStats(MedicationCohort.MEDICATION, 1, 4, 0.25f),
                        nonMedicationStats = MedicationCohortStats(MedicationCohort.NON_MEDICATION, 2, 4, 0.5f),
                        differencePercentagePoints = 25
                    )
                )
            )
        )

        composeTestRule.setContent {
            MedicationComparisonOverview(
                uiState = EffectivenessTimelineUiState.Success(analysis),
                onRetry = {}
            )
        }

        composeTestRule.onNodeWithText("25%").assertIsDisplayed()
        composeTestRule.onNodeWithText("50%").assertIsDisplayed()
        composeTestRule.onNodeWithText("25% vähem sümptomeid").assertIsDisplayed()
    }

    @Test
    fun showsProgressWhenInsufficient() {
        val analysis = EffectivenessAnalysis(
            timeline = emptyList(),
            oieComparisons = listOf(
                OieComparison(
                    indicator = OieIndicator.BIRCH,
                    evidence = ComparisonEvidence.Insufficient(
                        medicationStats = MedicationCohortStats(MedicationCohort.MEDICATION, 1, 2, 0.5f),
                        nonMedicationStats = MedicationCohortStats(MedicationCohort.NON_MEDICATION, 0, 0, 0f)
                    )
                )
            )
        )

        composeTestRule.setContent {
            MedicationComparisonOverview(
                uiState = EffectivenessTimelineUiState.Success(analysis),
                onRetry = {}
            )
        }

        composeTestRule.onNodeWithText("2/3 päeva").assertIsDisplayed()
        composeTestRule.onNodeWithText("0/3 päeva").assertIsDisplayed()
        composeTestRule.onNodeWithText("Andmeid on vähe").assertIsDisplayed()
    }

    @Test
    fun showsNoExposureDaysWhenZero() {
        val analysis = EffectivenessAnalysis(
            timeline = emptyList(),
            oieComparisons = listOf(
                OieComparison(
                    indicator = OieIndicator.BIRCH,
                    evidence = ComparisonEvidence.Insufficient(
                        medicationStats = MedicationCohortStats(MedicationCohort.MEDICATION, 0, 0, 0f),
                        nonMedicationStats = MedicationCohortStats(MedicationCohort.NON_MEDICATION, 0, 0, 0f)
                    )
                )
            )
        )

        composeTestRule.setContent {
            MedicationComparisonOverview(
                uiState = EffectivenessTimelineUiState.Success(analysis),
                onRetry = {}
            )
        }

        composeTestRule.onNodeWithText("Mõõdetud kokkupuutepäevi pole").assertIsDisplayed()
    }
}
