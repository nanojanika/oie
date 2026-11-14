package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.analysis.CorrelationStrength
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.ComparisonEvidence
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.MedicationCohort
import ee.nano.domain.model.MedicationCohortStats
import ee.nano.domain.model.PollenComparison
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.analysis.components.MedicationComparisonOverview
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoEntryNoteTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val note = "Päevad ilma päevamärke ja sümptomita on arvestatud nähuta päevadena."
    private val causalNote = "Salvestatud kattuvus ei tõesta põhjuslikku seost ega anna meditsiinilist nõu."

    private val analysis = EffectivenessAnalysis(
        timeline = listOf(
            DailyEffectiveness(
                date = "2026-06-01",
                dominantPollen = PollenIndicator.BIRCH,
                pollenSeverity = PollenSeverity.LOW,
                hasSymptoms = false,
                symptoms = emptyList(),
                isMedicationDay = false,
                medications = emptyList()
            )
        ),
        pollenComparisons = listOf(
            PollenComparison(
                PollenIndicator.BIRCH,
                ComparisonEvidence.Comparable(
                    MedicationCohortStats(MedicationCohort.MEDICATION, 1, 4, 0.25f),
                    MedicationCohortStats(MedicationCohort.NON_MEDICATION, 2, 4, 0.5f)
                )
            )
        )
    )

    private val overlap = CorrelationResult(
        markedDayCorrelations = emptyList(),
        allergyImpacts = emptyList(),
        dominantTriggers = listOf(PollenIndicator.BIRCH),
        dominantStrength = CorrelationStrength.NONE,
        dominantCount = 1,
        symptomFrequency = emptyList(),
        allergenFrequency = emptyList(),
        timeOfDayPattern = emptyMap(),
        totalEntries = 1,
        totalSymptomDays = 1
    )

    @Test
    fun `the wording is the agreed estonian sentence with an english counterpart`() {
        assertEquals(note, AppStrings.get("analysis.no_entry_note", AppLanguage.ET))
        assertEquals(
            "Days without a day mark and without a symptom are counted as days without the symptom.",
            AppStrings.get("analysis.no_entry_note", AppLanguage.EN)
        )
    }

    @Test
    fun `the medication comparison shows the note under the causal note without a tap`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    MedicationComparisonOverview(uiState = EffectivenessTimelineUiState.Success(analysis), onRetry = {})
                }
            }
        }

        val causal = composeRule.onNodeWithText(causalNote).assertExists().fetchSemanticsNode()
        val shown = composeRule.onNodeWithText(note).assertExists().fetchSemanticsNode()
        assertEquals(true, shown.boundsInRoot.top >= causal.boundsInRoot.bottom)
        assertEquals(listOf(note), shown.config.getOrNull(SemanticsProperties.Text)?.map { it.text })
    }

    @Test
    fun `the overlap result shows the note after the sentence that an overlap proves no cause`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    Box(Modifier.size(width = 400.dp, height = 800.dp)) {
                        CorrelationResultCard(
                            result = overlap,
                            timelineState = EffectivenessTimelineUiState.Success(analysis),
                            selectedEvidence = null,
                            onTimelineRetry = {},
                            onTimelineDayClick = {}
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("recorded-patterns-ready-list").performScrollToNode(hasText(note))
        val logic = composeRule.onNodeWithText("ei tõenda põhjuslikkust", substring = true).fetchSemanticsNode()
        val shown = composeRule.onNodeWithText(note).assertIsDisplayed().fetchSemanticsNode()
        assertEquals(true, shown.boundsInRoot.top >= logic.boundsInRoot.bottom)
        assertEquals(listOf(note), shown.config.getOrNull(SemanticsProperties.Text)?.map { it.text })
    }
}
