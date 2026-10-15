package ee.nano.domain.usecase

import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.sync.RemoteWriteRouter

class EditDayMarkUseCase(
    private val dayMarks: IDayMarkRepository,
    private val remoteWrites: RemoteWriteRouter,
    private val dayLocks: DayWriteLocks,
) {

    suspend fun updateNote(
        dateStr: String,
        note: String,
        stationId: Int,
        recordId: Long?,
        targetUid: String?
    ): Boolean = dayLocks.withDayLock(dateStr, targetUid) {
        val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)?.takeIf { recordId == null || it.id == recordId }
            ?: return@withDayLock false
        val updated = existing.copy(notes = note, stationId = stationId)
        dayMarks.updateSymptomMark(updated)
        remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), updated, null)
        true
    }

    suspend fun removePlainMark(dateStr: String, markId: Long, targetUid: String?): Unit = dayLocks.withDayLock(dateStr, targetUid) {
        val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)?.takeIf { it.id == markId } ?: return@withDayLock
        dayMarks.deleteSymptomMark(existing)
        remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), null, existing.id)
    }
}
