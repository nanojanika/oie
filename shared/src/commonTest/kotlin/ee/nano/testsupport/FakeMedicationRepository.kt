package ee.nano.testsupport

import androidx.sqlite.SQLiteException
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.SavedMedicationEntry
import ee.nano.domain.model.AdoptedMedicationEntry
import ee.nano.data.local.adoptedRemoteId
import ee.nano.domain.model.standInForRemoteCourse
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.newRecordId
import ee.nano.domain.repository.IMedicationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

internal class FakeMedicationRepository(
    records: List<MedicationRecord> = emptyList(),
    entries: List<MedicationEntry> = emptyList(),
    takenLogs: List<MedicationTakenLog> = emptyList(),
) : IMedicationRepository {

    private val recordFlow = MutableStateFlow<Map<Long, MedicationRecord>>(emptyMap())
    private var inTransaction = false

    private var recordRows: Map<Long, MedicationRecord> = emptyMap()
        set(value) {
            field = value
            if (!inTransaction) recordFlow.value = value
        }
    private val entryRows = SortedKeyMap<Long, MedicationEntry>()
    private val entryWrites = MutableStateFlow(0L)
    private val logRows = SortedKeyMap<Long, MedicationTakenLog>()
    private var lastRecordId = 0L
    private var lastEntryId = 0L
    private var lastLogId = 0L

    var nextCourseInsertFailure: Exception? = null

    init {
        records.forEach { check(insertMedication(it) != SKIPPED) { "seed record ${it.id} is skipped" } }
        entries.forEach { check(insertMedicationEntry(it) != SKIPPED) { "seed course ${it.id} is skipped" } }
        takenLogs.forEach { check(insertTakenLogRow(it) != SKIPPED) { "seed taken log ${it.id} is skipped" } }
    }

    val records: List<MedicationRecord> get() = recordRows.values.sortedBy { it.id }

    val entries: List<MedicationEntry> get() = entryRows.values.toList()

    val takenLogs: List<MedicationTakenLog> get() = logRows.values.toList()

    private fun insertMedication(medication: MedicationRecord): Long {
        val id = if (medication.id == 0L) lastRecordId + 1 else medication.id
        if (id in recordRows) return SKIPPED
        recordRows += id to medication.copy(id = id)
        lastRecordId = maxOf(lastRecordId, id)
        return id
    }

    override suspend fun insertMedicationWithFreshId(medication: MedicationRecord): MedicationRecord {
        var candidate = medication
        repeat(FRESH_ID_ATTEMPTS) {
            val id = insertMedication(candidate)
            if (id != SKIPPED) return candidate.copy(id = id)
            candidate = candidate.copy(id = newRecordId())
        }
        error("no free medication record id after $FRESH_ID_ATTEMPTS attempts")
    }

    override suspend fun adoptMedicationRecord(record: MedicationRecord, targetUid: String?): Long =
        resolveMedicationRecordId(record, targetUid)
            ?: insertMedicationWithFreshId(record.copy(targetUid = if (record.isCustom) targetUid else null)).id

    override suspend fun resolveMedicationRecordId(record: MedicationRecord, targetUid: String?): Long? {
        val recordTarget = if (record.isCustom) targetUid else null
        recordRows[record.id]
            ?.takeIf { !it.isCustom || it.targetUid == recordTarget }
            ?.let { return it.id }
        return record.name.takeIf { it.isNotBlank() }?.let { getMedicationByName(it, recordTarget)?.id }
    }

    override suspend fun updateMedication(medication: MedicationRecord) {
        if (medication.id in recordRows) recordRows += medication.id to medication
    }

    override suspend fun deleteMedication(medication: MedicationRecord) {
        if (medication.id !in recordRows) return
        recordRows -= medication.id
        entryRows.values.filter { it.medicationId == medication.id }.forEach { deleteMedicationEntryById(it.id) }
    }

    override fun getAllMedications(targetUid: String?): Flow<List<MedicationRecord>> =
        recordFlow.map { visibleTo(it, targetUid) }

    override suspend fun getAllMedicationsOnce(targetUid: String?): List<MedicationRecord> =
        visibleTo(recordRows, targetUid)

    override suspend fun getAllMedicationsUnfilteredOnce(): List<MedicationRecord> = records

    override suspend fun getMedicationByName(name: String, targetUid: String?): MedicationRecord? =
        records.firstOrNull { it.name == name && it.targetUid == targetUid }

    override suspend fun getMedicationRecord(id: Long): MedicationRecord? = recordRows[id]

    private fun insertMedicationEntry(entry: MedicationEntry): Long {
        val id = if (entry.id == 0L) lastEntryId + 1 else entry.id
        if (id in entryRows) return SKIPPED
        if (entry.medicationId !in recordRows) throw SQLiteException(FOREIGN_KEY_FAILED)
        entryRows[id] = entry.copy(id = id)
        lastEntryId = maxOf(lastEntryId, id)
        entryWrites.value++
        return id
    }

    override suspend fun saveMedicationEntryByMatch(entry: MedicationEntry): SavedMedicationEntry {
        val existing = getMedicationEntryByMatch(entry.medicationId, entry.startDate, entry.targetUid)
        if (existing != null) {
            val updated = entry.copy(id = existing.id, remoteId = existing.remoteId, authorUid = existing.authorUid)
            updateMedicationEntry(updated)
            return SavedMedicationEntry(updated, existing)
        }
        val fresh = if (entry.id == 0L) entry.copy(id = newRecordId()) else entry
        return SavedMedicationEntry(insertMedicationEntryWithFreshId(fresh), replaced = null)
    }

    override suspend fun insertCourseWithTakenLogs(entry: MedicationEntry, takenLogs: List<MedicationTakenLog>): MedicationEntry {
        val stored = insertMedicationEntryWithFreshId(entry)
        takenLogs.forEach { insertMedicationTakenLog(it.copy(medicationEntryId = stored.id)) }
        return stored
    }

    override suspend fun insertMedicationEntryWithFreshId(entry: MedicationEntry): MedicationEntry {
        var candidate = entry
        repeat(FRESH_ID_ATTEMPTS) {
            val id = insertMedicationEntry(candidate)
            if (id != SKIPPED) return candidate.copy(id = id)
            candidate = candidate.copy(id = newRecordId())
        }
        error("no free medication entry id after $FRESH_ID_ATTEMPTS attempts")
    }

    override suspend fun adoptMedicationEntry(remote: MedicationEntry, record: MedicationRecord?, targetUid: String?): AdoptedMedicationEntry? {
        val recordsBefore = recordRows
        val entriesBefore = entryRows.toMap()
        val lastIdsBefore = lastRecordId to lastEntryId
        inTransaction = true
        try {
            val adopted = adoptInTransaction(remote, record, targetUid)
            inTransaction = false
            recordFlow.value = recordRows
            return adopted
        } catch (e: Throwable) {
            recordRows = recordsBefore
            entryRows.clear()
            entryRows.putAll(entriesBefore)
            entryWrites.value++
            lastRecordId = lastIdsBefore.first
            lastEntryId = lastIdsBefore.second
            inTransaction = false
            throw e
        }
    }

    private suspend fun adoptInTransaction(remote: MedicationEntry, record: MedicationRecord?, targetUid: String?): AdoptedMedicationEntry? {
        val medicationId = record?.let { adoptMedicationRecord(it, targetUid) }
            ?: getMedicationRecord(remote.medicationId)?.id
            ?: return null
        val remoteId = remote.remoteId ?: remote.id
        val byRemoteId = getMedicationEntryByRemoteIdAndTarget(remoteId, targetUid)
            ?: getMedicationEntryByFlexibleId(remoteId, targetUid)?.takeIf { row ->
                row.createdAt == remote.createdAt || (row.medicationId == medicationId && row.startDate == remote.startDate)
            }
        val existing = byRemoteId
            ?: entriesByMatch(medicationId, remote.startDate, targetUid).standInForRemoteCourse(remoteId, remote.createdAt)
        val toSave = remote.copy(
            id = existing?.id ?: 0L,
            medicationId = medicationId,
            remoteId = adoptedRemoteId(remoteId, existing, byRemoteId),
            targetUid = targetUid,
        )
        return when {
            existing == null -> {
                nextCourseInsertFailure?.let {
                    nextCourseInsertFailure = null
                    throw it
                }
                AdoptedMedicationEntry(insertMedicationEntryWithFreshId(toSave), inserted = true)
            }
            existing.syncState == SyncState.PENDING && existing.updatedAt > remote.updatedAt -> AdoptedMedicationEntry(existing, inserted = false)
            existing != toSave -> {
                updateMedicationEntry(toSave)
                AdoptedMedicationEntry(toSave, inserted = false)
            }
            else -> AdoptedMedicationEntry(existing, inserted = false)
        }
    }

    override suspend fun updateMedicationEntry(entry: MedicationEntry) {
        if (entry.id in entryRows) entryRows[entry.id] = entry
        entryWrites.value++
    }

    override suspend fun updateMedicationStatus(id: Long, status: MedicationStatus) {
        entryRows[id]?.let { entryRows[id] = it.copy(status = status) }
        entryWrites.value++
    }

    override suspend fun deleteMedicationEntry(entry: MedicationEntry) = deleteMedicationEntryById(entry.id)

    override suspend fun deleteMedicationEntryById(id: Long) {
        if (entryRows.remove(id) == null) return
        logRows.values.removeAll { it.medicationEntryId == id }
        entryWrites.value++
    }

    override suspend fun getMedicationEntry(id: Long): MedicationEntry? = entryRows[id]

    override suspend fun getMedicationEntryByRemoteId(remoteId: Long): MedicationEntry? =
        entryRows.values.firstOrNull { it.remoteId == remoteId }

    override suspend fun getMedicationEntryByRemoteIdAndTarget(remoteId: Long, targetUid: String?): MedicationEntry? =
        entryRows.values.firstOrNull { it.remoteId == remoteId && it.targetUid == targetUid }

    override suspend fun getMedicationEntryByFlexibleId(id: Long, targetUid: String?): MedicationEntry? =
        entryRows.values.firstOrNull { (it.id == id || it.remoteId == id) && it.targetUid == targetUid }

    override suspend fun getMedicationEntryByMatch(medicationId: Long, startDate: String, targetUid: String?): MedicationEntry? =
        entriesByMatch(medicationId, startDate, targetUid).firstOrNull()

    private fun entriesByMatch(medicationId: Long, startDate: String, targetUid: String?): List<MedicationEntry> =
        entryRows.values.filter { it.medicationId == medicationId && it.startDate == startDate && it.targetUid == targetUid }

    override suspend fun getMedicationEntriesInRange(startDate: String, endDate: String, targetUid: String?): List<MedicationEntry> =
        overlapping(startDate, endDate, targetUid).sortedBy { it.startDate }

    override suspend fun getMedicationEntriesForDate(date: String, targetUid: String?): List<MedicationEntry> =
        overlapping(date, date, targetUid)

    override suspend fun getActiveMedicationEntries(today: String): List<MedicationEntry> =
        entryRows.values.filter { it.isActiveRow(today) }.sortedBy { it.startDate }

    override suspend fun getUncompletedMedicationEntries(): List<MedicationEntry> =
        entryRows.values.filter { it.status != MedicationStatus.COMPLETED }.sortedBy { it.startDate }

    override suspend fun getAllMedicationEntriesOwn(): List<MedicationEntry> = coursesOf(null)

    override suspend fun getAllMedicationEntriesTarget(targetUid: String): List<MedicationEntry> = coursesOf(targetUid)

    override fun observeMedicationEntries(targetUid: String?): Flow<List<MedicationEntry>> =
        entryWrites.map { coursesOf(targetUid) }

    override suspend fun getActiveMedicationEntriesOwn(today: String): List<MedicationEntry> =
        coursesOf(null).filter { it.isActiveRow(today) }

    override suspend fun getActiveMedicationEntriesTarget(targetUid: String, today: String): List<MedicationEntry> =
        coursesOf(targetUid).filter { it.isActiveRow(today) }

    private fun MedicationEntry.isActiveRow(today: String) =
        status != MedicationStatus.COMPLETED && (endDate == null || endDate >= today)

    override suspend fun getMedicationEntriesForMonthOwn(startDate: String, endDate: String): List<MedicationEntry> =
        overlapping(startDate, endDate, null)

    override suspend fun getMedicationEntriesForMonthTarget(startDate: String, endDate: String, targetUid: String): List<MedicationEntry> =
        overlapping(startDate, endDate, targetUid)

    override suspend fun insertMedicationTakenLog(log: MedicationTakenLog): Long = insertTakenLogRow(log)

    private fun insertTakenLogRow(log: MedicationTakenLog): Long {
        val id = if (log.id == 0L) lastLogId + 1 else log.id
        if (id in logRows) return SKIPPED
        if (logRows.values.any { it.medicationEntryId == log.medicationEntryId && it.date == log.date }) return SKIPPED
        if (log.medicationEntryId !in entryRows) throw SQLiteException(FOREIGN_KEY_FAILED)
        logRows[id] = log.copy(id = id)
        lastLogId = maxOf(lastLogId, id)
        return id
    }

    override suspend fun deleteMedicationTakenLog(log: MedicationTakenLog) {
        logRows.remove(log.id)
    }

    override suspend fun getMedicationTakenLogForDate(entryId: Long, date: String, targetUid: String?): MedicationTakenLog? =
        logsOf(targetUid).firstOrNull { it.medicationEntryId == entryId && it.date == date }

    override suspend fun getMedicationTakenLogsForDate(date: String, targetUid: String?): List<MedicationTakenLog> =
        logsOf(targetUid).filter { it.date == date }

    override suspend fun getMedicationTakenLogsInRange(startDate: String, endDate: String, targetUid: String?): List<MedicationTakenLog> =
        logsOf(targetUid).filter { it.date in startDate..endDate }

    override suspend fun getMedicationTakenLogsForEntryInRange(
        entryId: Long,
        startDate: String,
        endDate: String,
        targetUid: String?,
    ): List<MedicationTakenLog> =
        logsOf(targetUid).filter { it.medicationEntryId == entryId && it.date in startDate..endDate }.sortedBy { it.date }

    override suspend fun deleteMedicationTakenLogsForEntryInRange(
        entryId: Long,
        startDate: String,
        endDate: String,
        targetUid: String?,
    ): List<MedicationTakenLog> =
        getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, targetUid).onEach { logRows.remove(it.id) }

    private fun overlapping(start: String, end: String, targetUid: String?): List<MedicationEntry> =
        entryRows.values.filter { it.targetUid == targetUid && it.startDate <= end && (it.endDate == null || it.endDate >= start) }

    private fun coursesOf(targetUid: String?): List<MedicationEntry> =
        entryRows.values.filter { it.targetUid == targetUid }.sortedBy { it.startDate }

    private fun logsOf(targetUid: String?): List<MedicationTakenLog> =
        logRows.values.filter { log -> entryRows[log.medicationEntryId]?.let { it.targetUid == targetUid } == true }

    private companion object {
        const val SKIPPED = -1L
        const val FOREIGN_KEY_FAILED = "FOREIGN KEY constraint failed"

        const val FRESH_ID_ATTEMPTS = 5

        fun visibleTo(rows: Map<Long, MedicationRecord>, targetUid: String?): List<MedicationRecord> = rows.values
            .filter { !it.isCustom || it.targetUid == targetUid }
            .sortedWith(
                compareBy<MedicationRecord> { it.isCustom }
                    .thenComparator { a, b -> compareCodePoints(a.name, b.name) }
                    .thenBy { it.id },
            )
    }
}
