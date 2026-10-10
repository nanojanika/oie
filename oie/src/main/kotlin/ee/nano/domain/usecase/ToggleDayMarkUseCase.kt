package ee.nano.domain.usecase

import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DayRecordMerge
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithRows
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.newRecordId
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.IClock

class ToggleDayMarkUseCase(
    private val diaryEntries: IDiaryEntryRepository,
    private val dayMarks: IDayMarkRepository,
    private val remoteWrites: RemoteWriteRouter,
    private val dayLocks: DayWriteLocks,
    private val clock: IClock,
) {

    sealed interface Change {
        data object Toggle : Change

        data object Mark : Change

        data class RemoveFromEntry(val entryId: Long) : Change
    }

    enum class Stored { DIARY_ENTRY, SYMPTOM_MARK }

    private inner class Writes(private val targetUid: String?, val currentStationId: () -> Int) {
        suspend fun onDiaryEntrySaved(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>) =
            remoteWrites.uploadSavedDiaryEntry(entry, symptoms, allergens, targetUid)

        fun onDiaryEntryDeleted(entryId: Long) = remoteWrites.deleteDiaryEntryRemote(entryId, targetUid)

        fun onSymptomMarkToggled(mark: SymptomMark?, deletedMarkId: Long?) {
            remoteWrites.onSymptomMarkToggled(targetUid.orEmpty(), mark, deletedMarkId)
        }
    }

    suspend operator fun invoke(
        change: Change,
        dateStr: String,
        note: String,
        targetUid: String?,
        monitoredSymptomIds: () -> Set<Long>,
        currentStationId: () -> Int
    ): Stored = dayLocks.withDayLock(dateStr, targetUid) {
        val writes = Writes(targetUid, currentStationId)
        when (change) {
            Change.Toggle -> {
                val primarySymptomId = primaryMonitoredSymptomId(monitoredSymptomIds())
                if (primarySymptomId == null) {
                    toggleLocalSymptomMark(dateStr, note, targetUid, writes)
                    Stored.SYMPTOM_MARK
                } else {
                    toggleDiarySymptom(dateStr, note, targetUid, primarySymptomId, writes)
                    Stored.DIARY_ENTRY
                }
            }
            Change.Mark -> {
                val primarySymptomId = primaryMonitoredSymptomId(monitoredSymptomIds())
                if (primarySymptomId == null) {
                    markWithLocalSymptomMark(dateStr, note, targetUid, writes)
                    Stored.SYMPTOM_MARK
                } else {
                    markWithDiarySymptom(dateStr, note, targetUid, primarySymptomId, writes)
                    Stored.DIARY_ENTRY
                }
            }
            is Change.RemoveFromEntry -> {
                removeMonitoredSymptoms(dateStr, targetUid, change.entryId, monitoredSymptomIds, writes)
                Stored.DIARY_ENTRY
            }
        }
    }

    private suspend fun toggleDiarySymptom(dateStr: String, note: String, targetUid: String?, symptomId: Long, writes: Writes) {
        val day = diaryEntries.getEntryWithRowsForDate(dateStr, targetUid)
        if (day == null) {
            createDiaryEntryWithSymptom(dateStr, note, targetUid, symptomId, writes)
            return
        }

        if (day.symptoms.any { it.symptomId == symptomId }) {
            removeDiarySymptom(day, symptomId, writes)
        } else {
            markEntry(day, "", symptomId, writes)
        }
    }

    private suspend fun markWithDiarySymptom(dateStr: String, note: String, targetUid: String?, symptomId: Long, writes: Writes) {
        val day = diaryEntries.getEntryWithRowsForDate(dateStr, targetUid)
        if (day == null) {
            createDiaryEntryWithSymptom(dateStr, note, targetUid, symptomId, writes)
            return
        }
        markEntry(day, note, symptomId, writes)
    }

    private suspend fun markEntry(day: DiaryEntryWithRows, note: String, symptomId: Long, writes: Writes) {
        val entry = day.entry
        val withNote = if (note.isBlank()) entry else entry.copy(notes = DayRecordMerge.notes(listOf(entry.notes, note)))
        if (day.symptoms.none { it.symptomId == symptomId }) {
            val symptom = DiarySymptom(entry.id, symptomId, severity = null)
            if (withNote != entry) diaryEntries.updateEntryWithSymptom(withNote, symptom) else diaryEntries.insertDiarySymptom(symptom)
            writes.onDiaryEntrySaved(withNote, day.symptoms + symptom, day.allergens)
        } else if (withNote != entry) {
            diaryEntries.updateEntry(withNote)
            writes.onDiaryEntrySaved(withNote, day.symptoms, day.allergens)
        }
    }

    private suspend fun removeMonitoredSymptoms(
        dateStr: String,
        targetUid: String?,
        entryId: Long,
        monitoredSymptomIds: () -> Set<Long>,
        writes: Writes
    ) {
        var day = diaryEntries.getEntryWithRowsForDate(dateStr, targetUid)?.takeIf { it.entry.id == entryId } ?: return
        val monitored = monitoredSymptomIds().filter { it > 0 }.toSet()
        for (symptom in day.symptoms.filter { it.symptomId in monitored }) {
            if (removeDiarySymptom(day, symptom.symptomId, writes)) return
            day = day.copy(symptoms = day.symptoms - symptom)
        }
    }

    private suspend fun createDiaryEntryWithSymptom(dateStr: String, note: String, targetUid: String?, symptomId: Long, writes: Writes) {
        val entry = DiaryEntry(
            id = newRecordId(),
            date = dateStr,
            notes = note,
            createdAt = clock.nowMillis(),
            overallSeverity = ONE_TAP_ENTRY_OVERALL_SEVERITY,
            targetUid = targetUid,
            stationId = writes.currentStationId()
        )
        val symptom = DiarySymptom(entry.id, symptomId, severity = null)
        val entryId = try {
            diaryEntries.insertEntryWithRows(entry, listOf(symptom), emptyList())
        } catch (e: RuntimeException) {
            if (!DayRecordConstraints.isOneEntryPerDateViolation(e)) throw e
            markEntry(diaryEntries.getEntryWithRowsForDate(dateStr, targetUid) ?: throw e, note, symptomId, writes)
            return
        }
        writes.onDiaryEntrySaved(entry.copy(id = entryId), listOf(symptom.copy(diaryEntryId = entryId)), emptyList())
    }

    private suspend fun removeDiarySymptom(day: DiaryEntryWithRows, symptomId: Long, writes: Writes): Boolean {
        if (diaryEntries.removeDiarySymptomOrEmptyEntry(day.entry, symptomId)) {
            writes.onDiaryEntryDeleted(day.entry.id)
            return true
        }
        writes.onDiaryEntrySaved(day.entry, day.symptoms.filterNot { it.symptomId == symptomId }, day.allergens)
        return false
    }

    private suspend fun toggleLocalSymptomMark(dateStr: String, note: String, targetUid: String?, writes: Writes) {
        val existingMark = dayMarks.getSymptomMarkForDate(dateStr, targetUid)
        if (existingMark != null) {
            dayMarks.deleteSymptomMark(existingMark)
            writes.onSymptomMarkToggled(null, existingMark.id)
            return
        }
        insertLocalSymptomMark(dateStr, note, targetUid, writes)
    }

    private suspend fun markWithLocalSymptomMark(dateStr: String, note: String, targetUid: String?, writes: Writes) {
        val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)
        if (existing == null) {
            insertLocalSymptomMark(dateStr, note, targetUid, writes)
            return
        }
        val withNote = if (note.isBlank()) existing else existing.copy(notes = DayRecordMerge.notes(listOf(existing.notes, note)))
        if (withNote != existing) {
            dayMarks.updateSymptomMark(withNote)
            writes.onSymptomMarkToggled(withNote, null)
        }
    }

    private suspend fun insertLocalSymptomMark(dateStr: String, note: String, targetUid: String?, writes: Writes) {
        val mark = SymptomMark(
            id = newRecordId(), date = dateStr, notes = note, createdAt = clock.nowMillis(), targetUid = targetUid, stationId = writes.currentStationId()
        )
        val id = try {
            dayMarks.insertSymptomMark(mark)
        } catch (e: RuntimeException) {
            if (!DayRecordConstraints.isOneMarkPerDateViolation(e)) throw e
            return
        }
        writes.onSymptomMarkToggled(mark.copy(id = id), null)
    }

    companion object {
        private const val ONE_TAP_ENTRY_OVERALL_SEVERITY = 7

        fun primaryMonitoredSymptomId(monitoredSymptomIds: Set<Long>): Long? = monitoredSymptomIds.find { it > 0 }
    }
}
