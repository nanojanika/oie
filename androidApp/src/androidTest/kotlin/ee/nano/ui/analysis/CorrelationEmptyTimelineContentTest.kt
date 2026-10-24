package ee.nano.ui.analysis

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Rule
import org.junit.Assert.assertTrue
import org.junit.Test

class CorrelationEmptyTimelineContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun markEvidenceShowsLiteralEstonianSectionHeadings() {
        assertMarkHeadings(
            language = AppLanguage.ET,
            comparisonHeading = "Sümptomite võrdlus ravimipäevadel",
            timelineHeading = "Salvestatud mustrite ajajoon"
        )
    }

    @Test
    fun markEvidenceShowsLiteralEnglishSectionHeadings() {
        assertMarkHeadings(
            language = AppLanguage.EN,
            comparisonHeading = "Symptom comparison on medication days",
            timelineHeading = "Recorded Patterns Timeline"
        )
    }

    @Test
    fun loadingTimelineIsVisibleWhenCorrelationIsEmpty() {
        setTimelineContent(EffectivenessTimelineUiState.Loading, AppLanguage.EN)

        composeRule.onNodeWithText("Symptom comparison on medication days").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Loading data…").assertIsDisplayed()
    }

    @Test
    fun timelineErrorIsVisibleWhenCorrelationIsEmpty() {
        setTimelineContent(EffectivenessTimelineUiState.Error("sync unavailable"), AppLanguage.EN)

        composeRule.onNodeWithText("Symptom comparison on medication days").assertIsDisplayed()
        val errors = composeRule.onAllNodesWithText("Error loading data")
        val visibleErrorExists = errors.fetchSemanticsNodes().indices.any { index ->
            runCatching { errors[index].assertIsDisplayed() }.isSuccess
        }
        assertTrue("At least one error message must be visible", visibleErrorExists)
    }

    @Test
    fun successfulTimelineWithoutRecordedEvidenceKeepsExistingEmptyState() {
        val emptyDay = DailyEffectiveness(
            date = "2026-09-01",
            dominantPollen = null,
            pollenSeverity = PollenSeverity.NONE,
            hasSymptoms = false,
            hasMarkedDay = false,
            symptoms = emptyList(),
            isMedicationDay = false,
            medications = emptyList()
        )

        setTimelineContent(
            EffectivenessTimelineUiState.Success(
                EffectivenessAnalysis(listOf(emptyDay), emptyList())
            ),
            AppLanguage.EN
        )

        assertTrue(
            composeRule.onAllNodesWithTag("correlation-empty-timeline-list")
                .fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            composeRule.onAllNodesWithText("Symptom comparison on medication days")
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun markedDayOnlyVisibilityKeepsSectionHeadings() {
        val day = DailyEffectiveness(
            date = "2026-09-01",
            dominantPollen = null,
            pollenSeverity = PollenSeverity.NONE,
            hasSymptoms = false,
            hasMarkedDay = true,
            symptoms = emptyList(),
            isMedicationDay = false,
            medications = emptyList()
        )
        setTimelineContent(
            EffectivenessTimelineUiState.Success(EffectivenessAnalysis(listOf(day), emptyList())),
            AppLanguage.EN
        )

        composeRule.onNodeWithText("Symptom comparison on medication days").assertIsDisplayed()
        composeRule.onNodeWithTag("correlation-empty-timeline-list")
            .performScrollToNode(hasText("Recorded Patterns Timeline"))
        composeRule.onNodeWithText("Recorded Patterns Timeline").assertIsDisplayed()
    }

    private fun assertMarkHeadings(
        language: AppLanguage,
        comparisonHeading: String,
        timelineHeading: String
    ) {
        val day = DailyEffectiveness(
            date = "2026-09-01",
            dominantPollen = null,
            pollenSeverity = PollenSeverity.NONE,
            hasSymptoms = true,
            hasMarkedDay = true,
            symptoms = emptyList(),
            isMedicationDay = false,
            medications = emptyList()
        )
        setTimelineContent(
            EffectivenessTimelineUiState.Success(EffectivenessAnalysis(listOf(day), emptyList())),
            language
        )

        composeRule.onNodeWithText(comparisonHeading).assertIsDisplayed()
        composeRule.onNodeWithTag("correlation-empty-timeline-list")
            .performScrollToNode(hasText(timelineHeading))
        composeRule.onNodeWithText(timelineHeading).assertIsDisplayed()
    }

    private fun setTimelineContent(state: EffectivenessTimelineUiState, language: AppLanguage) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides language) {
                MaterialTheme {
                    CorrelationEmptyContent(
                        hasAnyDataOverall = false,
                        timelineState = state,
                        selectedEvidence = null,
                        onOpenDiary = {},
                        onTimelineRetry = {},
                        onTimelineDayClick = {}
                    )
                }
            }
        }
    }
}
