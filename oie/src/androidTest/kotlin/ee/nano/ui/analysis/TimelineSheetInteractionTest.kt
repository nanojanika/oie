package ee.nano.ui.analysis

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.MedicationCohort
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.ui.analysis.components.EffectivenessTimeline
import ee.nano.ui.analysis.components.DailySummaryBottomSheet
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimelineSheetInteractionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    @OptIn(ExperimentalMaterial3Api::class)
    fun tappingTimelineOpensDailySummarySheet() {
        val day = DailyEffectiveness(
            date = "2026-08-10",
            dominantOie = OieIndicator.BIRCH,
            oieSeverity = OieSeverity.HIGH,
            hasSymptoms = true,
            symptoms = listOf("sneezing"),
            takenMedication = true,
            medications = listOf("Cetirizine"),
            oieMeasurements = mapOf(OieIndicator.BIRCH to 20f, OieIndicator.GRASS to 5f)
        )
        val selectedEvidence = SelectedComparisonEvidence(
            indicator = OieIndicator.GRASS,
            cohort = MedicationCohort.MEDICATION,
            exposedDates = setOf(day.date),
            overlapDates = setOf(day.date),
            filter = ComparisonEvidenceType.SYMPTOM_OVERLAP
        )

        composeTestRule.setContent {
            val selected = remember { mutableStateOf<DailyEffectiveness?>(null) }
            EffectivenessTimeline(
                uiState = EffectivenessTimelineUiState.Success(EffectivenessAnalysis(listOf(day), emptyList())),
                selectedEvidence = selectedEvidence,
                onRetry = {},
                onDayClick = { selected.value = it }
            )

            if (selected.value != null) {
                DailySummaryBottomSheet(
                    dayData = selected.value,
                    selectedEvidence = selectedEvidence,
                    onDismissRequest = { selected.value = null }
                )
            }
        }

        val expectedDesc = "2026-08-10: Õietolm: Kask (Kõrge), Sümptomid märgitud, Ravim võetud. Kõrrelised, Ravimiga, sümptomitega kokkupuude"
        composeTestRule.onNodeWithContentDescription(expectedDesc).assertIsSelected().performClick()

        composeTestRule.onNodeWithText("Valitud õietolmu tõend").assertIsDisplayed()
        composeTestRule.onNodeWithText("Kõrrelised · 5 tk/m³ · Ravimiga · sümptomitega kokkupuude").assertIsDisplayed()
    }
}
