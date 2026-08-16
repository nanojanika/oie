package ee.nano.ui.analysis

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.*
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.ui.analysis.components.MedicationComparisonOverview
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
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

        composeTestRule.onNodeWithText("25%").assertIsDisplayed()
        composeTestRule.onNodeWithText("50%").assertIsDisplayed()
        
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

        composeTestRule.onNodeWithText("33%").assertIsDisplayed()
        composeTestRule.onNodeWithText("67%").assertIsDisplayed()
    }

    @Test
    fun showsConsolidatedInsufficientCard() {
        val analysis = EffectivenessAnalysis(
            timeline = listOf(timelineDay),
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
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MedicationComparisonOverview(
                    uiState = EffectivenessTimelineUiState.Success(analysis),
                    onRetry = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Võrdluseks pole veel piisavalt andmeid").assertIsDisplayed()
        val explanation = AppStrings.get("analysis.effectiveness.threshold_dialog.body", AppLanguage.ET)
        composeTestRule.onNodeWithText(explanation).assertIsDisplayed()
        composeTestRule.onNodeWithText(OieIndicator.BIRCH.displayName(AppLanguage.ET)).assertIsDisplayed()
    }

    @Test
    fun selectionCanBeReplacedToggledAndCleared() {
        val medStats = MedicationCohortStats(
            MedicationCohort.MEDICATION,
            1,
            2,
            0.5f,
            setOf("2026-06-01", "2026-06-02"),
            setOf("2026-06-01")
        )
        val nonMedStats = MedicationCohortStats(
            MedicationCohort.NON_MEDICATION,
            0,
            1,
            0f,
            setOf("2026-06-03"),
            emptySet()
        )
        val analysis = EffectivenessAnalysis(
            listOf(timelineDay),
            listOf(OieComparison(OieIndicator.BIRCH, ComparisonEvidence.Comparable(medStats, nonMedStats, 0.5f)))
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                var selected by remember { mutableStateOf<SelectedComparisonEvidence?>(null) }
                MedicationComparisonOverview(
                    uiState = EffectivenessTimelineUiState.Success(analysis),
                    selectedEvidence = selected,
                    onSelectEvidence = { indicator, cohort ->
                        selected = if (selected?.indicator == indicator && selected?.cohort == cohort) {
                            null
                        } else {
                            val stats = if (cohort == MedicationCohort.MEDICATION) medStats else nonMedStats
                            SelectedComparisonEvidence(indicator, cohort, stats.exposedDates, stats.overlapDates, ComparisonEvidenceType.SYMPTOM_OVERLAP)
                        }
                    },
                    onClearSelection = { selected = null },
                    onRetry = {}
                )
            }
        }

        val birchMedDesc = "Birch, With medication: 50%, 1/2, not selected"
        val birchMedSelectedDesc = "Birch, With medication: 50%, 1/2, selected"
        val birchNonMedDesc = "Birch, Without medication: 0%, 0/1, not selected"
        val birchNonMedSelectedDesc = "Birch, Without medication: 0%, 0/1, selected"

        composeTestRule.onNodeWithContentDescription(birchMedDesc).performClick()
        composeTestRule.onNodeWithContentDescription(birchMedSelectedDesc).assertIsSelected()
        composeTestRule.onNodeWithText("Highlighted days").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription(birchMedSelectedDesc).performClick()
        composeTestRule.onNodeWithText("Highlighted days").assertDoesNotExist()
        
        composeTestRule.onNodeWithContentDescription(birchMedDesc).performClick()
        composeTestRule.onNodeWithContentDescription(birchNonMedDesc).performClick()
        
        composeTestRule.onNodeWithContentDescription(birchMedDesc).assertIsNotSelected()
        composeTestRule.onNodeWithContentDescription(birchNonMedSelectedDesc).assertIsSelected()

        composeTestRule.onNodeWithText("Clear selection").performClick()
        composeTestRule.onNodeWithText("Highlighted days").assertDoesNotExist()
    }

    @Test
    fun legendItemsActAsRadioButtons() {
        val medStats = MedicationCohortStats(
            MedicationCohort.MEDICATION,
            1,
            2,
            0.5f,
            setOf("2026-06-01", "2026-06-02"),
            setOf("2026-06-01")
        )
        val analysis = EffectivenessAnalysis(
            listOf(timelineDay),
            listOf(OieComparison(OieIndicator.BIRCH, ComparisonEvidence.Comparable(medStats, medStats.copy(cohort = MedicationCohort.NON_MEDICATION), 0f)))
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                var selected by remember { mutableStateOf<SelectedComparisonEvidence?>(
                    SelectedComparisonEvidence(OieIndicator.BIRCH, MedicationCohort.MEDICATION, medStats.exposedDates, medStats.overlapDates, ComparisonEvidenceType.SYMPTOM_OVERLAP)
                ) }
                MedicationComparisonOverview(
                    uiState = EffectivenessTimelineUiState.Success(analysis),
                    selectedEvidence = selected,
                    onSelectEvidenceType = { type ->
                        selected = selected?.copy(filter = type)
                    },
                    onRetry = {}
                )
            }
        }

        val overlapText = AppStrings.get("analysis.effectiveness.legend.overlap", AppLanguage.ET)
        val exposureText = AppStrings.get("analysis.effectiveness.legend.exposure", AppLanguage.ET)

        composeTestRule.onNodeWithText(overlapText).assertIsSelected()
        composeTestRule.onNodeWithText(exposureText).assertIsNotSelected()

        composeTestRule.onNodeWithText(exposureText).performClick()

        composeTestRule.onNodeWithText(overlapText).assertIsNotSelected()
        composeTestRule.onNodeWithText(exposureText).assertIsSelected()
    }
}
