package ee.nano.ui.diary

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.SymptomMark
import ee.nano.ui.common.TextInputKind
import ee.nano.ui.common.rememberDoneClearsFocus
import ee.nano.util.DateUtils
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
    var noteFocused by remember { mutableStateOf(false) }
    var dialogFocus by remember { mutableStateOf<FocusManager?>(null) }

    AlertDialog(
        onDismissRequest = {
            val focus = dialogFocus
            if (noteFocused && focus != null) focus.clearFocus() else onDismiss()
        },
        title  = { Text(AppStrings.get("calendar.symptom_day", lang)) },
        text   = {
            val focusManager = LocalFocusManager.current
            SideEffect { dialogFocus = focusManager }
            Column(
                modifier = Modifier
                    .testTag(SYMPTOM_NOTE_BODY_TAG)
                    .pointerInput(focusManager) { detectTapGestures { focusManager.clearFocus() } }
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_NORMAL)
            ) {
                Text(
                    text  = DateUtils.formatFullDate(date, lang),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_INFO)
                )
                EntryAuthorLine(existingMark?.authorUid)
                OutlinedTextField(
                    value           = text,
                    onValueChange   = { onTextChange(it.take(SymptomCalendarDefaults.NOTE_MAX_LENGTH)) },
                    keyboardOptions = TextInputKind.FREE_TEXT.keyboardOptions.copy(imeAction = ImeAction.Done),
                    keyboardActions = rememberDoneClearsFocus(),
                    label           = { Text(AppStrings.get("symmark.note_label", lang)) },
                    placeholder     = { Text(AppStrings.get("entry.notes_placeholder", lang)) },
                    singleLine      = false,
                    maxLines        = SymptomCalendarDefaults.NOTE_MAX_LINES,
                    modifier        = Modifier
                        .fillMaxWidth()
                        .testTag(SYMPTOM_NOTE_FIELD_TAG)
                        .onFocusChanged { noteFocused = it.isFocused }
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
        },
        confirmButton = {
            Button(
                onClick = { onSave(text.trim()) },
                modifier = Modifier.testTag("symptom-note-save"),
                shape = MaterialTheme.shapes.small
            ) {
                Text(AppStrings.get("symmark.save", lang))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)) {
                if (isEditing) {
                    TextButton(
                        onClick = { confirmingDelete = true },
                        modifier = Modifier.testTag("symptom-note-delete"),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        shape = MaterialTheme.shapes.small
                    ) { Text(AppStrings.get("symmark.delete", lang)) }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("symptom-note-cancel"),
                    shape = MaterialTheme.shapes.small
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

internal const val SYMPTOM_NOTE_BODY_TAG = "symptom-note-body"
internal const val SYMPTOM_NOTE_FIELD_TAG = "symptom-note-field"
