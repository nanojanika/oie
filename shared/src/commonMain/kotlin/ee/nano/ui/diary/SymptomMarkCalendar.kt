package ee.nano.ui.diary

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import ee.nano.ui.common.personLabel
import ee.nano.ui.common.ClearWhenTurnedReadOnly
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.UndoController
import ee.nano.ui.common.UndoOutcomeMessages
import ee.nano.util.enumOrNull
import ee.nano.util.formatTemplate
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.domain.model.newRecordId
import ee.nano.domain.model.DayRecordMerge
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.SymptomMark
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
fun SymptomMarkCalendar(
    state: CalendarSectionState,
    actions: CalendarSectionActions,
    modifier:               Modifier = Modifier
) {
    val lang = LocalAppLanguage.current

    val markedDates = resolveSymptomMarkedDates(
        activeTargetUid = state.activeTargetUid,
        showOwnData = state.showOwnData,
        activeChildSymptomMarks = state.activeChildSymptomMarks,
        localMarkedDates = state.localMarkedDates,
        remoteOwnSymptomDates = state.remoteOwnSymptomDates
    )

    var noteDialogDate           by rememberSaveable { mutableStateOf<String?>(null) }
    var noteDialogText           by rememberSaveable { mutableStateOf("") }
    var noteDialogOrigin         by rememberSaveable { mutableStateOf<String?>(null) }
    var noteDialogTargetUid      by rememberSaveable { mutableStateOf<String?>(null) }
    var noteDialogMarkId         by rememberSaveable { mutableLongStateOf(0L) }
    var noteDialogIsDependent    by rememberSaveable { mutableStateOf(false) }
    var noteDialogDayMarkIds     by rememberSaveable { mutableStateOf(longArrayOf()) }
    var noteDialogMarkCreatedAt  by rememberSaveable { mutableLongStateOf(0L) }
    var noteDialogMarkStationId  by rememberSaveable { mutableIntStateOf(PollenStation.DEFAULT.id) }
    var noteDialogAuthorUid      by rememberSaveable { mutableStateOf<String?>(null) }
    var noteDialogOriginalStationId by rememberSaveable { mutableIntStateOf(PollenStation.DEFAULT.id) }
    var focusDateToRestore       by remember { mutableStateOf<String?>(null) }
    var removalToConfirmDate     by rememberSaveable { mutableStateOf<String?>(null) }
    var removalToConfirmTarget   by rememberSaveable { mutableStateOf<String?>(null) }
    val undoController = LocalUndoController.current

    fun tapSymptomDay(date: String) {
        val offerRestore: (RemovedDayMark) -> Unit = { removed ->
            offerDayMarkRestore(undoController, removed, lang, actions.currentPersonKey, actions.onRestoreDayMark)
        }
        when (resolveSymptomDayTapAction(
            isReadOnly = state.isSymptomTabReadOnly,
            activeTargetUid = state.activeTargetUid,
            date = date,
            localMarkedDates = state.localMarkedDates,
            remoteOwnSymptomDates = state.remoteOwnSymptomDates
        )) {
            SymptomDayTapAction.NONE -> Unit
            SymptomDayTapAction.DELEGATE -> actions.onSymptomDayTap(date, offerRestore)
            SymptomDayTapAction.TOGGLE_LOCAL -> actions.onToggleSymptomMark(date, null, offerRestore)
        }
    }

    fun noteRemovedByTap(date: String): String? = if (date in markedDates) {
        dayMarkNoteAt(date, state.activeTargetUid, state.localMarks, state.rawRemoteOwnSymptomMarks, state.activeChildSymptomMarks)
    } else {
        null
    }

    fun closeRemovalQuestion() {
        focusDateToRestore = removalToConfirmDate
        removalToConfirmDate = null
        removalToConfirmTarget = null
    }

    fun resetNoteDialog() {
        noteDialogDate           = null
        noteDialogText           = ""
        noteDialogOrigin         = null
        noteDialogTargetUid      = null
        noteDialogMarkId         = 0L
        noteDialogIsDependent    = false
        noteDialogDayMarkIds     = longArrayOf()
        noteDialogMarkCreatedAt  = 0L
        noteDialogMarkStationId  = PollenStation.DEFAULT.id
        noteDialogOriginalStationId = PollenStation.DEFAULT.id
        noteDialogAuthorUid      = null
    }

    fun closeNoteDialog() {
        focusDateToRestore = noteDialogDate
        resetNoteDialog()
    }

    LaunchedEffect(noteDialogDate, noteDialogOrigin, noteDialogTargetUid, state.activeTargetUid) {
        if (noteDialogDate != null &&
            (noteDialogOrigin == null || noteDialogTargetUid != state.activeTargetUid)
        ) {
            focusDateToRestore = null
            resetNoteDialog()
        }
    }

    ClearWhenTurnedReadOnly(state.isSymptomTabReadOnly) {
        focusDateToRestore = null
        resetNoteDialog()
        removalToConfirmDate = null
    }

    LaunchedEffect(removalToConfirmDate, removalToConfirmTarget, state.activeTargetUid) {
        if (removalToConfirmDate != null && removalToConfirmTarget != state.activeTargetUid) removalToConfirmDate = null
    }

    removalToConfirmDate
        ?.takeIf { removalToConfirmTarget == state.activeTargetUid && !state.isSymptomTabReadOnly }
        ?.let { date ->
            DeleteConfirmDialog(
                title         = AppStrings.get("symmark.remove_with_note", lang),
                body          = noteRemovedByTap(date)
                    ?.let { formatTemplate(AppStrings.get("symmark.remove_with_note_body", lang), it) }
                    .orEmpty(),
                confirmLabel  = AppStrings.get("action.remove", lang),
                cancelLabel   = AppStrings.get("action.cancel", lang),
                onConfirm     = {
                    closeRemovalQuestion()
                    if (date in markedDates) tapSymptomDay(date)
                },
                onDismiss     = { closeRemovalQuestion() },
                testTagPrefix = DAY_MARK_REMOVE_TAG
            )
        }

    noteDialogDate
        ?.takeIf { noteDialogTargetUid == state.activeTargetUid && !state.isSymptomTabReadOnly }
        ?.let { date ->
        val origin = enumOrNull<SymptomNoteOrigin>(noteDialogOrigin) ?: return@let
        val markIdAtOpen = noteDialogMarkId
        val homeAtOpen = remoteMarkHome(noteDialogTargetUid, noteDialogIsDependent)
        val seenMarkIdsAtOpen = noteDialogDayMarkIds.toSet()
        val existingMark = if (origin.isExisting) {
            SymptomMark(
                id = markIdAtOpen,
                date = date,
                notes = noteDialogText,
                createdAt = noteDialogMarkCreatedAt,
                stationId = noteDialogMarkStationId,
                targetUid = noteDialogTargetUid,
                authorUid = noteDialogAuthorUid
            )
        } else {
            null
        }
        val existingLocalMark = existingMark.takeIf { origin == SymptomNoteOrigin.LOCAL }
        val existingRemoteMark = existingMark.takeIf {
            origin == SymptomNoteOrigin.REMOTE_OWN || origin == SymptomNoteOrigin.CHILD
        }
        val isChildContext = origin == SymptomNoteOrigin.NEW_CHILD || origin == SymptomNoteOrigin.CHILD

        fun applySave(note: String, stationId: Int, onApplied: (Boolean) -> Unit = {}) {
            when (origin) {
                SymptomNoteOrigin.NEW_CHILD,
                SymptomNoteOrigin.CHILD ->
                    onApplied(actions.onSymptomDayLongPress(date, note, stationId, existingRemoteMark))
                SymptomNoteOrigin.LOCAL ->
                    actions.onUpdateSymptomMarkNote(date, note, stationId, DayMarkRef(markIdAtOpen), onApplied)
                SymptomNoteOrigin.REMOTE_OWN ->
                    onApplied(
                        actions.onUpdateRemoteOwnMark(
                            requireNotNull(existingRemoteMark).copy(notes = note, stationId = stationId)
                        )
                    )
                SymptomNoteOrigin.NEW_LOCAL -> {
                    actions.onMarkDay(date, note, stationId)
                    onApplied(true)
                }
            }
        }

        SymptomMarkNoteDialog(
            date               = date,
            text               = noteDialogText,
            existingLocalMark  = existingLocalMark,
            existingRemoteMark = existingRemoteMark,
            isChildContext     = isChildContext,
            stationId          = noteDialogMarkStationId,
            onStationChange    = { noteDialogMarkStationId = it },
            onTextChange       = { noteDialogText = it },
            onSave             = { note ->
                val chosenStation = noteDialogMarkStationId
                val previousStation = noteDialogOriginalStationId
                val personAtRequest = actions.currentPersonKey()

                applySave(note, chosenStation) { applied ->
                    if (applied && origin.isExisting && chosenStation != previousStation) {
                        val cityName = PollenStation.fromIdOrDefault(chosenStation).name(lang)
                        undoController.requestReported(
                            message = formatTemplate(AppStrings.get("undo.location_changed", lang), cityName),
                            actionLabel = AppStrings.get("undo.action", lang),
                            outcome = UndoOutcomeMessages(AppStrings.get("undo.nothing_restored", lang)),
                            guard = { actions.currentPersonKey() == personAtRequest }
                        ) { report ->
                            applySave(note, previousStation, report)
                        }
                    }
                }
                closeNoteDialog()
            },
            onDelete           = {
                when (origin) {
                    SymptomNoteOrigin.CHILD,
                    SymptomNoteOrigin.REMOTE_OWN ->
                        actions.onDeleteRemoteSymptomMark(homeAtOpen, date, markIdAtOpen, seenMarkIdsAtOpen)
                    SymptomNoteOrigin.LOCAL -> actions.onRemoveSymptomMark(date, noteDialogMarkId)
                    SymptomNoteOrigin.NEW_CHILD,
                    SymptomNoteOrigin.NEW_LOCAL -> Unit
                }
                closeNoteDialog()
            },
            onDismiss          = { closeNoteDialog() }
        )
    }

    val compactHeight = rememberIsCompactHeight()
    val screenPadding = if (compactHeight) SymptomCalendarDefaults.SCREEN_PADDING_COMPACT_HEIGHT else SymptomCalendarDefaults.SCREEN_PADDING

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = screenPadding),
        verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_NORMAL)
    ) {
        Text(
            text     = dayMarkEntryForLabel(state, lang),
            style    = MaterialTheme.typography.labelMedium,
            color    = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_INFO),
            modifier = Modifier.padding(horizontal = screenPadding).testTag(DAY_MARK_ENTRY_FOR_TAG)
        )
        when (val calendarState = state.calendarState) {
            is CalendarUiState.Loading -> Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = screenPadding).height(SymptomCalendarDefaults.LOADING_BOX_HEIGHT),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }

            is CalendarUiState.Ready -> {
                val visibleDates = calendarState.days
                    .asSequence()
                    .filterNot(CalendarDay::isPadding)
                    .map(CalendarDay::dateStr)
                    .toList()
                val dayFocusRequesters = remember(visibleDates) {
                    visibleDates.associateWith { FocusRequester() }
                }

                LaunchedEffect(
                    noteDialogDate,
                    removalToConfirmDate,
                    focusDateToRestore,
                    calendarState.year,
                    calendarState.month
                ) {
                    val date = focusDateToRestore ?: return@LaunchedEffect
                    if (noteDialogDate != null || removalToConfirmDate != null) return@LaunchedEffect
                    val requester = dayFocusRequesters[date] ?: run {
                        focusDateToRestore = null
                        return@LaunchedEffect
                    }
                    repeat(FOCUS_RESTORE_FRAME_LIMIT) {
                        withFrameNanos { }
                        requester.requestFocus()
                    }
                    focusDateToRestore = null
                }

                SymptomCalendarGrid(
                    state       = calendarState,
                    markedDates = markedDates,
                    onPrev      = { actions.onNavigateMonth(-1) },
                    onNext      = { actions.onNavigateMonth(1) },
                    onDayTap    = { date ->
                        if (!state.isSymptomTabReadOnly && noteRemovedByTap(date) != null) {
                            removalToConfirmDate = date
                            removalToConfirmTarget = state.activeTargetUid
                        } else {
                            tapSymptomDay(date)
                        }
                    },
                    onDayLongPress = { date ->
                        createSymptomNoteDraft(
                            isReadOnly = state.isSymptomTabReadOnly,
                            activeTargetUid = state.activeTargetUid,
                            date = date,
                            localMarks = state.localMarks,
                            remoteOwnMarks = state.rawRemoteOwnSymptomMarks,
                            childMarks = state.activeChildSymptomMarks,
                            preselectedStationId = state.selectedContext.station.id
                        )?.let { draft ->
                            noteDialogDate           = draft.date
                            noteDialogText           = draft.text
                            noteDialogOrigin         = draft.origin.name
                            noteDialogTargetUid      = draft.targetUid
                            noteDialogMarkId         = draft.markId
                            noteDialogIsDependent    = draft.targetUid != null &&
                                draft.targetUid == state.selectedDependentId
                            noteDialogDayMarkIds     = dayMarkIdsAtOpen(
                                draft.origin, date, state.rawRemoteOwnSymptomMarks, state.activeChildSymptomMarks
                            ).toLongArray()
                            noteDialogMarkCreatedAt  = draft.markCreatedAt
                            noteDialogAuthorUid      = draft.authorUid
                            noteDialogMarkStationId  = draft.markStationId
                            noteDialogOriginalStationId = draft.markStationId
                        }
                    },
                    dayFocusRequester = dayFocusRequesters::get,
                    isReadOnly  = state.isSymptomTabReadOnly,
                    onMonthSelected = { y, m -> actions.onNavigateToMonth(y, m) }
                )

                Column(
                    modifier = Modifier.padding(horizontal = screenPadding),
                    verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_NORMAL)
                ) {
                    Spacer(modifier = Modifier.height(SymptomCalendarDefaults.SPACING_NORMAL))
                    SymptomCalendarLegend()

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
}

private const val FOCUS_RESTORE_FRAME_LIMIT = 12

internal const val DAY_MARK_ENTRY_FOR_TAG = "day-mark-entry-for"

internal fun dayMarkEntryForLabel(state: CalendarSectionState, lang: AppLanguage): String =
    "${AppStrings.get("diary.entry_for", lang)} " +
        personLabel(state.selectedContext.activePerson, state.activeProfile, state.linkedChildren, state.dependents, lang)

internal fun offerDayMarkRestore(
    undoController: UndoController,
    removed: RemovedDayMark,
    lang: AppLanguage,
    currentPersonKey: () -> String?,
    restore: (RemovedDayMark, (Boolean) -> Unit) -> Unit
) {
    undoController.requestReported(
        message = AppStrings.get("undo.mark_removed", lang),
        actionLabel = AppStrings.get("undo.restore_mark", lang),
        outcome = UndoOutcomeMessages(
            nothingRestored = AppStrings.get("undo.mark_not_restored", lang),
            restored = AppStrings.get("undo.mark_restored", lang)
        ),
        guard = { currentPersonKey() == removed.personKey }
    ) { report -> restore(removed, report) }
}

internal const val DAY_MARK_REMOVE_TAG = "day-mark-remove"

internal fun dayMarkNoteAt(
    date: String,
    activeTargetUid: String?,
    localMarks: List<SymptomMark>,
    remoteOwnMarks: List<SymptomMark>,
    childMarks: List<SymptomMark>
): String? {
    val marks = if (activeTargetUid != null) childMarks else localMarks + remoteOwnMarks
    return marks.asSequence()
        .filter { it.date == date }
        .map { it.notes.trim() }
        .firstOrNull { it.isNotEmpty() }
}

internal fun resolveSymptomMarkedDates(
    activeTargetUid: String?,
    showOwnData: Boolean,
    activeChildSymptomMarks: List<SymptomMark>,
    localMarkedDates: Set<String>,
    remoteOwnSymptomDates: Set<String>
): Set<String> = when {
    activeTargetUid != null -> activeChildSymptomMarks.mapTo(mutableSetOf()) { it.date }
    showOwnData -> localMarkedDates + remoteOwnSymptomDates
    else -> emptySet()
}

internal enum class SymptomDayTapAction { NONE, DELEGATE, TOGGLE_LOCAL }

internal enum class SymptomNoteOrigin(val isExisting: Boolean) {
    NEW_LOCAL(false),
    LOCAL(true),
    REMOTE_OWN(true),
    NEW_CHILD(false),
    CHILD(true)
}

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
    val origin: SymptomNoteOrigin,
    val targetUid: String?,
    val markId: Long,
    val markCreatedAt: Long,
    val markStationId: Int,
    val authorUid: String? = null
)

internal fun createSymptomNoteDraft(
    isReadOnly: Boolean,
    activeTargetUid: String?,
    date: String,
    localMarks: List<SymptomMark>,
    remoteOwnMarks: List<SymptomMark>,
    childMarks: List<SymptomMark>,
    preselectedStationId: Int = PollenStation.DEFAULT.id
): SymptomNoteDraft? {
    if (isReadOnly) return null

    val isChildContext = activeTargetUid != null
    val localMark = if (isChildContext) null else localMarks.find { it.date == date }
    val existingMark = if (isChildContext) {
        childMarks.find { it.date == date }
    } else {
        localMark ?: remoteOwnMarks.find { it.date == date }
    }
    val origin = when {
        isChildContext && existingMark != null -> SymptomNoteOrigin.CHILD
        isChildContext -> SymptomNoteOrigin.NEW_CHILD
        existingMark == null -> SymptomNoteOrigin.NEW_LOCAL
        localMark != null -> SymptomNoteOrigin.LOCAL
        else -> SymptomNoteOrigin.REMOTE_OWN
    }
    return SymptomNoteDraft(
        date = date,
        text = existingMark?.notes.orEmpty(),
        origin = origin,
        targetUid = activeTargetUid,
        markId = existingMark?.id ?: 0L,
        markCreatedAt = existingMark?.createdAt ?: 0L,
        markStationId = existingMark
            ?.let { PollenStation.fromIdOrDefault(it.stationId).id }
            ?: PollenStation.fromIdOrDefault(preselectedStationId).id,
        authorUid = existingMark?.authorUid
    )
}

internal enum class SymptomMarkRoute { CHILD, DEPENDENT, NONE }

internal fun resolveSymptomMarkRoute(childUid: String?, dependentId: String?): SymptomMarkRoute = when {
    childUid != null -> SymptomMarkRoute.CHILD
    dependentId != null -> SymptomMarkRoute.DEPENDENT
    else -> SymptomMarkRoute.NONE
}

internal fun buildSymptomMarkForUpload(
    existing: SymptomMark?,
    date: String,
    note: String,
    stationId: Int,
    now: Long
): SymptomMark = existing?.copy(notes = note, stationId = stationId)
    ?: SymptomMark(
        id = newRecordId(),
        date = date,
        notes = note,
        createdAt = now,
        stationId = stationId
    )

internal fun resolveSymptomMarkForSave(
    opened: SymptomMark?,
    live: SymptomMark?,
    date: String,
    note: String,
    stationId: Int,
    now: Long
): SymptomMark = when {
    opened != null -> buildSymptomMarkForUpload(opened, date, note, stationId, now)
    live != null -> buildSymptomMarkForUpload(
        live, date, DayRecordMerge.notes(listOf(live.notes, note)), live.stationId, now
    )
    else -> buildSymptomMarkForUpload(null, date, note, stationId, now)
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
