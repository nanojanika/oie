package ee.nano.ui.analysis

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.*
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.ui.analysis.components.MedicationComparisonOverview
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import androidx.compose.ui.semantics.SemanticsProperties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MedicationComparisonOverviewTest {

    @Rule
    @JvmField
    val composeTestRule = createComposeRule()

    private val timelineDay = DailyEffectiveness(
        date = "2026-06-01",
        dominantOie = OieIndicator.BIRCH,
        oieSeverity = OieSeverity.LOW,
        hasSymptoms = false,
        symptoms = emptyList(),
        takenMedication = false,
        medications = emptyList()
    )

    @Test
    fun showsRatePercentageWhenComparable() {
        val analysis = EffectivenessAnalysis(
            timeline = listOf(timelineDay),
            oieComparisons = listOf(
                OieComparison(
                    indicator = OieIndicator.BIRCH,
                    evidence = ComparisonEvidence.Comparable(
                        medicationStats = MedicationCohortStats(MedicationCohort.MEDICATION, 1, 4, 0.25f),
                        nonMedicationStats = MedicationCohortStats(MedicationCohort.NON_MEDICATION, 2, 4, 0.5f),
                        difference = -0.25f
                    )
                )
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MedicationComparisonOverview(
                    uiState = EffectivenessTimelineUiState.Success(analysis),
                    onRetry = {}
                )
            }
        }

        composeTestRule.onNodeWithText("25%", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("50%", substring = true).assertIsDisplayed()
        
        composeTestRule.onNodeWithText("Detailne ülevaade").assertIsDisplayed()
        
        composeTestRule.onNodeWithText(AppStrings.get("analysis.effectiveness.interpretation.disclaimer", AppLanguage.ET)).assertIsDisplayed()
    }

    @Test
    fun showsHalfUpRoundingInUI() {
        val analysis = EffectivenessAnalysis(
            timeline = listOf(timelineDay),
            oieComparisons = listOf(
                OieComparison(
                    indicator = OieIndicator.BIRCH,
                    evidence = ComparisonEvidence.Comparable(
                        medicationStats = MedicationCohortStats(MedicationCohort.MEDICATION, 1, 3, 0.3333f),
                        nonMedicationStats = MedicationCohortStats(MedicationCohort.NON_MEDICATION, 2, 3, 0.6666f),
                        difference = -0.3333f
                    )
                )
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MedicationComparisonOverview(
                    uiState = EffectivenessTimelineUiState.Success(analysis),
                    onRetry = {}
                )
            }
        }

        composeTestRule.onNodeWithText("33%", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("67%", substring = true).assertIsDisplayed()
    }

    @Test
    fun selectionCanBeReplacedToggledAndCleared() {
        val analysis = EffectivenessAnalysis(
            timeline = listOf(timelineDay),
            oieComparisons = listOf(
                OieComparison(
                    indicator = OieIndicator.BIRCH,
                    evidence = ComparisonEvidence.Comparable(
                        medicationStats = MedicationCohortStats(MedicationCohort.MEDICATION, 1, 4, 0.25f),
                        nonMedicationStats = MedicationCohortStats(MedicationCohort.NON_MEDICATION, 2, 4, 0.5f),
                        difference = -0.25f
                    )
                )
            )
        )
        var selection by mutableStateOf<SelectedComparisonEvidence?>(null)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MedicationComparisonOverview(
                    uiState = EffectivenessTimelineUiState.Success(analysis),
                    onRetry = {},
                    selectedEvidence = selection,
                    onSelectEvidence = { indicator, cohort ->
                        selection = if (selection?.indicator == indicator && selection?.cohort == cohort) null
                        else SelectedComparisonEvidence(indicator, cohort, emptySet(), emptySet())
                    },
                    onClearSelection = { selection = null }
                )
            }
        }

        val med = composeTestRule.onNodeWithTag("evidence-header-BIRCH-MEDICATION")
        val nonMed = composeTestRule.onNodeWithTag("evidence-header-BIRCH-NON_MEDICATION")
        val clear = composeTestRule.onNodeWithTag("evidence-selection-clear")
        val selected = AppStrings.get("analysis.effectiveness.selection.selected", AppLanguage.ET)
        val notSelected = AppStrings.get("analysis.effectiveness.selection.not_selected", AppLanguage.ET)

        med.assertIsNotSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, notSelected))
        clear.assertDoesNotExist()

        med.performClick()
        med.assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, selected))
        nonMed.assertIsNotSelected()
        clear.assertIsDisplayed()
        assertEquals(MedicationCohort.MEDICATION, selection?.cohort)

        nonMed.performClick()
        med.assertIsNotSelected()
        nonMed.assertIsSelected()
        assertEquals(MedicationCohort.NON_MEDICATION, selection?.cohort)

        nonMed.performClick()
        nonMed.assertIsNotSelected()
        clear.assertDoesNotExist()
        assertNull(selection)

        med.performClick()
        clear.performClick()
        med.assertIsNotSelected()
        clear.assertDoesNotExist()
        assertNull(selection)
    }
}
