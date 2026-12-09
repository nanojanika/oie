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
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.util.AppLanguage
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
class MarkedDayTimelineRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun day(date: String, marked: Boolean, symptoms: Boolean = false) = DailyEffectiveness(
        date = date,
        dominantPollen = null,
        pollenSeverity = PollenSeverity.NONE,
        hasSymptoms = symptoms,
        hasMarkedDay = marked,
        symptoms = emptyList(),
        isMedicationDay = false,
        medications = emptyList()
    )

    private fun setTimeline(lang: AppLanguage, vararg days: DailyEffectiveness) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    EffectivenessTimeline(
                        uiState = EffectivenessTimelineUiState.Success(EffectivenessAnalysis(days.toList(), emptyList())),
                        onRetry = {}
                    )
                }
            }
        }
    }

    private fun markOf(date: String) = composeRule.onAllNodesWithTag("$TIMELINE_MARKED_DAY_TAG-$date", useUnmergedTree = true)

    @Test
    fun `a marked day without symptoms shows its mark and the legend`() {
        setTimeline(AppLanguage.ET, day("2026-10-17", marked = true), day("2026-10-18", marked = false))

        val _ = markOf("2026-10-17").fetchSemanticsNodes().single()
        assertTrue(markOf("2026-10-18").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("$TIMELINE_MARKED_DAY_TAG-2026-10-17", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(TIMELINE_MARKED_DAY_LEGEND_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Päevamärge").assertIsDisplayed()
        composeRule.onNode(
            hasContentDescription("17. oktoober 2026: Õietolm: Ei ole (Ei tuvastatud), Sümptomeid pole, Päevamärge, Ravimita päev")
        ).assertIsDisplayed()
    }

    @Test
    fun `a day with a mark and symptoms shows both`() {
        setTimeline(AppLanguage.EN, day("2026-10-17", marked = true, symptoms = true))

        composeRule.onNodeWithTag("$TIMELINE_MARKED_DAY_TAG-2026-10-17", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Symptoms recorded", substring = true)).assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Marked day", substring = true)).assertIsDisplayed()
        composeRule.onNodeWithText("Marked day").assertIsDisplayed()
    }

    @Test
    fun `no mark and no legend without a marked day`() {
        setTimeline(AppLanguage.ET, day("2026-10-17", marked = false, symptoms = true))

        assertTrue(markOf("2026-10-17").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag(TIMELINE_MARKED_DAY_LEGEND_TAG).fetchSemanticsNodes().isEmpty())
    }
}
