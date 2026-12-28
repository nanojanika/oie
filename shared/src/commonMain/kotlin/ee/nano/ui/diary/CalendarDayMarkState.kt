package ee.nano.ui.diary

import ee.nano.domain.model.SymptomMark
import ee.nano.domain.usecase.EditDayMarkUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class CalendarDayMarkState(
    private val scope: CoroutineScope,
    private val session: CalendarSession,
    private val monthGrid: CalendarMonthGrid,
    private val toggleDayMark: ToggleDayMarkUseCase,
    private val editDayMark: EditDayMarkUseCase,
    private val currentStationId: () -> Int
) {

    private val _symptomMarkedDates = MutableStateFlow<Set<String>>(emptySet())
    val symptomMarkedDates: StateFlow<Set<String>> = _symptomMarkedDates.asStateFlow()

    private val _localSymptomMarks = MutableStateFlow<List<SymptomMark>>(emptyList())
    val localSymptomMarks: StateFlow<List<SymptomMark>> = _localSymptomMarks.asStateFlow()

    private suspend fun changeDayMark(
        change: ToggleDayMarkUseCase.Change,
        dateStr: String,
        note: String,
        targetUid: String?,
        stationId: () -> Int = currentStationId
    ): SymptomMark? {
        val removed = toggleDayMark(change, dateStr, note, targetUid, stationId)
        refreshSymptomMarks()
        return removed
    }

    fun toggleSymptomMark(dateStr: String, note: String, onRemoved: (mark: SymptomMark, targetUid: String?) -> Unit = { _, _ -> }) {
        scope.launch {
            val targetUid = session.activeTargetUid
            changeDayMark(ToggleDayMarkUseCase.Change.Toggle, dateStr, note, targetUid)?.let { onRemoved(it, targetUid) }
        }
    }

    suspend fun restoreSymptomMark(mark: SymptomMark, targetUid: String?): Boolean =
        editDayMark.restoreMark(mark, targetUid).also { if (it) refreshSymptomMarks() }

    fun markDay(dateStr: String, note: String, stationId: Int? = null) {
        scope.launch {
            val targetUid = session.activeTargetUid
            val station = stationId?.let { chosen -> { chosen } } ?: currentStationId
            changeDayMark(ToggleDayMarkUseCase.Change.Mark, dateStr, note, targetUid, station)
        }
    }

    fun removeSymptomMark(dateStr: String, markId: Long) {
        scope.launch {
            val targetUid = session.activeTargetUid
            editDayMark.removePlainMark(dateStr, markId, targetUid)
            refreshSymptomMarks()
        }
    }

    fun updateSymptomMarkNote(
        dateStr: String,
        note: String,
        stationId: Int,
        ref: DayMarkRef?,
        onApplied: (Boolean) -> Unit
    ) {
        scope.launch {
            val targetUid = session.activeTargetUid
            val applied = editDayMark.updateNote(dateStr, note, stationId, ref?.id, targetUid, ref?.marked)
            if (applied) refreshSymptomMarks()
            onApplied(applied)
        }
    }

    private suspend fun refreshSymptomMarks() {
        val shown = session.shownMonth()
        val marks = monthGrid.loadSymptomMarksForMonth(shown)
        if (shown == session.shownMonth()) publishSymptomMarks(marks)
    }

    fun publishSymptomMarks(result: CalendarMonthGrid.SymptomMarksResult) {
        _symptomMarkedDates.value = result.dates
        _localSymptomMarks.value  = result.marks
    }
}
