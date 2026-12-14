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
    onDismiss:          () -> Unit,
    marked:             Boolean = true,
    onRemoveMark:       (String) -> Unit = {},
    onMarkAgain:        (String) -> Unit = {}
) {
    val lang = LocalAppLanguage.current
    val isEditing = existingLocalMark != null || existingRemoteMark != null
    val existingMark = existingLocalMark ?: existingRemoteMark
    val noteOnly = isEditing && !marked
    var confirmingDelete by rememberSaveable(date, existingMark?.id, existingMark?.targetUid) { mutableStateOf(false) }
    var noteFocused by remember { mutableStateOf(false) }
    var dialogFocus by remember { mutableStateOf<FocusManager?>(null) }

    AlertDialog(
        onDismissRequest = { dialogFocus?.takeIf { noteFocused }?.clearFocus() ?: onDismiss() },
        title  = { Text(AppStrings.get(if (noteOnly) "symmark.note_label" else "calendar.symptom_day", lang)) },
        text   = {
            val focusManager = LocalFocusManager.current
            SideEffect { dialogFocus = focusManager }
            SymptomNoteBody(
                date = date,
                text = text,
                authorUid = existingMark?.authorUid,
                noteOnly = noteOnly,
                stationId = stationId,
                onStationChange = onStationChange,
                onTextChange = onTextChange,
                onMarkAgain = { onMarkAgain(text.trim()) },
                onNoteFocus = { noteFocused = it },
                modifier = Modifier.pointerInput(focusManager) { detectTapGestures { focusManager.clearFocus() } }
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(text.trim()) },
                enabled = !noteOnly || text.isNotBlank(),
                modifier = Modifier.testTag("symptom-note-save"),
                shape = MaterialTheme.shapes.small
            ) { Text(AppStrings.get("symmark.save", lang)) }
        },
        dismissButton = {
            SymptomNoteDismissButtons(
                isEditing = isEditing,
                noteOnly = noteOnly,
                onDeleteClick = { if (!noteOnly && text.isNotBlank()) onRemoveMark(text.trim()) else confirmingDelete = true },
                onDismiss = onDismiss
            )
        }
    )

    if (confirmingDelete && isEditing) {
        SymptomNoteDeleteQuestion(
            noteOnly = noteOnly,
            onConfirm = {
                if (confirmingDelete) {
                    confirmingDelete = false
                    onDelete()
                }
            },
            onDismiss = { confirmingDelete = false }
        )
    }
}

@Composable
private fun SymptomNoteDeleteQuestion(noteOnly: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val lang = LocalAppLanguage.current
    DeleteConfirmDialog(
        title        = AppStrings.get(if (noteOnly) "symmark.delete_note_confirm_title" else "symmark.delete_confirm_title", lang),
        body         = AppStrings.get(if (noteOnly) "symmark.delete_note_confirm_body" else "symmark.delete_confirm_body", lang),
        confirmLabel = AppStrings.get("action.remove", lang),
        cancelLabel  = AppStrings.get("action.cancel", lang),
        onConfirm    = onConfirm,
        onDismiss    = onDismiss,
        testTagPrefix = "symptom-note-delete"
    )
}

@Composable
private fun SymptomNoteBody(
    date: String,
    text: String,
    authorUid: String?,
    noteOnly: Boolean,
    stationId: Int,
    onStationChange: (Int) -> Unit,
    onTextChange: (String) -> Unit,
    onMarkAgain: () -> Unit,
    onNoteFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    Column(
        modifier = modifier
            .testTag(SYMPTOM_NOTE_BODY_TAG)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_NORMAL)
    ) {
        Text(
            text  = DateUtils.formatFullDate(date, lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_INFO)
        )
        EntryAuthorLine(authorUid)
        if (noteOnly) {
            Text(
                text     = AppStrings.get("symmark.note_only_hint", lang),
                style    = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag(SYMPTOM_NOTE_ONLY_HINT_TAG)
            )
            OutlinedButton(
                onClick  = onMarkAgain,
                modifier = Modifier.testTag(SYMPTOM_NOTE_MARK_AGAIN_TAG),
                shape    = MaterialTheme.shapes.small
            ) { Text(AppStrings.get("symmark.mark_again", lang)) }
        }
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
                .onFocusChanged { onNoteFocus(it.isFocused) }
        )
        SymptomNoteStationChips(stationId, onStationChange)
    }
}

@Composable
private fun SymptomNoteStationChips(stationId: Int, onStationChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_NORMAL)) {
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

@Composable
private fun SymptomNoteDismissButtons(
    isEditing: Boolean,
    noteOnly: Boolean,
    onDeleteClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)) {
        if (isEditing) {
            TextButton(
                onClick = onDeleteClick,
                modifier = Modifier.testTag("symptom-note-delete"),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                shape = MaterialTheme.shapes.small
            ) { Text(AppStrings.get(if (noteOnly) "symmark.delete_note" else "symmark.delete", lang)) }
        }
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.testTag("symptom-note-cancel"),
            shape = MaterialTheme.shapes.small
        ) { Text(AppStrings.get("symmark.cancel", lang)) }
    }
}

internal const val SYMPTOM_NOTE_BODY_TAG = "symptom-note-body"
internal const val SYMPTOM_NOTE_FIELD_TAG = "symptom-note-field"
internal const val SYMPTOM_NOTE_ONLY_HINT_TAG = "symptom-note-only-hint"
internal const val SYMPTOM_NOTE_MARK_AGAIN_TAG = "symptom-note-mark-again"
