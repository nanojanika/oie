package ee.nano.ui.diary

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.SymptomMark
import ee.nano.ui.common.personLabel
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

internal const val DAY_MARK_ENTRY_FOR_TAG = "day-mark-entry-for"

internal fun dayMarkEntryForLabel(state: CalendarSectionState, lang: AppLanguage): String =
    "${AppStrings.get("diary.entry_for", lang)} " +
        personLabel(state.selectedContext.activePerson, state.activeProfile, state.linkedChildren, state.dependents, lang)

internal fun SymptomNoteDraft.dialogStationId(selectedStationId: Int): Int =
    if (origin.isExisting) markStationId else PollenStation.fromIdOrDefault(selectedStationId).id

internal data class DayNoteDates(val notedMarks: Set<String> = emptySet(), val noteOnly: Set<String> = emptySet()) {
    fun opensNote(date: String): Boolean = date in notedMarks || date in noteOnly
}

internal fun resolveDayNoteDates(
    activeTargetUid: String?,
    showOwnData: Boolean,
    localMarks: List<SymptomMark>,
    remoteOwnMarks: List<SymptomMark>,
    childMarks: List<SymptomMark>
): DayNoteDates {
    val records = when {
        activeTargetUid != null -> childMarks
        showOwnData -> localMarks + remoteOwnMarks
        else -> return DayNoteDates()
    }.filter { it.notes.isNotBlank() }
    return DayNoteDates(
        notedMarks = records.filter { it.marked }.mapTo(mutableSetOf()) { it.date },
        noteOnly = records.filter { !it.marked }.mapTo(mutableSetOf()) { it.date }
    )
}
