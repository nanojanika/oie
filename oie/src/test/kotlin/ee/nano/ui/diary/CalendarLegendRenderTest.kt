package ee.nano.ui.diary

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.OieSeverity
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.oieLevelLabel
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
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
class CalendarLegendRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val levels = listOf(OieSeverity.LOW, OieSeverity.MODERATE, OieSeverity.HIGH)

    private fun setLegend(fontScale: Float, width: Int = 320, content: @Composable () -> Unit) {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ET,
                LocalDensity provides Density(base.density, fontScale = fontScale)
            ) {
                MaterialTheme {
                    Box(Modifier.width(width.dp).testTag(ROOT)) { content() }
                }
            }
        }
    }

    private fun rootBounds(): Rect = composeRule.onNodeWithTag(ROOT).fetchSemanticsNode().boundsInRoot

    private fun assertLevelsShown(): List<Rect> {
        val root = rootBounds()
        return levels.map { level ->
            val label = oieLevelLabel(level, AppLanguage.ET)!!
            composeRule.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
            val bounds = composeRule.onNodeWithTag(oieLegendTag(level), useUnmergedTree = true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$label overflows the legend", bounds.right <= root.right + 0.5f)
            assertTrue("$label is squeezed", bounds.width > 0f && bounds.height > 0f)
            bounds
        }
    }

    private val levelLabels = levels.map { oieLevelLabel(it, AppLanguage.ET)!! }

    private fun assertTextsApart(legendTag: String, texts: List<String>) {
        val legend = composeRule.onNodeWithTag(legendTag).fetchSemanticsNode().boundsInRoot
        val boxes = texts.map { text ->
            text to composeRule.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
        }
        boxes.forEach { (text, b) ->
            assertTrue(
                "$text lies outside the legend ($b vs $legend)",
                b.left >= legend.left - 0.5f && b.right <= legend.right + 0.5f &&
                    b.top >= legend.top - 0.5f && b.bottom <= legend.bottom + 0.5f
            )
        }
        boxes.forEachIndexed { i, (a, ra) ->
            boxes.drop(i + 1).forEach { (b, rb) ->
                assertTrue("$a overlaps $b", !ra.deflate(0.5f).overlaps(rb.deflate(0.5f)))
            }
        }
    }

    private fun ravimTexts() = listOf(
        AppStrings.get("calendar.med_active_legend", AppLanguage.ET),
        AppStrings.get("calendar.med_planned_legend", AppLanguage.ET),
    ) + levelLabels

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun `the Ravim legend lists the medication strips and the three pollen levels`() {
        setLegend(fontScale = 1f, width = 600) { MedicationCalendarLegend() }

        assertLevelsShown()
        assertTextsApart(MEDICATION_LEGEND_TAG, ravimTexts())
    }

    @Test
    fun `the Ravim legend wraps at font scale 2 on a narrow screen`() {
        setLegend(fontScale = 2f) { MedicationCalendarLegend() }

        val items = assertLevelsShown()
        assertTextsApart(MEDICATION_LEGEND_TAG, ravimTexts())
        val planned = composeRule.onNodeWithText(AppStrings.get("calendar.med_planned_legend", AppLanguage.ET))
            .fetchSemanticsNode().boundsInRoot
        assertTrue("the levels must wrap under the strips", items.last().top > planned.top)
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun `the Sumptomid legend lists the three pollen levels next to the mark and the medication strip`() {
        setLegend(fontScale = 1f, width = 600) { SymptomCalendarLegend("Nohu") }

        assertLevelsShown()
        assertTextsApart(
            SYMPTOM_LEGEND_TAG,
            listOf("Nohu") + levelLabels + AppStrings.get("calendar.legend.medication", AppLanguage.ET)
        )
    }

    @Test
    fun `the Sumptomid legend wraps a long label and the levels at font scale 2`() {
        setLegend(fontScale = 2f) {
            SymptomCalendarLegend("Väga pikk jälgitava sümptomi nimi, mis ei tohi teisi legendi osi peita")
        }

        val root = rootBounds()
        val label = composeRule.onNodeWithTag("symptom-legend-label", useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("the long label overflows", label.right <= root.right + 0.5f)
        val items = assertLevelsShown()
        items.forEach { assertTrue("a level shares the long label's line", it.top >= label.bottom - 0.5f) }
        assertTextsApart(SYMPTOM_LEGEND_TAG, levelLabels + AppStrings.get("calendar.legend.medication", AppLanguage.ET))
        val legend = composeRule.onNodeWithTag(SYMPTOM_LEGEND_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("the legend must wrap onto more than one line", legend.height >= label.height * 2)
    }

    @Test
    fun `the Allergia legend still shows the three levels from the shared items`() {
        setLegend(fontScale = 2f) { CalendarLegend() }
        assertLevelsShown()
    }

    private companion object {
        const val ROOT = "legend-root"
    }
}
