package ee.nano.domain.usecase

import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DayRecordMerge
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.newRecordId
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.sync.RemoteCleanupFlush
import ee.nano.domain.sync.RemoteWriteRouter

class SaveDiaryEntryUseCase(
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val pendingCleanups: IPendingCleanupRepository,
    private val remoteWrites: RemoteWriteRouter,
    private val cleanupFlush: RemoteCleanupFlush,
) {

    data class EntryForm(
        val dateStr: String,
        val existingEntry: DiaryEntry?,
        val timeSlot: TimeSlot,
        val hour: Int?,
        val overallSeverity: Int,
        val notes: String,
        val symptoms: Map<Long, Int?>,
        val allergens: List<AllergenEntry>,
        val stationId: Int,
        val targetUid: String?
    )

    suspend operator fun invoke(form: EntryForm, syncedSymptomRecords: List<SymptomRecord>) {
        val resolvedForm = form.copy(symptoms = resolveSyncedSymptoms(form.symptoms, syncedSymptomRecords))
        try {
            persistEntryForm(resolvedForm, diaryEntries.getEntriesForDate(form.dateStr, form.targetUid).firstOrNull())
        } catch (e: RuntimeException) {
            if (!DayRecordConstraints.isOneEntryPerDateViolation(e)) throw e
            val local = diaryEntries.getEntriesForDate(form.dateStr, form.targetUid).firstOrNull() ?: throw e
            persistEntryForm(resolvedForm, local)
        }
    }

    private class EntryRows(
        val entry: DiaryEntry,
        val symptoms: List<DiarySymptom>,
        val allergens: List<AllergenEntry>,
        val replacedRemoteId: Long? = null
    )

    private suspend fun persistEntryForm(form: EntryForm, local: DiaryEntry?) {
        val rows = when {
            local != null && form.existingEntry?.id == local.id -> localEntryEditedBy(form, local)
            local != null -> localEntryFoldedWith(form, local)
            else -> insertNewEntry(form)
        }
        if (local != null) {
            diaryEntries.replaceEntryRows(rows.entry, rows.symptoms, rows.allergens)
        } else {
            rows.symptoms.forEach { diaryEntries.insertDiarySymptom(it) }
            rows.allergens.forEach { diaryEntries.insertAllergen(it) }
        }
        val loser = rows.replacedRemoteId
        if (loser != null) {
            pendingCleanups.insertPendingRemoteCleanup(
                PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = loser, survivorId = rows.entry.id, targetUid = form.targetUid)
            )
        }
        remoteWrites.uploadSavedDiaryEntry(rows.entry, rows.symptoms, rows.allergens, form.targetUid)
        if (loser != null) cleanupFlush.flushPendingRemoteCleanups()
    }

    private fun localEntryEditedBy(form: EntryForm, local: DiaryEntry) = EntryRows(
        entry = local.copy(
            timeSlot        = form.timeSlot,
            hour            = form.hour,
            overallSeverity = form.overallSeverity,
            notes           = form.notes,
            stationId       = form.stationId
        ),
        symptoms = form.symptoms.map { (sid, sev) -> DiarySymptom(local.id, sid, sev) },
        allergens = form.allergens.map { it.copy(diaryEntryId = local.id, id = 0) }
    )

    private suspend fun localEntryFoldedWith(form: EntryForm, local: DiaryEntry) = EntryRows(
        entry = local.copy(
            overallSeverity = maxOf(local.overallSeverity, form.overallSeverity),
            notes           = DayRecordMerge.notes(listOf(local.notes, form.notes))
        ),
        symptoms = DayRecordMerge.symptoms(
            diaryEntries.getDiarySymptomsForEntry(local.id) + form.symptoms.map { (sid, sev) -> DiarySymptom(local.id, sid, sev) },
            local.id
        ),
        allergens = DayRecordMerge.allergens(
            diaryEntries.getAllergensForEntryOnce(local.id) + form.allergens.map { it.copy(diaryEntryId = local.id) },
            local.id
        ).map { it.copy(id = 0) },
        replacedRemoteId = form.existingEntry?.id?.takeIf { it != 0L && it != local.id }
    )

    private suspend fun insertNewEntry(form: EntryForm): EntryRows {
        val newEntry = (form.existingEntry ?: DiaryEntry(id = newRecordId(), date = form.dateStr, stationId = form.stationId)).copy(
            date            = form.dateStr,
            timeSlot        = form.timeSlot,
            hour            = form.hour,
            overallSeverity = form.overallSeverity,
            notes           = form.notes,
            targetUid       = form.targetUid,
            stationId       = form.stationId
        )
        val entryId = diaryEntries.insertEntry(newEntry)
        return EntryRows(
            entry = newEntry.copy(id = entryId),
            symptoms = form.symptoms.map { (sid, sev) -> DiarySymptom(entryId, sid, sev) },
            allergens = form.allergens.map { it.copy(diaryEntryId = entryId, id = 0) }
        )
    }

    private suspend fun resolveSyncedSymptoms(
        selected: Map<Long, Int?>,
        syncedRecords: List<SymptomRecord>
    ): Map<Long, Int?> {
        if (selected.keys.none { it < 0 }) return selected
        val local = symptomCatalog.getAllSymptomsOnce()
        val resolved = LinkedHashMap<Long, Int?>()
        selected.forEach { (id, severity) ->
            val localId = if (id >= 0) id else {
                val record = syncedRecords.find { it.id == id } ?: return@forEach
                val name = record.nameEt.trim()
                local.find { it.nameEt.trim() == name && it.isCustom == record.isCustom }?.id
                    ?: local.find { it.nameEt.trim() == name }?.id
                    ?: symptomCatalog.insertSymptom(SymptomRecord(nameEt = name, icon = record.icon, isCustom = true))
            }
            resolved[localId] = DayRecordMerge.severity(resolved[localId], severity)
        }
        return resolved
    }
}
