package ee.nano.domain.usecase

import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DayRecordMerge
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.newRecordId
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.sync.RemoteWriteRouter

class ToggleDayMarkUseCase(
    private val diaryEntries: IDiaryEntryRepository,
    private val dayMarks: IDayMarkRepository,
    private val remoteWrites: RemoteWriteRouter,
    private val dayLocks: DayWriteLocks,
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
        val entry = diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull()
        if (entry == null) {
            createDiaryEntryWithSymptom(dateStr, note, targetUid, symptomId, writes)
            return
        }

        val symptoms = diaryEntries.getDiarySymptomsForEntry(entry.id)
        if (symptoms.any { it.symptomId == symptomId }) {
            removeDiarySymptom(entry, symptoms, symptomId, writes)
        } else {
            markEntry(entry, "", symptomId, writes)
        }
    }

    private suspend fun markWithDiarySymptom(dateStr: String, note: String, targetUid: String?, symptomId: Long, writes: Writes) {
        val entry = diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull()
        if (entry == null) {
            createDiaryEntryWithSymptom(dateStr, note, targetUid, symptomId, writes)
            return
        }
        markEntry(entry, note, symptomId, writes)
    }

    private suspend fun markEntry(entry: DiaryEntry, note: String, symptomId: Long, writes: Writes) {
        val withNote = if (note.isBlank()) entry else entry.copy(notes = DayRecordMerge.notes(listOf(entry.notes, note)))
        val symptoms = diaryEntries.getDiarySymptomsForEntry(entry.id)
        if (symptoms.none { it.symptomId == symptomId }) {
            val symptom = DiarySymptom(entry.id, symptomId, severity = null)
            if (withNote != entry) diaryEntries.updateEntryWithSymptom(withNote, symptom) else diaryEntries.insertDiarySymptom(symptom)
            writes.onDiaryEntrySaved(withNote, symptoms + symptom, diaryEntries.getAllergensForEntryOnce(entry.id))
        } else if (withNote != entry) {
            diaryEntries.updateEntry(withNote)
            writes.onDiaryEntrySaved(withNote, symptoms, diaryEntries.getAllergensForEntryOnce(entry.id))
        }
    }

    private suspend fun removeMonitoredSymptoms(
        dateStr: String,
        targetUid: String?,
        entryId: Long,
        monitoredSymptomIds: () -> Set<Long>,
        writes: Writes
    ) {
        val entry = diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull { it.id == entryId } ?: return
        val monitored = monitoredSymptomIds().filter { it > 0 }.toSet()
        var symptoms = diaryEntries.getDiarySymptomsForEntry(entry.id)
        for (symptom in symptoms.filter { it.symptomId in monitored }) {
            if (removeDiarySymptom(entry, symptoms, symptom.symptomId, writes)) return
            symptoms = symptoms - symptom
        }
    }

    private suspend fun createDiaryEntryWithSymptom(dateStr: String, note: String, targetUid: String?, symptomId: Long, writes: Writes) {
        val entry = DiaryEntry(
            id = newRecordId(),
            date = dateStr,
            notes = note,
            overallSeverity = ONE_TAP_ENTRY_OVERALL_SEVERITY,
            targetUid = targetUid,
            stationId = writes.currentStationId()
        )
        val symptom = DiarySymptom(entry.id, symptomId, severity = null)
        val entryId = try {
            diaryEntries.insertEntryWithRows(entry, listOf(symptom), emptyList())
        } catch (e: RuntimeException) {
            if (!DayRecordConstraints.isOneEntryPerDateViolation(e)) throw e
            markEntry(diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull() ?: throw e, note, symptomId, writes)
            return
        }
        writes.onDiaryEntrySaved(entry.copy(id = entryId), listOf(symptom.copy(diaryEntryId = entryId)), emptyList())
    }

    private suspend fun removeDiarySymptom(entry: DiaryEntry, symptoms: List<DiarySymptom>, symptomId: Long, writes: Writes): Boolean {
        if (diaryEntries.removeDiarySymptomOrEmptyEntry(entry, symptomId)) {
            writes.onDiaryEntryDeleted(entry.id)
            return true
        }
        writes.onDiaryEntrySaved(entry, symptoms.filterNot { it.symptomId == symptomId }, diaryEntries.getAllergensForEntryOnce(entry.id))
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
        val mark = SymptomMark(id = newRecordId(), date = dateStr, notes = note, targetUid = targetUid, stationId = writes.currentStationId())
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
