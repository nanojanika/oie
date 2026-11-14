package ee.nano.domain.usecase

import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DayRecordMerge
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.newRecordId
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.IClock

class ToggleDayMarkUseCase(
    private val dayMarks: IDayMarkRepository,
    private val remoteWrites: RemoteWriteRouter,
    private val dayLocks: DayWriteLocks,
    private val clock: IClock,
) {

    sealed interface Change {
        data object Toggle : Change

        data object Mark : Change
    }

    suspend operator fun invoke(
        change: Change,
        dateStr: String,
        note: String,
        targetUid: String?,
        currentStationId: () -> Int
    ): SymptomMark? = dayLocks.withDayLock(dateStr, targetUid) {
        when (change) {
            Change.Toggle -> toggleLocalSymptomMark(dateStr, note, targetUid, currentStationId)
            Change.Mark -> {
                markWithLocalSymptomMark(dateStr, note, targetUid, currentStationId)
                null
            }
        }
    }

    private fun onSymptomMarkToggled(targetUid: String?, mark: SymptomMark?, deletedMarkId: Long?) {
        remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), mark, deletedMarkId)
    }

    private suspend fun toggleLocalSymptomMark(dateStr: String, note: String, targetUid: String?, currentStationId: () -> Int): SymptomMark? {
        val existingMark = dayMarks.getSymptomMarkForDate(dateStr, targetUid)
        if (existingMark != null) {
            dayMarks.deleteSymptomMark(existingMark)
            onSymptomMarkToggled(targetUid, null, existingMark.id)
            return existingMark
        }
        insertLocalSymptomMark(dateStr, note, targetUid, currentStationId)
        return null
    }

    private suspend fun markWithLocalSymptomMark(dateStr: String, note: String, targetUid: String?, currentStationId: () -> Int) {
        val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)
        if (existing == null) {
            insertLocalSymptomMark(dateStr, note, targetUid, currentStationId)
            return
        }
        val withNote = if (note.isBlank()) existing else existing.copy(notes = DayRecordMerge.notes(listOf(existing.notes, note)))
        if (withNote != existing) {
            dayMarks.updateSymptomMark(withNote)
            onSymptomMarkToggled(targetUid, withNote, null)
        }
    }

    private suspend fun insertLocalSymptomMark(dateStr: String, note: String, targetUid: String?, currentStationId: () -> Int) {
        val mark = SymptomMark(
            id = newRecordId(), date = dateStr, notes = note, createdAt = clock.nowMillis(), targetUid = targetUid, stationId = currentStationId(),
            authorUid = remoteWrites.authorUid()
        )
        val id = try {
            dayMarks.insertSymptomMark(mark)
        } catch (e: RuntimeException) {
            if (!DayRecordConstraints.isOneMarkPerDateViolation(e)) throw e
            return
        }
        onSymptomMarkToggled(targetUid, mark.copy(id = id), null)
    }
}
