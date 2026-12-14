package ee.nano.domain.usecase

import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SyncState
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.IClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class EditDayMarkUseCase(
    private val dayMarks: IDayMarkRepository,
    private val remoteWrites: RemoteWriteRouter,
    private val dayLocks: DayWriteLocks,
    private val clock: IClock,
) {

    suspend fun updateNote(
        dateStr: String,
        note: String,
        stationId: Int,
        recordId: Long?,
        targetUid: String?,
        marked: Boolean? = null
    ): Boolean = dayLocks.withDayLock(dateStr, targetUid) {
        val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)?.takeIf { recordId == null || it.id == recordId }
            ?: return@withDayLock false
        val updated = existing.copy(notes = note, stationId = stationId, marked = marked ?: existing.marked)
        if (!updated.marked && updated.notes.isBlank()) {
            dayMarks.deleteSymptomMark(existing)
            remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), null, existing.id)
            return@withDayLock true
        }
        dayMarks.updateSymptomMark(updated)
        remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), updated, null)
        true
    }

    suspend fun removePlainMark(dateStr: String, markId: Long, targetUid: String?): Unit = dayLocks.withDayLock(dateStr, targetUid) {
        val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)?.takeIf { it.id == markId } ?: return@withDayLock
        dayMarks.deleteSymptomMark(existing)
        remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), null, existing.id)
    }

    suspend fun restoreMark(mark: SymptomMark, targetUid: String?): Boolean = dayLocks.withDayLock(mark.date, targetUid) {
        if (dayMarks.getSymptomMarkForDate(mark.date, targetUid) != null) return@withDayLock false
        val restored = mark.copy(targetUid = targetUid, syncState = SyncState.PENDING, updatedAt = clock.nowMillis())
        withContext(NonCancellable) {
            remoteWrites.dropSymptomMarkDelete(mark.id, targetUid)
            try {
                dayMarks.insertSymptomMark(restored)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                if (dayMarks.getSymptomMarkById(mark.id) == null) remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), null, mark.id)
                if (!DayRecordConstraints.isOneMarkPerDateViolation(e)) throw e
                return@withContext false
            }
            remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), restored, null)
            true
        }
    }

    suspend fun restoreRemoteMark(
        home: RemoteWriteRouter.MarkHome,
        mark: SymptomMark,
        targetUid: String?,
        alongWith: Set<Long> = emptySet()
    ): Boolean =
        dayLocks.withDayLock(mark.date, targetUid) {
            val markedHere = home == RemoteWriteRouter.MarkHome.OWN &&
                dayMarks.getSymptomMarkForDate(mark.date, null)?.let { it.id !in alongWith } == true
            !markedHere && remoteWrites.restoreRemoteSymptomMark(home, targetUid, mark, clock.nowMillis(), alongWith)
        }
}
