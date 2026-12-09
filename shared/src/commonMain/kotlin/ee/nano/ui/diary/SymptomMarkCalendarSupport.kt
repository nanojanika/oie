package ee.nano.ui.diary

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.SymptomMark
import ee.nano.ui.common.personLabel
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

internal const val DAY_MARK_ENTRY_FOR_TAG = "day-mark-entry-for"

internal const val DAY_MARK_REMOVE_TAG = "day-mark-remove"

internal fun dayMarkEntryForLabel(state: CalendarSectionState, lang: AppLanguage): String =
    "${AppStrings.get("diary.entry_for", lang)} " +
        personLabel(state.selectedContext.activePerson, state.activeProfile, state.linkedChildren, state.dependents, lang)

internal fun SymptomNoteDraft.dialogStationId(selectedStationId: Int): Int =
    if (origin.isExisting) markStationId else PollenStation.fromIdOrDefault(selectedStationId).id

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
