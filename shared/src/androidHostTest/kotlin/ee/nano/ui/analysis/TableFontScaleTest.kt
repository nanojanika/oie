package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.PollenMeasurement
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.PollenTheme
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TableFontScaleTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `at font scale 2 the dates, the date header and the species header are whole`() {
        show(fontScale = 2f)

        assertWhole(composeRule.onNodeWithText("15.05.2026", useUnmergedTree = true))
        assertWhole(composeRule.onNodeWithText(AppStrings.get("csv.date_header", AppLanguage.ET), useUnmergedTree = true))
        assertNotCut(composeRule.onNodeWithText("${PollenIndicator.BIRCH.icon} ${PollenIndicator.BIRCH.displayName(AppLanguage.ET)}", useUnmergedTree = true))
        assertNotCut(
            composeRule.onNodeWithText("${PollenIndicator.ALTERNARIA.icon} ${PollenIndicator.ALTERNARIA.displayName(AppLanguage.ET)}", useUnmergedTree = true)
        )
    }

    @Test
    fun `at font scale 1 the date is whole too`() {
        show(fontScale = 1f)

        assertWhole(composeRule.onNodeWithText("15.05.2026", useUnmergedTree = true))
    }

    private fun assertWhole(node: SemanticsNodeInteraction) {
        val layout = textLayout(node.assertIsDisplayed())
        val needed = layout.multiParagraph.intrinsics.maxIntrinsicWidth
        val text = layout.layoutInput.text.text
        assertEquals("$text wrapped", 1, layout.lineCount)
        assertTrue("$text is cut: ${layout.size.width} px < $needed px", layout.size.width >= needed - 0.5f)
    }

    private fun assertNotCut(node: SemanticsNodeInteraction) {
        val layout = textLayout(node.assertIsDisplayed())
        val text = layout.layoutInput.text.text
        assertTrue("$text is cut in height", !layout.didOverflowHeight)
        assertEquals("$text loses characters", text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
    }

    private fun textLayout(node: SemanticsNodeInteraction): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val _ = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.single()
    }

    private fun show(fontScale: Float) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ET,
                LocalDensity provides Density(density.density, fontScale)
            ) {
                PollenTheme { TableUnderTest() }
            }
        }
    }

    @Composable
    private fun TableUnderTest() = AnalysisDataTable(
        AnalysisDataUiState(
            measurements = listOf(PollenMeasurement(measured = "2026-05-15 00:00:00", value = "85", station = 23, indicator = PollenIndicator.BIRCH.id)),
            selectedIndicatorIds = setOf(PollenIndicator.BIRCH.id, PollenIndicator.ALTERNARIA.id),
            startDate = "2026-05-15",
            endDate = "2026-05-15",
            showMedications = false,
            showSumSeries = false
        ),
        monitoredSymptomIds = emptySet(),
        allSymptoms = emptyList()
    )
}
