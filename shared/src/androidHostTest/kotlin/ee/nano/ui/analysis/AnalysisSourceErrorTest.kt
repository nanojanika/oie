package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ee.nano.domain.enum.AnalysisViewMode
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.MeasuredPollenFailure
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.pollen.SAVED_POLLEN_COPY_NOTE_TAG
import ee.nano.ui.pollen.severityRangeLabel
import ee.nano.ui.theme.PollenTheme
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
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp")
class AnalysisSourceErrorTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private val sourceText = AppStrings.get("pollen.error.source_server", lang)
    private val sourceFailure = MeasuredPollenFailure(RemoteErrorKind.SERVER, sourceServer = true)

    @Test
    fun `kattuvused - the overlaps error names the source and keeps the colour legend`() {
        val events = mutableListOf<AnalysisEvent>()
        show {
            CorrelationContent(
                correlation = CorrelationUiState.Error(sourceServerFailure = true),
                timeline = TimelineScreenState(),
                onEvent = { events += it }
            )
        }

        composeRule.onNodeWithText(AppStrings.get("error.title", lang)).assertExists()
        composeRule.onNodeWithText(sourceText).assertExists()
        composeRule.onNodeWithText(AppStrings.get("analysis.color_legend.title", lang)).performScrollTo().assertExists()
        composeRule.onNodeWithText(AppStrings.get("error.retry", lang)).performScrollTo().performClick()
        assertEquals(listOf<AnalysisEvent>(AnalysisEvent.RetryCorrelation), events)
    }

    @Test
    fun `kattuvused - an error that is not on the source's side does not blame the source`() {
        show { CorrelationContent(correlation = CorrelationUiState.Error(), timeline = TimelineScreenState(), onEvent = {}) }

        composeRule.onNodeWithText(AppStrings.get("error.title", lang)).assertExists()
        composeRule.onNodeWithText(sourceText).assertDoesNotExist()
    }

    @Test
    fun `kattuvused - both overlap blocks say the source failed, show the pollen legend and claim no empty result`() {
        show {
            CorrelationEmptyContent(
                hasAnyDataOverall = true,
                timelineState = EffectivenessTimelineUiState.Error("HTTP 500", sourceServerFailure = true),
                selectedEvidence = null,
                onOpenDiary = {},
                onTimelineRetry = {},
                onTimelineDayClick = {}
            )
        }

        composeRule.onAllNodesWithText(AppStrings.get("timeline.error", lang)).assertCountEquals(2)
        composeRule.onAllNodesWithText(sourceText).assertCountEquals(2)
        composeRule.onNodeWithTag(ANALYSIS_ERROR_LEGEND_TAG).assertExists()
        listOf(PollenSeverity.LOW, PollenSeverity.MODERATE, PollenSeverity.HIGH).forEach {
            composeRule.onNodeWithText(it.label(lang)).assertExists()
        }
        composeRule.onNodeWithText(AppStrings.get("timeline.empty", lang)).assertDoesNotExist()
        composeRule.onNodeWithText(AppStrings.get("analysis.effectiveness.not_ready.title", lang)).assertDoesNotExist()
        composeRule.onNodeWithText(AppStrings.get("analysis.none", lang)).assertDoesNotExist()
    }

    @Test
    fun `tabel - a notice above the table says why the pollen cells show a dash`() {
        val events = mutableListOf<AnalysisEvent>()
        showData(dataState(failure = sourceFailure), AnalysisViewMode.TABLE) { events += it }

        composeRule.onNodeWithTag(MEASURED_POLLEN_MISSING_NOTE_TAG).assertExists()
        composeRule.onNodeWithText(AppStrings.get("analysis.measured_missing.table", lang)).assertExists()
        composeRule.onNodeWithText(sourceText).assertExists()
        composeRule.onNodeWithText(AppStrings.get("error.retry", lang)).performClick()
        assertEquals(listOf<AnalysisEvent>(AnalysisEvent.RetryData), events.filterNot { it is AnalysisEvent.WindowSized })
    }

    @Test
    fun `tabel - the saved copy note is shown instead when the saved copy is used`() {
        val saved = PollenMeasurement(measured = "2026-11-27 00:00:00", value = "12", station = 23, indicator = BIRCH, fromSavedCopy = true)
        showData(dataState(failure = null, rows = listOf(saved)), AnalysisViewMode.TABLE)

        composeRule.onNodeWithTag(SAVED_POLLEN_COPY_NOTE_TAG).assertExists()
        composeRule.onNodeWithTag(MEASURED_POLLEN_MISSING_NOTE_TAG).assertDoesNotExist()
    }

    @Test
    fun `tabel - with nothing to show the error names the source and keeps the pollen legend`() {
        showData(dataState(failure = sourceFailure, rows = emptyList()), AnalysisViewMode.TABLE)

        composeRule.onNodeWithText(AppStrings.get("error.title", lang)).assertExists()
        composeRule.onNodeWithText(sourceText).assertExists()
        composeRule.onNodeWithText(AppStrings.get("analysis.no_data_period", lang)).assertDoesNotExist()
        composeRule.onNodeWithText(severityRangeLabel(PollenSeverity.HIGH, PollenIndicator.BIRCH, lang)).performScrollTo().assertExists()
    }

    @Test
    fun `tabel - an offline failure gives the offline wording, not the source one`() {
        showData(dataState(failure = MeasuredPollenFailure(RemoteErrorKind.OFFLINE, sourceServer = false)), AnalysisViewMode.TABLE)

        composeRule.onNodeWithText(AppStrings.get("error.offline", lang)).assertExists()
        composeRule.onNodeWithText(sourceText).assertDoesNotExist()
    }

    @Test
    fun `trendid - the empty chart gets the same notice`() {
        showData(dataState(failure = sourceFailure), AnalysisViewMode.GRAPH)

        composeRule.onNodeWithTag(MEASURED_POLLEN_MISSING_NOTE_TAG).assertExists()
        composeRule.onNodeWithText(AppStrings.get("analysis.measured_missing.chart", lang)).assertExists()
        composeRule.onNodeWithText(sourceText).assertExists()
    }

    @Test
    fun `trendid - no notice when the measured data loaded`() {
        val measured = PollenMeasurement(measured = "2026-11-29 00:00:00", value = "40", station = 23, indicator = BIRCH)
        showData(dataState(failure = null, rows = listOf(measured)), AnalysisViewMode.GRAPH)

        composeRule.onNodeWithTag(MEASURED_POLLEN_MISSING_NOTE_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(SAVED_POLLEN_COPY_NOTE_TAG).assertDoesNotExist()
    }

    private fun dataState(
        failure: MeasuredPollenFailure?,
        rows: List<PollenMeasurement> = (28..30).map {
            PollenMeasurement(measured = "2026-11-$it 00:00:00", value = "0", station = 23, indicator = BIRCH, isForecast = true)
        }
    ) = AnalysisDataUiState(
        measurements = rows,
        measuredPollenFailure = failure,
        selectedIndicatorIds = setOf(BIRCH),
        startDate = "2026-11-01",
        endDate = "2026-11-30",
        showMedications = false
    )

    private fun showData(data: AnalysisDataUiState, viewMode: AnalysisViewMode, onEvent: (AnalysisEvent) -> Unit = {}) = show {
        AnalysisDataContent(state = AnalysisScreenState(data = data), onEvent = onEvent, viewMode = viewMode)
    }

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                PollenTheme { content() }
            }
        }
    }

    private companion object {
        val BIRCH = PollenIndicator.BIRCH.id
    }
}
