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
    ): Stored {
        val writes = Writes(targetUid, currentStationId)
        return when (change) {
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
            addDiarySymptom(entry, symptoms, symptomId, writes)
        }
    }

    private suspend fun markWithDiarySymptom(dateStr: String, note: String, targetUid: String?, symptomId: Long, writes: Writes) {
        val entry = diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull()
        if (entry == null) {
            createDiaryEntryWithSymptom(dateStr, note, targetUid, symptomId, writes)
            return
        }
        val withNote = if (note.isBlank()) entry else entry.copy(notes = DayRecordMerge.notes(listOf(entry.notes, note)))
        if (withNote != entry) diaryEntries.updateEntry(withNote)
        val symptoms = diaryEntries.getDiarySymptomsForEntry(entry.id)
        if (symptoms.none { it.symptomId == symptomId }) {
            addDiarySymptom(withNote, symptoms, symptomId, writes)
        } else if (withNote != entry) {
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
        symptoms.filter { it.symptomId in monitored }.forEach { symptom ->
            removeDiarySymptom(entry, symptoms, symptom.symptomId, writes)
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
        val entryId = try {
            diaryEntries.insertEntry(entry)
        } catch (e: RuntimeException) {
            if (!DayRecordConstraints.isOneEntryPerDateViolation(e)) throw e
            val existing = diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull() ?: throw e
            val symptoms = diaryEntries.getDiarySymptomsForEntry(existing.id)
            if (symptoms.none { it.symptomId == symptomId }) addDiarySymptom(existing, symptoms, symptomId, writes)
            return
        }
        val symptom = DiarySymptom(entryId, symptomId, severity = null)
        diaryEntries.insertDiarySymptom(symptom)
        writes.onDiaryEntrySaved(entry.copy(id = entryId), listOf(symptom), emptyList())
    }

    private suspend fun removeDiarySymptom(entry: DiaryEntry, symptoms: List<DiarySymptom>, symptomId: Long, writes: Writes) {
        diaryEntries.deleteDiarySymptom(entry.id, symptomId)
        val remainingSymptoms = symptoms.filterNot { it.symptomId == symptomId }
        val allergens = diaryEntries.getAllergensForEntryOnce(entry.id)
        if (remainingSymptoms.isEmpty() && allergens.isEmpty() && entry.notes.isBlank()) {
            diaryEntries.deleteEntry(entry)
            writes.onDiaryEntryDeleted(entry.id)
        } else {
            writes.onDiaryEntrySaved(entry, remainingSymptoms, allergens)
        }
    }

    private suspend fun addDiarySymptom(entry: DiaryEntry, symptoms: List<DiarySymptom>, symptomId: Long, writes: Writes) {
        val symptom = DiarySymptom(entry.id, symptomId, severity = null)
        diaryEntries.insertDiarySymptom(symptom)
        writes.onDiaryEntrySaved(entry, symptoms + symptom, diaryEntries.getAllergensForEntryOnce(entry.id))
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
