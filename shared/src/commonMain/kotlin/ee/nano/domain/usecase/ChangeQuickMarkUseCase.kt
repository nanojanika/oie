package ee.nano.domain.usecase

import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.newRecordId
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.IClock

class ChangeQuickMarkUseCase(
    private val dayMarks: IDayMarkRepository,
    private val remoteWrites: RemoteWriteRouter,
    private val clock: IClock,
) {

    suspend fun add(date: String, timeSlot: TimeSlot, hour: Int?, icon: String, targetUid: String?, stationId: Int): QuickMark {
        val mark = QuickMark(
            id = newRecordId(), date = date, timeSlot = timeSlot, hour = hour, icon = icon,
            createdAt = clock.nowMillis(), targetUid = targetUid, stationId = stationId
        )
        val stored = mark.copy(id = dayMarks.insertQuickMark(mark))
        remoteWrites.uploadQuickMark(stored, stored.targetUid)
        return stored
    }

    suspend fun correct(mark: QuickMark, targetUid: String?): Boolean {
        if (dayMarks.updateQuickMark(mark) == 0) return false
        remoteWrites.uploadQuickMarkCorrection(mark, mark.targetUid ?: targetUid)
        return true
    }

    suspend fun delete(mark: QuickMark, targetUid: String?) {
        dayMarks.deleteQuickMark(mark)
        remoteWrites.deleteQuickMarkRemote(mark.id, mark.targetUid ?: targetUid)
    }
}
