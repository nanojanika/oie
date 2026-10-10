package ee.nano.domain.usecase

import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.sync.RemoteWriteRouter

class EditDayMarkUseCase(
    private val diaryEntries: IDiaryEntryRepository,
    private val dayMarks: IDayMarkRepository,
    private val remoteWrites: RemoteWriteRouter,
    private val dayLocks: DayWriteLocks,
) {

    suspend fun updateNote(
        dateStr: String,
        note: String,
        stationId: Int,
        recordId: Long?,
        fromDiaryEntry: Boolean?,
        targetUid: String?,
        monitoredSymptomIds: () -> Set<Long>
    ): Boolean = dayLocks.withDayLock(dateStr, targetUid) {
        val diaryEntryRecord = fromDiaryEntry ?: (ToggleDayMarkUseCase.primaryMonitoredSymptomId(monitoredSymptomIds()) != null)
        if (diaryEntryRecord) {
            val day = diaryEntries.getEntryWithRowsForDate(dateStr, targetUid)?.takeIf { recordId == null || it.entry.id == recordId }
                ?: return@withDayLock false
            val updated = day.entry.copy(notes = note, stationId = stationId)
            diaryEntries.updateEntry(updated)
            remoteWrites.uploadSavedDiaryEntry(updated, day.symptoms, day.allergens, targetUid)
        } else {
            val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)?.takeIf { recordId == null || it.id == recordId }
                ?: return@withDayLock false
            val updated = existing.copy(notes = note, stationId = stationId)
            dayMarks.updateSymptomMark(updated)
            remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), updated, null)
        }
        true
    }

    suspend fun removePlainMark(dateStr: String, markId: Long, targetUid: String?): Unit = dayLocks.withDayLock(dateStr, targetUid) {
        val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)?.takeIf { it.id == markId } ?: return@withDayLock
        dayMarks.deleteSymptomMark(existing)
        remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), null, existing.id)
    }
}
