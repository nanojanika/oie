package ee.nano.ui.pollen

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class PollenErrorLegendTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sourceDown = PollenUiState.Error(RemoteErrorKind.SERVER, sourceServerFailure = true)

    @Test
    fun `an ohuseire 5xx keeps the legend and the thresholds sheet on the current tab`() {
        showScreen(sourceDown, ActiveTab.CURRENT, AppLanguage.ET)

        assertSourceDownMessage(AppLanguage.ET)
        assertLegendAndSheetReachable(AppLanguage.ET)
    }

    @Test
    fun `an ohuseire 5xx keeps the legend and the thresholds sheet on the history tab`() {
        showScreen(sourceDown, ActiveTab.HISTORY, AppLanguage.EN)

        assertSourceDownMessage(AppLanguage.EN)
        assertLegendAndSheetReachable(AppLanguage.EN)
    }

    @Test
    fun `an offline error keeps the legend and its own message`() {
        showScreen(PollenUiState.Error(RemoteErrorKind.OFFLINE), ActiveTab.CURRENT, AppLanguage.ET)

        composeRule.onNodeWithText(AppStrings.get("error.offline", AppLanguage.ET)).performScrollTo().assertExists()
        assertLegendAndSheetReachable(AppLanguage.ET)
    }

    @Test
    fun `retry in the error state asks for a refresh`() {
        val events = mutableListOf<PollenEvent>()
        showScreen(PollenUiState.Error(RemoteErrorKind.SERVER), ActiveTab.CURRENT, AppLanguage.ET) { events += it }

        composeRule.onNodeWithText(AppStrings.get("error.retry", AppLanguage.ET)).performScrollTo().performClick()

        assertTrue(events.toString(), PollenEvent.Refresh in events)
    }

    @Test
    fun `no measurements still show the legend and the thresholds sheet on the current tab`() {
        showScreen(noMeasurements, ActiveTab.CURRENT, AppLanguage.ET)

        assertLegendAndSheetReachable(AppLanguage.ET)
    }

    @Test
    fun `no measurements still show the legend and the thresholds sheet on the history tab`() {
        showScreen(noMeasurements, ActiveTab.HISTORY, AppLanguage.ET)

        assertLegendAndSheetReachable(AppLanguage.ET)
    }

    private val noMeasurements = PollenUiState.Success(emptyList(), emptyMap(), emptyList(), PollenStation.DEFAULT, null)

    private fun showScreen(
        pollen: PollenUiState,
        tab: ActiveTab,
        lang: AppLanguage,
        onEvent: (PollenEvent) -> Unit = {}
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    PollenScreen(state = PollenScreenState(pollen = pollen, activeTab = tab), onEvent = onEvent)
                }
            }
        }
    }

    private fun assertSourceDownMessage(lang: AppLanguage) {
        composeRule.onNodeWithText(AppStrings.get("pollen.error.source_server", lang)).performScrollTo().assertExists()
        composeRule.onNodeWithText(AppStrings.get("error.retry", lang)).performScrollTo().assertExists()
    }

    private fun assertLegendAndSheetReachable(lang: AppLanguage) {
        composeRule.onNodeWithText(AppStrings.get("legend.pollen.title", lang)).performScrollTo().assertExists()
        listOf(PollenSeverity.LOW, PollenSeverity.MODERATE, PollenSeverity.HIGH).forEach {
            composeRule.onNodeWithText(it.label(lang)).assertExists()
        }

        composeRule.onNodeWithContentDescription(AppStrings.get("severity.thresholds.info_cd", lang)).performScrollTo().performClick()

        composeRule.onNodeWithText(AppStrings.get("severity.thresholds.title", lang)).assertExists()
        composeRule.onNodeWithText(AppStrings.get("severity.thresholds.total_note", lang)).assertExists()
    }
}
