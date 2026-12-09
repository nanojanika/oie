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
import ee.nano.domain.enum.PollenSeverity
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.pollenLevelLabel
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertTrue
import kotlin.math.abs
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

    private val levels = listOf(PollenSeverity.LOW, PollenSeverity.MODERATE, PollenSeverity.HIGH)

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
            val label = pollenLevelLabel(level, AppLanguage.ET)!!
            composeRule.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
            val bounds = composeRule.onNodeWithTag(pollenLegendTag(level), useUnmergedTree = true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$label overflows the legend", bounds.right <= root.right + 0.5f)
            assertTrue("$label is squeezed", bounds.width > 0f && bounds.height > 0f)
            bounds
        }
    }

    private val levelLabels = levels.map { pollenLevelLabel(it, AppLanguage.ET)!! }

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
        setLegend(fontScale = 1f, width = 600) { SymptomCalendarLegend() }

        assertLevelsShown()
        assertTextsApart(
            SYMPTOM_LEGEND_TAG,
            listOf(AppStrings.get("calendar.legend.symptom", AppLanguage.ET)) + levelLabels + AppStrings.get("calendar.legend.medication", AppLanguage.ET)
        )
    }

    @Test
    fun `the Allergia legend still shows the three levels from the shared items`() {
        setLegend(fontScale = 2f) { CalendarLegend() }
        assertLevelsShown()
    }

    private fun assertCentredOnOneLine(texts: List<String>) {
        val centres = texts.associateWith { text ->
            composeRule.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot.center.y
        }
        val first = centres.values.first()
        centres.forEach { (text, y) ->
            assertTrue("$text sits at $y, not on the line of the first item at $first", abs(y - first) <= 1f)
        }
    }

    private fun assertPaevamargeLine(scale: Float) {
        setLegend(fontScale = scale, width = 900) { SymptomCalendarLegend() }
        composeRule.onNodeWithTag(MARKED_DAY_DOT_TAG, useUnmergedTree = true).assertIsDisplayed()
        assertCentredOnOneLine(listOf(AppStrings.get("calendar.legend.symptom", AppLanguage.ET)) + levelLabels)
    }

    @Test
    @Config(qualifiers = "w960dp-h600dp-land")
    fun `the Paevamarge legend items share one centre line at font scale 1_3`() = assertPaevamargeLine(1.3f)

    @Test
    @Config(qualifiers = "w960dp-h600dp-land")
    fun `the Paevamarge legend items share one centre line at font scale 1_7`() = assertPaevamargeLine(1.7f)

    @Test
    @Config(qualifiers = "w960dp-h600dp-land")
    fun `the Sumptom legend items share one centre line`() {
        setLegend(fontScale = 1.7f, width = 900) { CalendarLegend() }
        assertCentredOnOneLine(listOf(AppStrings.get("calendar.legend.diary_entry", AppLanguage.ET)) + levelLabels)
    }

    @Test
    @Config(qualifiers = "w960dp-h600dp-land")
    fun `the Ravim legend items share one centre line`() {
        setLegend(fontScale = 1.7f, width = 900) { MedicationCalendarLegend() }
        assertCentredOnOneLine(
            listOf(
                AppStrings.get("calendar.med_active_legend", AppLanguage.ET),
                AppStrings.get("calendar.med_planned_legend", AppLanguage.ET)
            ) + levelLabels
        )
    }

    private companion object {
        const val ROOT = "legend-root"
    }
}
