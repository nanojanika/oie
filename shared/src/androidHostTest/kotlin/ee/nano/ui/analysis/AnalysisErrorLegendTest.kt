package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.pollen.severityRangeLabel
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class AnalysisErrorLegendTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET

    @Test
    fun `the trend tab keeps the pollen legend and the thresholds sheet when no chart can be drawn`() {
        show { NoChartWithLegend(selectedIndicatorIds = PollenIndicator.entries.map { it.id }.toSet()) { Text("no chart") } }

        composeRule.onNodeWithText("no chart").assertExists()
        listOf(PollenSeverity.LOW, PollenSeverity.MODERATE, PollenSeverity.HIGH).forEach {
            composeRule.onNodeWithText(it.label(lang)).assertExists()
        }
        assertThresholdsSheetOpens()
    }

    @Test
    fun `one chosen species shows its own ranges in the legend without a chart`() {
        val birch = PollenIndicator.entries.first()
        show { NoChartWithLegend(selectedIndicatorIds = setOf(birch.id)) { Text("no chart") } }

        composeRule.onNodeWithText(severityRangeLabel(PollenSeverity.HIGH, birch, lang)).assertExists()
    }

    @Test
    fun `the correlation error keeps the colour legend and the thresholds sheet`() {
        var retries = 0
        show { CorrelationErrorContent(modifier = Modifier.fillMaxSize(), onRetry = { retries++ }) }

        composeRule.onNodeWithText(AppStrings.get("analysis.color_legend.title", lang)).performScrollTo().assertExists()
        composeRule.onNodeWithText(AppStrings.get("error.retry", lang)).performClick()
        assertEquals(1, retries)
        assertThresholdsSheetOpens()
    }

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme { content() }
            }
        }
    }

    private fun assertThresholdsSheetOpens() {
        composeRule.onNodeWithContentDescription(AppStrings.get("severity.thresholds.info_cd", lang)).performScrollTo().performClick()
        composeRule.onNodeWithText(AppStrings.get("severity.thresholds.title", lang)).assertExists()
    }
}
