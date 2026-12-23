package ee.nano.ui.analysis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import ee.nano.domain.enum.AnalysisViewMode
import ee.nano.domain.model.MeasuredPollenFailure
import ee.nano.domain.model.savedCopyUpTo
import ee.nano.ui.common.InfoNote
import ee.nano.ui.common.SOURCE_SERVER_ERROR_KEY
import ee.nano.ui.common.sourceAwareErrorMessageKey
import ee.nano.ui.pollen.PollenLevelLegendRow
import ee.nano.ui.pollen.SavedPollenCopyNote
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

internal const val ANALYSIS_ERROR_DETAIL_TAG = "analysis-error-detail"
internal const val MEASURED_POLLEN_MISSING_NOTE_TAG = "measured-pollen-missing-note"
internal const val ANALYSIS_ERROR_LEGEND_TAG = "analysis-error-legend"

internal fun sourceServerDetailKey(sourceServerFailure: Boolean): String? =
    SOURCE_SERVER_ERROR_KEY.takeIf { sourceServerFailure }

internal fun measuredFailureKey(failure: MeasuredPollenFailure): String =
    sourceAwareErrorMessageKey(failure.kind, failure.sourceServer)

internal fun measuredMissingKey(viewMode: AnalysisViewMode): String =
    if (viewMode == AnalysisViewMode.GRAPH) "analysis.measured_missing.chart" else "analysis.measured_missing.table"

@Composable
internal fun AnalysisLoadError(
    titleKey: String,
    retryKey: String,
    detailKey: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    showLegend: Boolean = false
) {
    val lang = LocalAppLanguage.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            Text(
                text = AppStrings.get(titleKey, lang),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
            if (detailKey != null) {
                Text(
                    text = AppStrings.get(detailKey, lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag(ANALYSIS_ERROR_DETAIL_TAG)
                )
            }
            TextButton(onClick = onRetry, shape = MaterialTheme.shapes.small) { Text(AppStrings.get(retryKey, lang)) }
        }
        if (showLegend) {
            PollenLevelLegendRow(
                indicator = null,
                spacing = Spacing.lg,
                modifier = Modifier.testTag(ANALYSIS_ERROR_LEGEND_TAG)
            )
        }
    }
}

@Composable
internal fun MeasuredPollenMissingNote(
    failure: MeasuredPollenFailure,
    viewMode: AnalysisViewMode,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    InfoNote(
        modifier = modifier.testTag(MEASURED_POLLEN_MISSING_NOTE_TAG),
        warning = true,
        action = {
            TextButton(onClick = onRetry, shape = MaterialTheme.shapes.small) {
                Text(AppStrings.get("error.retry", lang))
            }
        }
    ) {
        Text(AppStrings.get(measuredMissingKey(viewMode), lang))
        Text(
            text = AppStrings.get(measuredFailureKey(failure), lang),
            modifier = Modifier.testTag(ANALYSIS_ERROR_DETAIL_TAG)
        )
    }
}

@Composable
internal fun AnalysisDataSourceNote(
    uiState: AnalysisDataUiState,
    viewMode: AnalysisViewMode,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (uiState.isLoading || uiState.loadFailed || uiState.measurements.isEmpty()) return
    val savedCopyUpTo = uiState.measurements.savedCopyUpTo()
    val failure = uiState.measuredPollenFailure
    when {
        savedCopyUpTo != null -> SavedPollenCopyNote(savedCopyUpTo, modifier)
        failure != null -> MeasuredPollenMissingNote(failure, viewMode, onRetry, modifier)
    }
}
