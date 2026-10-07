package ee.nano.ui.diary

import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.newRecordId
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class CalendarDayMarkState(
    private val scope: CoroutineScope,
    private val session: CalendarSession,
    private val monthGrid: CalendarMonthGrid,
    private val diaryEntries: IDiaryEntryRepository,
    private val dayMarks: IDayMarkRepository,
    private val toggleDayMark: ToggleDayMarkUseCase,
    private val dayLock: (String, String?) -> Mutex,
    private val selectedDay: MutableStateFlow<DiaryInitialData?>,
    private val monitoredSymptomIds: () -> Set<Long>,
    private val currentStationId: () -> Int,
    private val remoteWrites: RemoteWriteRouter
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
        scope.launch {
            val mark = QuickMark(id = newRecordId(), date = date, timeSlot = timeSlot, hour = hour, icon = icon, targetUid = session.activeTargetUid, stationId = stationId)
            val rowId = dayMarks.insertQuickMark(mark)
            remoteWrites.uploadQuickMark(mark.copy(id = rowId), mark.targetUid)
            session.reload()
            refreshSelectedDayQuickMarks(date)
        }
    }

    fun updateQuickMark(mark: QuickMark) {
        val targetUid = session.activeTargetUid
        scope.launch {
            val rowsUpdated = dayMarks.updateQuickMark(mark)
            if (rowsUpdated == 0) {
                session.reload()
                refreshSelectedDayQuickMarks(mark.date)
                return@launch
            }
            remoteWrites.uploadQuickMarkCorrection(mark, mark.targetUid ?: targetUid)
            session.reload()
            refreshSelectedDayQuickMarks(mark.date)
        }
    }

    fun deleteQuickMark(mark: QuickMark) {
        val targetUid = session.activeTargetUid
        scope.launch {
            dayMarks.deleteQuickMark(mark)
            remoteWrites.deleteQuickMarkRemote(mark.id, mark.targetUid ?: targetUid)
            session.reload()
            refreshSelectedDayQuickMarks(mark.date)
        }
    }

    private fun primaryMonitoredSymptomId(): Long? = ToggleDayMarkUseCase.primaryMonitoredSymptomId(monitoredSymptomIds())

    private suspend fun changeDayMark(change: ToggleDayMarkUseCase.Change, dateStr: String, note: String, targetUid: String?) {
        when (toggleDayMark(change, dateStr, note, targetUid, monitoredSymptomIds, currentStationId)) {
            ToggleDayMarkUseCase.Stored.DIARY_ENTRY -> refreshAfterDiarySymptomToggle()
            ToggleDayMarkUseCase.Stored.SYMPTOM_MARK -> refreshSymptomMarks()
        }
    }

    fun toggleSymptomMark(dateStr: String, note: String) {
        scope.launch {
            val targetUid = session.activeTargetUid
            dayLock(dateStr, targetUid).withLock {
                changeDayMark(ToggleDayMarkUseCase.Change.Toggle, dateStr, note, targetUid)
            }
        }
    }

    fun markDay(dateStr: String, note: String) {
        scope.launch {
            val targetUid = session.activeTargetUid
            dayLock(dateStr, targetUid).withLock {
                changeDayMark(ToggleDayMarkUseCase.Change.Mark, dateStr, note, targetUid)
            }
        }
    }

    fun removeSymptomMark(dateStr: String, markId: Long) {
        scope.launch {
            val targetUid = session.activeTargetUid
            dayLock(dateStr, targetUid).withLock {
                val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)?.takeIf { it.id == markId }
                if (existing != null) {
                    dayMarks.deleteSymptomMark(existing)
                    remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), null, existing.id)
                }
                refreshSymptomMarks()
            }
        }
    }

    fun removeEntryDayMark(dateStr: String, entryId: Long) {
        scope.launch {
            val targetUid = session.activeTargetUid
            dayLock(dateStr, targetUid).withLock {
                changeDayMark(ToggleDayMarkUseCase.Change.RemoveFromEntry(entryId), dateStr, "", targetUid)
            }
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
            dayLock(dateStr, targetUid).withLock {
                val fromDiaryEntry = ref?.fromDiaryEntry ?: (primaryMonitoredSymptomId() != null)
                if (fromDiaryEntry) {
                    val entry = diaryEntries.getEntriesForDate(dateStr, targetUid)
                        .firstOrNull { ref == null || it.id == ref.id }
                    if (entry == null) {
                        onApplied(false)
                        return@withLock
                    }
                    val updated = entry.copy(notes = note, stationId = stationId)
                    diaryEntries.updateEntry(updated)
                    remoteWrites.uploadSavedDiaryEntry(
                        updated, diaryEntries.getDiarySymptomsForEntry(entry.id), diaryEntries.getAllergensForEntryOnce(entry.id), targetUid
                    )
                } else {
                    val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)
                        ?.takeIf { ref == null || it.id == ref.id }
                    if (existing == null) {
                        onApplied(false)
                        return@withLock
                    }
                    val updated = existing.copy(notes = note, stationId = stationId)
                    dayMarks.updateSymptomMark(updated)
                    remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), updated, null)
                }
                refreshSymptomMarks()
                onApplied(true)
            }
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
