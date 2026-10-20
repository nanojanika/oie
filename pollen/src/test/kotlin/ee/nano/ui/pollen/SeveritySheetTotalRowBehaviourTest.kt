package ee.nano.ui.pollen

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SeveritySheetTotalRowBehaviourTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `the Estonian sheet ends with a total row on the generic scale`() =
        assertTotalRow(AppLanguage.ET, "Kokku / muu: < 10, 10–100, > 100")

    @Test
    fun `the English sheet ends with a total row on the generic scale`() =
        assertTotalRow(AppLanguage.EN, "Total / other: < 10, 10–100, > 100")

    private fun assertTotalRow(lang: AppLanguage, expected: String) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme { SeverityThresholdsSheet(onDismiss = {}) }
            }
        }

        composeRule.onNodeWithContentDescription(expected).assertExists()
        composeRule.onNodeWithText("Σ ${AppStrings.get("severity.thresholds.row_total", lang)}", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(AppStrings.get("severity.thresholds.total_note", lang)).assertExists()
        PollenIndicator.entries.forEach { indicator ->
            val row = "${indicator.icon} ${indicator.displayName(lang)}: " +
                listOf(PollenSeverity.LOW, PollenSeverity.MODERATE, PollenSeverity.HIGH)
                    .joinToString(", ") { severityRange(it, indicator).orEmpty() }
            composeRule.onNodeWithContentDescription(row).assertExists()
        }
    }
}
