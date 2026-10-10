package ee.nano.ui.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

@Composable
internal fun closeStaleDiarySheets(state: CalendarSectionState, onClose: () -> Unit): Boolean {
    var lastTarget by rememberSaveable { mutableStateOf(state.activeTargetUid) }
    var lastReasonKind by rememberSaveable { mutableStateOf(state.readOnlyReason.kind) }
    val currentOnClose by rememberUpdatedState(onClose)
    LaunchedEffect(state.activeTargetUid, state.readOnlyReason) {
        val close = shouldCloseDiarySheets(lastTarget, lastReasonKind, state.activeTargetUid, state.readOnlyReason)
        if (lastTarget != state.activeTargetUid || state.readOnlyReason != DiaryReadOnlyReason.ChildLoading) {
            lastReasonKind = state.readOnlyReason.kind
        }
        lastTarget = state.activeTargetUid
        if (close) currentOnClose()
    }
    return shouldCloseDiarySheets(lastTarget, lastReasonKind, state.activeTargetUid, state.readOnlyReason)
}

internal fun CalendarSectionState.withoutSheets(): CalendarSectionState = copy(
    selectedDay = null,
    showMedicationPicker = false,
    editingEntryId = null,
    selectedDateForEntry = null,
    showDayMedicationsDialog = false,
    showManageTakenLogs = false
)

internal fun shouldCloseDiarySheets(
    previousTarget: String?,
    previousReason: DiaryReadOnlyReason,
    target: String?,
    reason: DiaryReadOnlyReason
): Boolean = shouldCloseDiarySheets(previousTarget, previousReason.kind, target, reason)

internal fun shouldCloseDiarySheets(
    previousTarget: String?,
    previousReasonKind: ReadOnlyKind,
    target: String?,
    reason: DiaryReadOnlyReason
): Boolean =
    previousTarget != target ||
        (reason.kind != ReadOnlyKind.NONE && reason.kind != ReadOnlyKind.CHILD_LOADING && reason.kind != previousReasonKind)

internal enum class ReadOnlyKind { NONE, OWN_ACCOUNT_INACTIVE, CHILD_INACTIVE, CHILD_LOADING, CHILD_NOT_LINKED }

internal val DiaryReadOnlyReason.kind: ReadOnlyKind
    get() = when (this) {
        DiaryReadOnlyReason.None               -> ReadOnlyKind.NONE
        DiaryReadOnlyReason.OwnAccountInactive -> ReadOnlyKind.OWN_ACCOUNT_INACTIVE
        is DiaryReadOnlyReason.ChildInactive   -> ReadOnlyKind.CHILD_INACTIVE
        DiaryReadOnlyReason.ChildLoading       -> ReadOnlyKind.CHILD_LOADING
        DiaryReadOnlyReason.ChildNotLinked     -> ReadOnlyKind.CHILD_NOT_LINKED
    }
