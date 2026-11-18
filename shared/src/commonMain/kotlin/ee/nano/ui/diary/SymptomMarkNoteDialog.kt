package ee.nano.ui.diary

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.SymptomMark
import ee.nano.ui.common.TextInputKind
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.common.outlinedFilterChipBorder

@Composable
fun SymptomMarkNoteDialog(
    date:               String,
    text:               String,
    existingLocalMark:  SymptomMark?,
    existingRemoteMark: SymptomMark?,
    isChildContext:     Boolean,
    stationId:          Int,
    onStationChange:    (Int) -> Unit,
    onTextChange:       (String) -> Unit,
    onSave:             (String) -> Unit,
    onDelete:           () -> Unit,
    onDismiss:          () -> Unit
) {
    val lang = LocalAppLanguage.current
    val isEditing = existingLocalMark != null || existingRemoteMark != null
    val existingMark = existingLocalMark ?: existingRemoteMark
    var confirmingDelete by rememberSaveable(date, existingMark?.id, existingMark?.targetUid) {
        mutableStateOf(false)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title  = { Text(if (isEditing) AppStrings.get("symmark.edit", lang) else AppStrings.get("calendar.symptom_day", lang)) },
        text   = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_NORMAL)
            ) {
                Text(
                    text  = if (isEditing) "${AppStrings.get("symmark.edit", lang)}:" else "${AppStrings.get("entry.notes_placeholder", lang)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_HINT)
                )
                EntryAuthorLine(existingMark?.authorUid)
                OutlinedTextField(
                    value         = text,
                    onValueChange = { onTextChange(it.take(SymptomCalendarDefaults.NOTE_MAX_LENGTH)) },
                    keyboardOptions = TextInputKind.FREE_TEXT.keyboardOptions,
                    placeholder   = { Text(AppStrings.get("entry.notes_placeholder", lang)) },
                    singleLine    = false,
                    maxLines      = SymptomCalendarDefaults.NOTE_MAX_LINES,
                    modifier      = Modifier.fillMaxWidth()
                )

                if (isEditing) {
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
                                onClick  = { onStationChange(station.id) },
                                label    = { Text(station.name(lang), style = MaterialTheme.typography.labelMedium) },
                                colors   = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(text.trim()) },
                modifier = Modifier.testTag("symptom-note-save")
            ) {
                Text(if (isEditing) AppStrings.get("symmark.edit", lang) else AppStrings.get("symmark.save", lang))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)) {
                if (isEditing) {
                    TextButton(
                        onClick = { confirmingDelete = true },
                        modifier = Modifier.testTag("symptom-note-delete"),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text(AppStrings.get("symmark.delete", lang)) }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("symptom-note-cancel")
                ) { Text(AppStrings.get("symmark.cancel", lang)) }
            }
        }
    )

    if (confirmingDelete && isEditing) {
        DeleteConfirmDialog(
            title        = AppStrings.get("symmark.delete_confirm_title", lang),
            body         = AppStrings.get("symmark.delete_confirm_body", lang),
            confirmLabel = AppStrings.get("action.remove", lang),
            cancelLabel  = AppStrings.get("action.cancel", lang),
            onConfirm    = {
                if (confirmingDelete) {
                    confirmingDelete = false
                    onDelete()
                }
            },
            onDismiss    = { confirmingDelete = false },
            testTagPrefix = "symptom-note-delete"
        )
    }
}
