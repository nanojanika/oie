package ee.nano.ui.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.label
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.UndoOutcomeMessages
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.formatTemplate
import ee.nano.ui.common.outlinedFilterChipBorder

@Composable
fun QuickMarkLocationDialog(
    mark:      QuickMark,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val lang = LocalAppLanguage.current
    var stationId by key(mark.id) {
        rememberSaveable { mutableIntStateOf(PollenStation.fromIdOrDefault(mark.stationId).id) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(AppStrings.get("entry.quick_marks", lang)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_NORMAL)) {
                Text(
                    text  = mark.label(lang),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text  = AppStrings.get("entry.location", lang),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_HINT)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)
                ) {
                    PollenStation.entries.forEach { station ->
                        FilterChip(
                            selected = station.id == stationId,
                            border = outlinedFilterChipBorder(selected = station.id == stationId),
                            onClick  = { stationId = station.id },
                            label    = { Text(station.name(lang), style = MaterialTheme.typography.labelMedium) },
                            colors   = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick  = { onConfirm(stationId) },
                modifier = Modifier.testTag("quick-mark-location-save"),
                shape = MaterialTheme.shapes.small
            ) { Text(AppStrings.get("action.ok", lang)) }
        },
        dismissButton = {
            TextButton(
                onClick  = onDismiss,
                modifier = Modifier.testTag("quick-mark-location-cancel"),
                shape = MaterialTheme.shapes.small
            ) { Text(AppStrings.get("symmark.cancel", lang)) }
        }
    )
}

@Composable
fun QuickMarkLocationCard(
    mark:             QuickMark?,
    onDismiss:        () -> Unit,
    currentPersonKey: () -> String?,
    onUpdated:        (mark: QuickMark, person: String?, onApplied: (Boolean) -> Unit) -> Unit
) {
    val lang = LocalAppLanguage.current
    val undoController = LocalUndoController.current
    val target = mark ?: return

    QuickMarkLocationDialog(
        mark = target,
        onConfirm = { stationId ->
            if (stationId != target.stationId) {
                val personAtRequest = currentPersonKey()
                val cityName = PollenStation.fromIdOrDefault(stationId).name(lang)
                onUpdated(target.copy(stationId = stationId), personAtRequest) { applied ->
                    if (applied) {
                        undoController.requestReported(
                            message = formatTemplate(AppStrings.get("undo.location_changed", lang), cityName),
                            actionLabel = AppStrings.get("undo.action", lang),
                            outcome = UndoOutcomeMessages(AppStrings.get("undo.nothing_restored", lang)),
                            guard = { currentPersonKey() == personAtRequest }
                        ) { report ->
                            onUpdated(target, personAtRequest, report)
                        }
                    }
                }
            }
            onDismiss()
        },
        onDismiss = onDismiss
    )
}
