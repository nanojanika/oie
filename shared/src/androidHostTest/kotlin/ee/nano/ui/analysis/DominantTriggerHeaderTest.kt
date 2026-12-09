package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.analysis.CorrelationStrength
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class DominantTriggerHeaderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val fiveTriggers = listOf(
        PollenIndicator.GRASS, PollenIndicator.BIRCH, PollenIndicator.ALDER,
        PollenIndicator.MUGWORT, PollenIndicator.GOOSEFOOT
    )

    private fun result(triggers: List<PollenIndicator>, count: Int) = CorrelationResult(
        markedDayCorrelations = emptyList(),
        allergyImpacts = emptyList(),
        dominantTriggers = triggers,
        dominantStrength = CorrelationStrength.NONE,
        dominantCount = count,
        symptomFrequency = emptyList(),
        allergenFrequency = emptyList(),
        timeOfDayPattern = emptyMap(),
        totalEntries = 0,
        totalSymptomDays = 0
    )

    @Test
    fun `no trigger shows the none headline without chips`() {
        assertEquals(
            DominantTriggerSummary.None("None"),
            dominantTriggerSummary(result(emptyList(), 0), AppLanguage.EN)
        )
    }

    @Test
    fun `triggers without a dominant day count as none rather than a zero count`() {
        assertEquals(
            DominantTriggerSummary.None("Puudub"),
            dominantTriggerSummary(result(fiveTriggers, 0), AppLanguage.ET)
        )
    }

    @Test
    fun `tied triggers on several days keep every name and the day count`() {
        assertEquals(
            DominantTriggerSummary.Triggers(listOf("Kõrrelised", "Kask", "Lepp", "Puju", "Malts"), "(3)"),
            dominantTriggerSummary(result(fiveTriggers, 3), AppLanguage.ET)
        )
    }

    @Test
    fun `one day with more than three triggers gets the several factors caption and still every name`() {
        assertEquals(
            DominantTriggerSummary.SeveralFactors(
                "Several factors (1)",
                listOf("Grasses", "Birch", "Alder", "Mugwort", "Goosefoot")
            ),
            dominantTriggerSummary(result(fiveTriggers, 1), AppLanguage.EN)
        )
    }

    @Test
    fun `one day with up to three triggers shows the chips and the day count`() {
        assertEquals(
            DominantTriggerSummary.Triggers(listOf("Grasses", "Birch"), "(1)"),
            dominantTriggerSummary(result(fiveTriggers.take(2), 1), AppLanguage.EN)
        )
    }

    @Test
    fun `every trigger chip is shown uncut at double font size on a narrow card`() {
        setHeader(result(fiveTriggers, 3), AppLanguage.ET, cardWidth = 320)

        val chips = composeRule.onAllNodesWithTag(DOMINANT_TRIGGER_CHIP_TAG, useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertEquals(5, chips.size)
        val row = composeRule.onNodeWithTag(DOMINANT_TRIGGER_CHIPS_TAG).fetchSemanticsNode()
        assertTrue(
            "chips must wrap onto more than one row at fontScale 2",
            chips.map { it.boundsInRoot.top }.toSet().size > 1
        )
        chips.forEach { chip ->
            assertTrue(chip.boundsInRoot.right <= row.boundsInRoot.right + 0.5f)
            assertTrue(chip.boundsInRoot.left >= row.boundsInRoot.left - 0.5f)
        }
        chipTexts().forEach { assertShownWhole(it) }
        listOf("Kõrrelised", "Kask", "Lepp", "Puju", "Malts", "(3)").forEach {
            composeRule.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test
    fun `a name wider than the card wraps inside its chip instead of being cut off`() {
        setHeader(result(listOf(PollenIndicator.GRASS), 2), AppLanguage.ET, cardWidth = 100)

        val text = chipTexts().single()
        assertShownWhole(text)
        assertTrue("the long name must wrap to a second line", text.textLayout().lineCount > 1)
        val chip = composeRule.onNodeWithTag(DOMINANT_TRIGGER_CHIP_TAG, useUnmergedTree = true)
            .fetchSemanticsNode()
        val row = composeRule.onNodeWithTag(DOMINANT_TRIGGER_CHIPS_TAG).fetchSemanticsNode()
        assertTrue(chip.boundsInRoot.right <= row.boundsInRoot.right + 0.5f)
    }

    @Test
    fun `talkback reads every name and then the day count as one group`() {
        setHeader(result(fiveTriggers.take(2), 3), AppLanguage.EN)

        assertEquals(listOf("Grasses", "Birch", "(3)"), mergedTexts())
    }

    @Test
    fun `talkback reads the caption and every name as one group`() {
        setHeader(result(fiveTriggers, 1), AppLanguage.EN)

        assertEquals(
            listOf("Several factors (1)", "Grasses", "Birch", "Alder", "Mugwort", "Goosefoot"),
            mergedTexts()
        )
    }

    @Test
    fun `no trigger renders the none headline and no chips`() {
        setHeader(result(emptyList(), 0), AppLanguage.EN)

        composeRule.onNodeWithText("None").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithTag(DOMINANT_TRIGGER_CHIP_TAG, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun `empty state shows the overlaps info line above the medication comparison`() {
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
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    CorrelationEmptyContent(
                        hasAnyDataOverall = true,
                        timelineState = EffectivenessTimelineUiState.Success(
                            EffectivenessAnalysis(listOf(day), emptyList())
                        ),
                        selectedEvidence = null,
                        onOpenDiary = {},
                        onTimelineRetry = {},
                        onTimelineDayClick = {}
                    )
                }
            }
        }

        val info = composeRule.onNodeWithText(AppStrings.get("analysis.overlaps_location_info", AppLanguage.EN))
        info.assertIsDisplayed()
        val heading = composeRule.onNodeWithText(AppStrings.get("analysis.effectiveness.title", AppLanguage.EN))
        heading.assertIsDisplayed()
        assertTrue(
            "the info line must precede the medication comparison",
            info.fetchSemanticsNode().boundsInRoot.bottom <= heading.fetchSemanticsNode().boundsInRoot.top
        )
    }

    private fun chipTexts(): List<SemanticsNode> =
        composeRule.onAllNodesWithTag(DOMINANT_TRIGGER_CHIP_TEXT_TAG, useUnmergedTree = true)
            .fetchSemanticsNodes()

    private fun mergedTexts(): List<String> =
        composeRule.onNodeWithTag(DOMINANT_TRIGGER_CHIPS_TAG).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()

    private fun assertShownWhole(node: SemanticsNode) {
        val layout = node.textLayout()
        val name = layout.layoutInput.text.text
        assertFalse("chip $name is clipped vertically", layout.didOverflowHeight)
        repeat(layout.lineCount) { line ->
            assertFalse("chip $name is ellipsized", layout.isLineEllipsized(line))
        }
        assertEquals("chip $name lost characters", name.length, layout.getLineEnd(layout.lineCount - 1))
    }

    private fun setHeader(result: CorrelationResult, lang: AppLanguage, cardWidth: Int = 320) {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalAppLanguage provides lang,
                LocalDensity provides Density(base.density, fontScale = 2f)
            ) {
                MaterialTheme {
                    Box(Modifier.width(cardWidth.dp)) {
                        DominantTriggerHeader(result)
                    }
                }
            }
        }
    }

    private fun SemanticsNode.textLayout(): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        val _ = config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.single()
    }
}
