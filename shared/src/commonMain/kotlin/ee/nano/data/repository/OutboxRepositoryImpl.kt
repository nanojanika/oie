package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OutboxRow
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.SyncState.PENDING
import ee.nano.domain.model.SyncState.SYNCED
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.sync.SyncedCollection
import kotlinx.coroutines.flow.Flow

class OutboxRepositoryImpl(private val dao: DiaryDao) : IOutboxRepository {

    override suspend fun getPendingRows(): List<OutboxRow> = buildList {
        dao.getPendingMedicationRecords().mapTo(this) { OutboxRow.Record(it) }
        dao.getPendingMedicationEntries().mapTo(this) { OutboxRow.Course(it) }
        val coursesOfPendingLogs = dao.getCoursesWithPendingTakenLogs().associateBy { it.id }
        dao.getPendingMedicationTakenLogs().forEach { log ->
            coursesOfPendingLogs[log.medicationEntryId]?.let { course -> add(OutboxRow.Taken(log, course)) }
        }
        dao.getPendingDiaryEntries().mapTo(this) { OutboxRow.Diary(it) }
        dao.getPendingQuickMarks().mapTo(this) { OutboxRow.Quick(it) }
        dao.getPendingSymptomMarks().mapTo(this) { OutboxRow.Symptom(it) }
    }

    override fun observePendingCount(): Flow<Int> = dao.observePendingOutboxCount()

    override suspend fun markSynced(row: OutboxRow): Boolean = when (row) {
        is OutboxRow.Record -> dao.markMedicationRecordSynced(row.id, row.updatedAt)
        is OutboxRow.Course -> dao.markMedicationEntrySynced(row.id, row.updatedAt)
        is OutboxRow.Taken -> dao.markMedicationTakenLogSynced(row.id, row.updatedAt)
        is OutboxRow.Diary -> dao.markDiaryEntrySynced(row.id, row.updatedAt)
        is OutboxRow.Quick -> dao.markQuickMarkSynced(row.id, row.updatedAt)
        is OutboxRow.Symptom -> dao.markSymptomMarkSynced(row.id, row.updatedAt)
    } > 0

    override suspend fun adoptServerCopy(row: OutboxRow, copy: ServerCopy): Boolean = when {
        row is OutboxRow.Quick && copy is ServerCopy.Quick -> dao.adoptServerQuickMark(row.id, row.updatedAt, copy.mark)
        row is OutboxRow.Symptom && copy is ServerCopy.Symptom -> dao.adoptServerSymptomMark(row.id, row.updatedAt, copy.mark)
        row is OutboxRow.Diary && copy is ServerCopy.Diary -> dao.adoptServerDiaryEntry(row.id, row.updatedAt, copy.details)
        row is OutboxRow.Record && copy is ServerCopy.Record -> dao.adoptServerMedicationRecord(row.id, row.updatedAt, copy.record)
        row is OutboxRow.Course && copy is ServerCopy.Course -> dao.adoptServerMedicationEntry(row.id, row.updatedAt, copy.entry)
        row is OutboxRow.Taken && copy is ServerCopy.Taken ->
            dao.adoptServerMedicationTakenLog(row.id, row.updatedAt, copy.log.takenAt, copy.log.takenByUid, copy.log.updatedAt) > 0
        else -> markSynced(row)
    }

    override suspend fun isUnchanged(row: OutboxRow): Boolean {
        val stored: Pair<SyncState, Long>? = when (row) {
            is OutboxRow.Record -> dao.getMedicationRecord(row.id)?.let { it.syncState to it.updatedAt }
            is OutboxRow.Course -> dao.getMedicationEntry(row.id)?.let { it.syncState to it.updatedAt }
            is OutboxRow.Taken -> dao.getMedicationTakenLogById(row.id)?.let { it.syncState to it.updatedAt }
            is OutboxRow.Diary -> dao.getEntryById(row.id)?.let { it.syncState to it.updatedAt }
            is OutboxRow.Quick -> dao.getQuickMarkById(row.id)?.let { it.syncState to it.updatedAt }
            is OutboxRow.Symptom -> dao.getSymptomMarkById(row.id)?.let { it.syncState to it.updatedAt }
        }
        return stored == (PENDING to row.updatedAt)
    }

    override suspend fun confirmSent(sent: SentRecord): Boolean = when (sent) {
        is SentRecord.Record -> dao.getMedicationRecord(sent.record.id)?.takeIf { it.content() == sent.record.content() }?.let { markSynced(OutboxRow.Record(it)) }
        is SentRecord.Course -> dao.getMedicationEntry(sent.entry.id)?.takeIf { it.content() == sent.entry.content() }
            ?.let { dao.confirmMedicationEntrySent(it.id, it.updatedAt, sent.entry.updatedAt) > 0 }
        is SentRecord.Quick -> dao.getQuickMarkById(sent.mark.id)?.takeIf { it.content() == sent.mark.content() }?.let { markSynced(OutboxRow.Quick(it)) }
        is SentRecord.Symptom -> dao.getSymptomMarkById(sent.mark.id)?.takeIf { it.content() == sent.mark.content() }?.let { markSynced(OutboxRow.Symptom(it)) }
        is SentRecord.Diary -> confirmDiaryEntry(sent)
        is SentRecord.TakenFact ->
            dao.getPendingTakenLogsOfFact(sent.canonicalEntryId, sent.date).count { dao.markMedicationTakenLogSynced(it.id, it.updatedAt) > 0 } > 0
    } ?: false

    override suspend fun requeueSyncedRows(targetUid: String?) = dao.requeueSyncedRows(targetUid)

    override suspend fun requeueSyncedRecords(targetUid: String?, collection: SyncedCollection, docIds: Set<Long>): Set<Long> =
        if (docIds.isEmpty()) emptySet() else dao.requeueSyncedRecords(targetUid, collection, docIds)

    override suspend fun rowTargets(): Set<String> = dao.getRowTargets().toSet()

    private suspend fun confirmDiaryEntry(sent: SentRecord.Diary): Boolean {
        val stored = dao.getEntryWithRows(sent.entry.id)?.takeIf { it.entry.content() == sent.entry.content() } ?: return false
        if (symptomContent(stored.symptoms) != symptomContent(sent.symptoms)) return false
        if (allergenContent(stored.allergens) != allergenContent(sent.allergens)) return false
        return markSynced(OutboxRow.Diary(stored.entry))
    }

    private fun DiaryEntry.content() = copy(syncState = SYNCED, updatedAt = 0)
    private fun QuickMark.content() = copy(syncState = SYNCED, updatedAt = 0)
    private fun SymptomMark.content() = copy(syncState = SYNCED, updatedAt = 0)
    private fun MedicationRecord.content() = copy(syncState = SYNCED, updatedAt = 0)
    private fun MedicationEntry.content() = copy(syncState = SYNCED, updatedAt = 0)
    private fun symptomContent(rows: List<DiarySymptom>) = rows.map { it.symptomId to it.severity }.sortedBy { it.first }
    private fun allergenContent(rows: List<AllergenEntry>) =
        rows.map { Triple(it.name, it.category, it.severity) }.sortedWith(compareBy({ it.first }, { it.second }, { it.third }))
}
