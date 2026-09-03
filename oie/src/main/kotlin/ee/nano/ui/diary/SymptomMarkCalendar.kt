package ee.nano.ui.diary

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.domain.model.SymptomMark
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
fun SymptomMarkCalendar(
    state: CalendarSectionState,
    actions: CalendarSectionActions,
    monitoredSymptomLabel:  String? = null
) {
    val lang = LocalAppLanguage.current

    val markedDates: Set<String> = when {
        state.activeTargetUid != null -> state.activeRemoteDiaryDates
        state.showOwnData            -> state.localMarkedDates + state.remoteOwnSymptomDates
        else                         -> emptySet()
    }

    var noteDialogDate           by rememberSaveable { mutableStateOf<String?>(null) }
    var noteDialogText           by rememberSaveable { mutableStateOf("") }
    var noteDialogIsChildContext by rememberSaveable { mutableStateOf(false) }

    fun resetNoteDialog() {
        noteDialogDate           = null
        noteDialogText           = ""
        noteDialogIsChildContext = false
    }

    noteDialogDate?.let { date ->
        val dialogMarks = resolveSymptomDialogMarks(
            date = date,
            isChildContext = noteDialogIsChildContext,
            localMarks = state.localMarks,
            remoteOwnMarks = state.rawRemoteOwnSymptomMarks,
            childMarks = state.activeChildSymptomMarks
        )
        val existingLocalMark = dialogMarks.local
        val existingRemoteMark = dialogMarks.remote

        SymptomMarkNoteDialog(
            date               = date,
            text               = noteDialogText,
            existingLocalMark  = existingLocalMark,
            existingRemoteMark = existingRemoteMark,
            isChildContext     = noteDialogIsChildContext,
            onTextChange       = { noteDialogText = it },
            onSave             = { note ->
                when {
                    noteDialogIsChildContext -> actions.onSymptomDayLongPress(date, note)
                    existingLocalMark != null -> actions.onUpdateSymptomMarkNote(date, note)
                    existingRemoteMark != null -> {
                        val updated = existingRemoteMark.copy(notes = note)
                        actions.onUpdateRemoteOwnMark(updated)
                    }
                    else -> actions.onToggleSymptomMark(date, note)
                }
                resetNoteDialog()
            },
            onDelete           = {
                when {
                    noteDialogIsChildContext -> actions.onSymptomDayTap(date)
                    existingLocalMark != null -> actions.onToggleSymptomMark(date, null)
                    existingRemoteMark != null -> actions.onSymptomDayTap(date)
                }
                resetNoteDialog()
            },
            onDismiss          = { resetNoteDialog() }
        )
    }

    val isLandscape = rememberIsLandscape()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(if (isLandscape) SymptomCalendarDefaults.SCREEN_PADDING_LANDSCAPE else SymptomCalendarDefaults.SCREEN_PADDING),
        verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_NORMAL)
    ) {
        when (val calendarState = state.calendarState) {
            is CalendarUiState.Loading -> Box(
                modifier = Modifier.fillMaxWidth().height(SymptomCalendarDefaults.LOADING_BOX_HEIGHT),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }

            is CalendarUiState.Ready -> {
                SymptomCalendarGrid(
                    state       = calendarState,
                    markedDates = markedDates,
                    onPrev      = { actions.onNavigateMonth(-1) },
                    onNext      = { actions.onNavigateMonth(1) },
                    onDayTap    = { date ->
                        when (resolveSymptomDayTapAction(
                            isReadOnly = state.isSymptomTabReadOnly,
                            activeTargetUid = state.activeTargetUid,
                            date = date,
                            localMarkedDates = state.localMarkedDates,
                            remoteOwnSymptomDates = state.remoteOwnSymptomDates
                        )) {
                            SymptomDayTapAction.NONE -> Unit
                            SymptomDayTapAction.DELEGATE -> actions.onSymptomDayTap(date)
                            SymptomDayTapAction.TOGGLE_LOCAL -> actions.onToggleSymptomMark(date, null)
                        }
                    },
                    onDayLongPress = { date ->
                        createSymptomNoteDraft(
                            isReadOnly = state.isSymptomTabReadOnly,
                            activeTargetUid = state.activeTargetUid,
                            date = date,
                            localMarks = state.localMarks,
                            remoteOwnMarks = state.rawRemoteOwnSymptomMarks,
                            childMarks = state.activeChildSymptomMarks
                        )?.let { draft ->
                            noteDialogDate           = draft.date
                            noteDialogText           = draft.text
                            noteDialogIsChildContext = draft.isChildContext
                        }
                    },
                    onMonthSelected = { y, m -> actions.onNavigateToMonth(y, m) }
                )

                Spacer(modifier = Modifier.height(SymptomCalendarDefaults.SPACING_NORMAL))
                SymptomCalendarLegend(monitoredSymptomLabel)

                Spacer(Modifier.height(SymptomCalendarDefaults.SPACING_COMPACT))
                if (state.isSymptomTabReadOnly) {
                    Text(
                        text  = AppStrings.get("calendar.monitored_symptom_info", lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = SymptomCalendarDefaults.ALPHA_INFO),
                        modifier = Modifier.padding(horizontal = SymptomCalendarDefaults.SPACING_COMPACT)
                    )
                } else {
                    Text(
                        text  = AppStrings.get("symmark.wellbeing_hint", lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_MUTED),
                        modifier = Modifier.padding(horizontal = SymptomCalendarDefaults.SPACING_COMPACT)
                    )
                }
            }
        }
    }
}

internal enum class SymptomDayTapAction { NONE, DELEGATE, TOGGLE_LOCAL }

internal fun resolveSymptomDayTapAction(
    isReadOnly: Boolean,
    activeTargetUid: String?,
    date: String,
    localMarkedDates: Set<String>,
    remoteOwnSymptomDates: Set<String>
): SymptomDayTapAction = when {
    isReadOnly -> SymptomDayTapAction.NONE
    activeTargetUid != null -> SymptomDayTapAction.DELEGATE
    date !in localMarkedDates && date in remoteOwnSymptomDates -> SymptomDayTapAction.DELEGATE
    else -> SymptomDayTapAction.TOGGLE_LOCAL
}

internal data class SymptomNoteDraft(
    val date: String,
    val text: String,
    val isChildContext: Boolean
)

internal fun createSymptomNoteDraft(
    isReadOnly: Boolean,
    activeTargetUid: String?,
    date: String,
    localMarks: List<SymptomMark>,
    remoteOwnMarks: List<SymptomMark>,
    childMarks: List<SymptomMark>
): SymptomNoteDraft? {
    if (isReadOnly) return null

    val isChildContext = activeTargetUid != null
    val existingMark = if (isChildContext) {
        childMarks.find { it.date == date }
    } else {
        localMarks.find { it.date == date }
            ?: remoteOwnMarks.find { it.date == date }
    }
    return SymptomNoteDraft(date, existingMark?.notes.orEmpty(), isChildContext)
}

internal data class SymptomDialogMarks(
    val local: SymptomMark?,
    val remote: SymptomMark?
)

internal fun resolveSymptomDialogMarks(
    date: String,
    isChildContext: Boolean,
    localMarks: List<SymptomMark>,
    remoteOwnMarks: List<SymptomMark>,
    childMarks: List<SymptomMark>
): SymptomDialogMarks {
    if (isChildContext) {
        return SymptomDialogMarks(local = null, remote = childMarks.find { it.date == date })
    }
    val local = localMarks.find { it.date == date }
    return SymptomDialogMarks(
        local = local,
        remote = if (local == null) remoteOwnMarks.find { it.date == date } else null
    )
}
