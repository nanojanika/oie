package ee.nano.ui.diary

import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.usecase.ChangeQuickMarkUseCase
import ee.nano.domain.usecase.EditDayMarkUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class CalendarDayMarkState(
    private val scope: CoroutineScope,
    private val session: CalendarSession,
    private val monthGrid: CalendarMonthGrid,
    private val dayMarks: IDayMarkRepository,
    private val toggleDayMark: ToggleDayMarkUseCase,
    private val editDayMark: EditDayMarkUseCase,
    private val changeQuickMark: ChangeQuickMarkUseCase,
    private val selectedDay: MutableStateFlow<DiaryInitialData?>,
    private val monitoredSymptomIds: () -> Set<Long>,
    private val currentStationId: () -> Int
) {

    private val _localQuickMarkIds = MutableStateFlow<Set<Long>>(emptySet())
    val localQuickMarkIds: StateFlow<Set<Long>> = _localQuickMarkIds.asStateFlow()

    private val _symptomMarkedDates = MutableStateFlow<Set<String>>(emptySet())
    val symptomMarkedDates: StateFlow<Set<String>> = _symptomMarkedDates.asStateFlow()

    private val _localSymptomMarks = MutableStateFlow<List<SymptomMark>>(emptyList())
    val localSymptomMarks: StateFlow<List<SymptomMark>> = _localSymptomMarks.asStateFlow()

    private val _localEntryMarkDates = MutableStateFlow<Set<String>>(emptySet())
    val localEntryMarkDates: StateFlow<Set<String>> = _localEntryMarkDates.asStateFlow()

    fun insertQuickMark(date: String, timeSlot: TimeSlot, hour: Int?, icon: String, stationId: Int) {
        val targetUid = session.activeTargetUid
        scope.launch {
            changeQuickMark.add(date, timeSlot, hour, icon, targetUid, stationId)
            reloadAfterQuickMarkChange(date)
        }
    }

    fun updateQuickMark(mark: QuickMark) {
        val targetUid = session.activeTargetUid
        scope.launch {
            changeQuickMark.correct(mark, targetUid)
            reloadAfterQuickMarkChange(mark.date)
        }
    }

    fun deleteQuickMark(mark: QuickMark) {
        val targetUid = session.activeTargetUid
        scope.launch {
            changeQuickMark.delete(mark, targetUid)
            reloadAfterQuickMarkChange(mark.date)
        }
    }

    private suspend fun reloadAfterQuickMarkChange(date: String) {
        session.reload()
        refreshSelectedDayQuickMarks(date)
    }

    private suspend fun changeDayMark(change: ToggleDayMarkUseCase.Change, dateStr: String, note: String, targetUid: String?) {
        when (toggleDayMark(change, dateStr, note, targetUid, monitoredSymptomIds, currentStationId)) {
            ToggleDayMarkUseCase.Stored.DIARY_ENTRY -> refreshAfterDiarySymptomToggle()
            ToggleDayMarkUseCase.Stored.SYMPTOM_MARK -> refreshSymptomMarks()
        }
    }

    fun toggleSymptomMark(dateStr: String, note: String) {
        scope.launch {
            val targetUid = session.activeTargetUid
            changeDayMark(ToggleDayMarkUseCase.Change.Toggle, dateStr, note, targetUid)
        }
    }

    fun markDay(dateStr: String, note: String) {
        scope.launch {
            val targetUid = session.activeTargetUid
            changeDayMark(ToggleDayMarkUseCase.Change.Mark, dateStr, note, targetUid)
        }
    }

    fun removeSymptomMark(dateStr: String, markId: Long) {
        scope.launch {
            val targetUid = session.activeTargetUid
            editDayMark.removePlainMark(dateStr, markId, targetUid)
            refreshSymptomMarks()
        }
    }

    fun removeEntryDayMark(dateStr: String, entryId: Long) {
        scope.launch {
            val targetUid = session.activeTargetUid
            changeDayMark(ToggleDayMarkUseCase.Change.RemoveFromEntry(entryId), dateStr, "", targetUid)
        }
    }

    private suspend fun refreshAfterDiarySymptomToggle() {
        refreshSymptomMarks()
        session.reload()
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
            val applied = editDayMark.updateNote(dateStr, note, stationId, ref?.id, ref?.fromDiaryEntry, targetUid, monitoredSymptomIds)
            if (applied) refreshSymptomMarks()
            onApplied(applied)
        }
    }

    private suspend fun refreshSelectedDayQuickMarks(date: String) {
        if (selectedDay.value?.dateStr != date) return
        val updatedMarks = dayMarks.getQuickMarksForDate(date, session.activeTargetUid)
        selectedDay.update { open -> if (open?.dateStr == date) open.copy(quickMarks = updatedMarks) else open }
    }

    private suspend fun refreshSymptomMarks() {
        val shown = session.shownMonth()
        val marks = monthGrid.loadSymptomMarksForMonth(shown)
        if (shown == session.shownMonth()) publishSymptomMarks(marks)
    }

    fun publishLocalQuickMarks(monthQuickMarks: List<QuickMark>) {
        _localQuickMarkIds.value = monthQuickMarks.map { it.id }.toSet()
    }

    fun publishSymptomMarks(result: CalendarMonthGrid.SymptomMarksResult) {
        _symptomMarkedDates.value  = result.dates
        _localSymptomMarks.value   = result.marks
        _localEntryMarkDates.value = result.entryDates
    }
}
