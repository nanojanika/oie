package ee.nano.ui.analysis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.FilterGap
import ee.nano.ui.common.InfoNote
import ee.nano.ui.common.MedicationSelector
import ee.nano.ui.common.MonitoredSymptomSelector
import ee.nano.ui.common.rememberAccessibilityAnnouncer
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

private const val LARGE_TEXT_SCALE = 1.5f
internal const val OVERLAP_FILTER_CHIPS_TAG = "overlap-filter-chips"
internal const val OVERLAP_FILTER_ACTIVE_TAG = "overlap-filter-active"
internal const val OVERLAP_FILTER_GAP_TAG = "overlap-filter-gap"

@Composable
internal fun FilteredOverlapsContent(state: AnalysisScreenState, modifier: Modifier = Modifier, onEvent: (AnalysisEvent) -> Unit) {
    val lang = LocalAppLanguage.current
    val largeText = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE
    val chipsScroll = rememberIsCompactHeight() || largeText
    val names = overlapFilterNames(state, lang)
    val chips: @Composable () -> Unit = { OverlapFilterChips(state, onEvent) }

    Column(modifier = modifier.fillMaxSize()) {
        if (!chipsScroll) chips()
        ActiveFilterLine(activeFilterText(state.overlapFilter, names, lang), iconOnly = largeText) { onEvent(AnalysisEvent.OverlapFiltersCleared) }
        Box(modifier = Modifier.weight(1f)) {
            CorrelationContent(
                correlation = state.correlation,
                timeline = state.timeline,
                filterNames = names,
                scrollingHeader = chips.takeIf { chipsScroll },
                onEvent = onEvent
            )
        }
    }
}

@Composable
private fun OverlapFilterChips(state: AnalysisScreenState, onEvent: (AnalysisEvent) -> Unit) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        FlowRow(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .testTag(OVERLAP_FILTER_CHIPS_TAG),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            MonitoredSymptomSelector(
                monitoredSymptomIds = state.overlapFilter.symptomIds,
                allSymptoms = state.allSymptoms,
                onToggleSymptom = { onEvent(AnalysisEvent.MonitoredSymptomToggled(it)) },
                onClearAll = { onEvent(AnalysisEvent.MonitoredSymptomsCleared) }
            )
            MedicationSelector(
                choice = state.medicationChoice,
                onToggleCourse = { onEvent(AnalysisEvent.MedicationCourseToggled(it)) },
                onShowEvery = { onEvent(AnalysisEvent.EveryMedicationCourseShown) },
                showIcon = true
            )
            IndicatorSelector(
                selectedIds = state.data.selectedIndicatorIds,
                onToggle = { onEvent(AnalysisEvent.IndicatorToggled(it)) },
                onSelectAll = { onEvent(AnalysisEvent.AllIndicatorsSelected) },
                onDeselectAll = { onEvent(AnalysisEvent.AllIndicatorsDeselected) },
                onToggleSum = null
            )
        }
    }
}

@Composable
private fun ActiveFilterLine(text: String?, iconOnly: Boolean, onClear: () -> Unit) {
    val lang = LocalAppLanguage.current
    val announce = rememberAccessibilityAnnouncer()
    var announced by remember { mutableStateOf(text) }
    LaunchedEffect(text) {
        if (text == announced) return@LaunchedEffect
        announced = text
        announce(text ?: AppStrings.get("overlaps.filter.cleared", lang))
    }
    if (text == null) return

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Row(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .padding(start = Spacing.lg, end = Spacing.sm)
                .testTag(OVERLAP_FILTER_ACTIVE_TAG),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                maxLines = if (iconOnly) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onClear, shape = MaterialTheme.shapes.small) {
                val label = AppStrings.get("overlaps.filter.clear", lang)
                Icon(Icons.Default.Close, contentDescription = label.takeIf { iconOnly }, modifier = Modifier.size(ButtonDefaults.IconSize))
                if (!iconOnly) Text(label, modifier = Modifier.padding(start = Spacing.xs))
            }
        }
    }
}

@Composable
internal fun FilterGapNote(
    gaps: List<FilterGap>,
    names: OverlapFilterNames,
    modifier: Modifier = Modifier,
    onEvent: (AnalysisEvent) -> Unit
) {
    val lang = LocalAppLanguage.current
    val action = filterGapAction(gaps)
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        InfoNote(
            modifier = Modifier.widthIn(max = 600.dp).testTag(OVERLAP_FILTER_GAP_TAG),
            action = {
                TextButton(onClick = { onEvent(action.event) }, shape = MaterialTheme.shapes.small) { Text(AppStrings.get(action.labelKey, lang)) }
            }
        ) {
            gaps.forEach { Text(filterGapText(it, names, lang)) }
        }
    }
}
