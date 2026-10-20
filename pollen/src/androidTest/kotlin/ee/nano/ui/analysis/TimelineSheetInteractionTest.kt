package ee.nano.ui.analysis

import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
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
            dominantPollen = PollenIndicator.BIRCH,
            pollenSeverity = PollenSeverity.HIGH,
            hasSymptoms = true,
            symptoms = listOf(SymptomRecord(nameEt = "aevastamine", icon = "🤧")),
            isMedicationDay = true,
            medications = listOf(MedicationRecord(name = "Cetirizine")),
            pollenMeasurements = mapOf(PollenIndicator.BIRCH to 20f, PollenIndicator.GRASS to 5f)
        )
        val selectedEvidence = SelectedComparisonEvidence(
            indicator = PollenIndicator.GRASS,
            cohort = MedicationCohort.MEDICATION,
            exposedDates = setOf(day.date),
            overlapDates = setOf(day.date)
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
                    timeline = listOf(day),
                    initialDate = selected.value?.date,
                    selectedEvidence = selectedEvidence,
                    onDismissRequest = { selected.value = null },
                    onLanguageChanged = {}
                )
            }
        }

        val expectedDesc = "10. august 2026: Õietolm: Kask (Kõrge), Sümptomid märgitud, Ravimipäev. Kõrrelised, Ravimiga, sümptomitega kokkupuude, kokkupuude ilma sümptomiteta"
        composeTestRule.onNodeWithContentDescription(expectedDesc).assertIsSelected().performClick()

        composeTestRule.onNodeWithText("Valitud õietolmu tõend").assertIsDisplayed()
        composeTestRule.onNodeWithText("Kõrrelised · 5 tk/m³ · Ravimiga · sümptomitega kokkupuude, kokkupuude ilma sümptomiteta").assertIsDisplayed()
    }
}
