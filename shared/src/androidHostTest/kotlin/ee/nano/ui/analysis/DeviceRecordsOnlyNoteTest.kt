package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.analysis.components.MedicationComparisonOverview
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
class DeviceRecordsOnlyNoteTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun show(deviceRecordsOnly: Boolean, lang: AppLanguage) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides lang) {
            MaterialTheme {
                MedicationComparisonOverview(
                    uiState = EffectivenessTimelineUiState.Success(
                        EffectivenessAnalysis(listOf(day), emptyList(), deviceRecordsOnly = deviceRecordsOnly)
                    ),
                    onRetry = {}
                )
            }
        }
    }

    @Test
    fun `an analysis of this device's records only says so in Estonian`() {
        show(deviceRecordsOnly = true, AppLanguage.ET)
        composeRule.onNodeWithText(AppStrings.get(NOTE_KEY, AppLanguage.ET)).assertIsDisplayed()
    }

    @Test
    fun `an analysis of this device's records only says so in English`() {
        show(deviceRecordsOnly = true, AppLanguage.EN)
        composeRule.onNodeWithText(AppStrings.get(NOTE_KEY, AppLanguage.EN)).assertIsDisplayed()
    }

    @Test
    fun `a complete analysis has no such note`() {
        show(deviceRecordsOnly = false, AppLanguage.ET)
        composeRule.onAllNodesWithText(AppStrings.get(NOTE_KEY, AppLanguage.ET)).assertCountEquals(0)
    }

    private companion object {
        const val NOTE_KEY = "analysis.device_records_only"
        val day = DailyEffectiveness(
            date = "2026-06-01",
            dominantPollen = null,
            pollenSeverity = PollenSeverity.NONE,
            hasSymptoms = false,
            symptoms = emptyList(),
            isMedicationDay = false,
            medications = emptyList()
        )
    }
}
