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

    @get:Rule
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
        composeTestRule.onNodeWithText("1 / 4 (päeval sümptomid / kokkupuude)").assertIsDisplayed()
        composeTestRule.onNodeWithText("2 / 4 (päeval sümptomid / kokkupuude)").assertIsDisplayed()
        
        composeTestRule.onNodeWithText(AppStrings.get("analysis.effectiveness.interpretation.disclaimer", AppLanguage.ET)).assertIsDisplayed()
        
        composeTestRule.onNodeWithText("25 protsendipunkti vähem sümptomeid").assertDoesNotExist()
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
        
        composeTestRule.onNodeWithText("33 protsendipunkti vähem sümptomeid").assertDoesNotExist()
    }

    @Test
    fun halfUpDifferenceIsIdenticalInVisibleAndAssistiveOutput() {
        val analysis = EffectivenessAnalysis(
            timeline = listOf(timelineDay),
            oieComparisons = listOf(
                OieComparison(
                    indicator = OieIndicator.BIRCH,
                    evidence = ComparisonEvidence.Comparable(
                        medicationStats = MedicationCohortStats(MedicationCohort.MEDICATION, 1, 8, 0.125f),
                        nonMedicationStats = MedicationCohortStats(MedicationCohort.NON_MEDICATION, 2, 8, 0.25f),
                        difference = -0.125f
                    )
                )
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MedicationComparisonOverview(
                    uiState = EffectivenessTimelineUiState.Success(analysis),
                    onRetry = {}
                )
            }
        }

        composeTestRule.onNodeWithText("13%").assertIsDisplayed()
        
        composeTestRule.onNodeWithTag("comparison-descriptive-text").assertDoesNotExist()
    }

    @Test
    fun thresholdDialogOpensAndCloses() {
        val analysis = EffectivenessAnalysis(timeline = emptyList(), oieComparisons = emptyList())
        val etTitle = AppStrings.get("analysis.effectiveness.threshold_dialog.title", AppLanguage.ET)
        val infoCd = AppStrings.get("analysis.effectiveness.info_cd", AppLanguage.ET)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MedicationComparisonOverview(
                    uiState = EffectivenessTimelineUiState.Success(analysis),
                    onRetry = {}
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(infoCd).performClick()
        composeTestRule.onNodeWithText(etTitle).assertIsDisplayed()

        composeTestRule.onNodeWithText("OK").performClick()
        composeTestRule.onNodeWithText(etTitle).assertDoesNotExist()
    }

    @Test
    fun showsProgressWhenInsufficient() {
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
        composeTestRule.onNodeWithText("1 / 2 (päeval sümptomid / kokkupuude)").assertIsDisplayed()
        composeTestRule.onNodeWithText("0 / 0 (päeval sümptomid / kokkupuude)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Ravimiga: 2/3 · Ravimita: 0/3").assertIsDisplayed()
    }

    @Test
    fun showsNoExposureDaysWhenZero() {
        val analysis = EffectivenessAnalysis(
            timeline = listOf(timelineDay),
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
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MedicationComparisonOverview(
                    uiState = EffectivenessTimelineUiState.Success(analysis),
                    onRetry = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Mõõdetud kokkupuutepäevi pole").assertIsDisplayed()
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
            listOf(OieComparison(OieIndicator.BIRCH, ComparisonEvidence.Insufficient(medStats, nonMedStats)))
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

        composeTestRule.onNodeWithContentDescription("Birch, With medication (2 päeva): 1/2 (days with symptoms / exposure), 2/3, not selected").performClick()
        composeTestRule.onNodeWithContentDescription("Birch, With medication (2 päeva): 1/2 (days with symptoms / exposure), 2/3, selected").assertIsSelected()
        composeTestRule.onNodeWithText("Highlighted days").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("Birch, With medication (2 päeva): 1/2 (days with symptoms / exposure), 2/3, selected").performClick()
        composeTestRule.onNodeWithText("Highlighted days").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Birch, With medication (2 päeva): 1/2 (days with symptoms / exposure), 2/3, not selected").performClick()

        composeTestRule.onNodeWithContentDescription("Birch, Without medication (1 päev): 0/1 (days with symptoms / exposure), 1/3, not selected").performClick()
        composeTestRule.onNodeWithContentDescription("Birch, With medication (2 päeva): 1/2 (days with symptoms / exposure), 2/3, not selected").assertIsNotSelected()
        composeTestRule.onNodeWithContentDescription("Birch, Without medication (1 päev): 0/1 (days with symptoms / exposure), 1/3, selected").assertIsSelected()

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
            listOf(OieComparison(OieIndicator.BIRCH, ComparisonEvidence.Insufficient(medStats, medStats.copy(cohort = MedicationCohort.NON_MEDICATION))))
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
