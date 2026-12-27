package ee.nano.data.repository

import ee.nano.data.local.MedicationDao
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.AdoptedMedicationEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.SavedMedicationEntry
import ee.nano.domain.model.SyncState.PENDING
import ee.nano.domain.model.editStampAfter
import ee.nano.domain.repository.IMedicationRepository
import kotlinx.coroutines.flow.Flow

class MedicationRepositoryImpl(
    private val dao: MedicationDao,
    private val stamp: RowStamp = RowStamp.System
) : IMedicationRepository {
    private fun MedicationRecord.pending() = copy(syncState = PENDING, updatedAt = editStampAfter(stamp.next(), updatedAt))
    private fun MedicationEntry.pending() = copy(syncState = PENDING, updatedAt = editStampAfter(stamp.next(), updatedAt))
    private fun MedicationTakenLog.pending() = copy(syncState = PENDING, updatedAt = stamp.next())

    override suspend fun insertMedicationWithFreshId(medication: MedicationRecord): MedicationRecord = dao.insertMedicationWithFreshId(medication.pending())
    override suspend fun adoptMedicationRecord(record: MedicationRecord, targetUid: String?): Long = dao.adoptMedicationRecord(record, targetUid)
    override suspend fun resolveMedicationRecordId(record: MedicationRecord, targetUid: String?): Long? = dao.resolveMedicationRecordId(record, targetUid)
    override suspend fun updateMedication(medication: MedicationRecord) = dao.updateMedication(medication.pending())
    override suspend fun deleteMedication(medication: MedicationRecord) = dao.deleteMedication(medication)
    override fun getAllMedications(targetUid: String?): Flow<List<MedicationRecord>> = dao.getAllMedications(targetUid)
    override suspend fun getAllMedicationsOnce(targetUid: String?): List<MedicationRecord> = dao.getAllMedicationsOnce(targetUid)
    override suspend fun getAllMedicationsUnfilteredOnce(): List<MedicationRecord> = dao.getAllMedicationsUnfilteredOnce()
    override suspend fun getMedicationByName(name: String, targetUid: String?): MedicationRecord? = dao.getMedicationByName(name, targetUid)
    override suspend fun getMedicationRecord(id: Long): MedicationRecord? = dao.getMedicationRecord(id)

    override suspend fun insertMedicationEntryWithFreshId(entry: MedicationEntry): MedicationEntry = dao.insertMedicationEntryWithFreshId(entry.pending())
    override suspend fun insertCourseWithTakenLogs(entry: MedicationEntry, takenLogs: List<MedicationTakenLog>): MedicationEntry =
        dao.insertCourseWithTakenLogs(entry.pending(), takenLogs.map { it.pending() })
    override suspend fun saveMedicationEntryByMatch(entry: MedicationEntry): SavedMedicationEntry = dao.saveMedicationEntryByMatch(entry.pending())
    override suspend fun adoptMedicationEntry(remote: MedicationEntry, record: MedicationRecord?, targetUid: String?): AdoptedMedicationEntry? = dao.adoptMedicationEntry(remote, record, targetUid)
    override suspend fun updateMedicationEntry(entry: MedicationEntry) = dao.updateMedicationEntry(entry.pending())
    override suspend fun updateMedicationStatus(id: Long, status: MedicationStatus) = dao.updateMedicationStatus(id, status)
    override suspend fun deleteMedicationEntry(entry: MedicationEntry) = dao.deleteMedicationEntry(entry)
    override suspend fun deleteMedicationEntryById(id: Long) = dao.deleteMedicationEntryById(id)
    override suspend fun getMedicationEntry(id: Long): MedicationEntry? = dao.getMedicationEntry(id)
    override suspend fun getMedicationEntryByRemoteId(remoteId: Long): MedicationEntry? = dao.getMedicationEntryByRemoteId(remoteId)
    override suspend fun getMedicationEntryByRemoteIdAndTarget(remoteId: Long, targetUid: String?): MedicationEntry? = dao.getMedicationEntryByRemoteIdAndTarget(remoteId, targetUid)
    override suspend fun getMedicationEntryByFlexibleId(id: Long, targetUid: String?): MedicationEntry? = dao.getMedicationEntryByFlexibleId(id, targetUid)
    override suspend fun getMedicationEntryByMatch(medicationId: Long, startDate: String, targetUid: String?): MedicationEntry? = dao.getMedicationEntryByMatch(medicationId, startDate, targetUid)
    override suspend fun getMedicationEntriesInRange(startDate: String, endDate: String, targetUid: String?) = dao.getMedicationEntriesInRange(startDate, endDate, targetUid)
    override suspend fun getMedicationEntriesForDate(date: String, targetUid: String?) = dao.getMedicationEntriesForDate(date, targetUid)
    override suspend fun getActiveMedicationEntries(today: String) = dao.getActiveMedicationEntries(today)
    override suspend fun getUncompletedMedicationEntries() = dao.getUncompletedMedicationEntries()
    override suspend fun getAllMedicationEntriesOwn() = dao.getAllMedicationEntriesOwn()
    override suspend fun getAllMedicationEntriesTarget(targetUid: String) = dao.getAllMedicationEntriesTarget(targetUid)
    override fun observeMedicationEntries(targetUid: String?): Flow<List<MedicationEntry>> = dao.observeMedicationEntries(targetUid)
    override suspend fun getActiveMedicationEntriesOwn(today: String) = dao.getActiveMedicationEntriesOwn(today)
    override suspend fun getActiveMedicationEntriesTarget(targetUid: String, today: String) = dao.getActiveMedicationEntriesTarget(targetUid, today)
    override suspend fun getMedicationEntriesForMonthOwn(startDate: String, endDate: String) = dao.getMedicationEntriesForMonthOwn(startDate, endDate)
    override suspend fun getMedicationEntriesForMonthTarget(startDate: String, endDate: String, targetUid: String) = dao.getMedicationEntriesForMonthTarget(startDate, endDate, targetUid)

    override suspend fun insertMedicationTakenLog(log: MedicationTakenLog): Long = dao.insertMedicationTakenLog(log.pending())
    override suspend fun deleteMedicationTakenLog(log: MedicationTakenLog) = dao.deleteMedicationTakenLog(log)
    override suspend fun getMedicationTakenLogForDate(entryId: Long, date: String, targetUid: String?) = dao.getMedicationTakenLogForDate(entryId, date, targetUid)
    override suspend fun getMedicationTakenLogsForDate(date: String, targetUid: String?) = dao.getMedicationTakenLogsForDate(date, targetUid)
    override suspend fun getMedicationTakenLogsInRange(startDate: String, endDate: String, targetUid: String?) = dao.getMedicationTakenLogsInRange(startDate, endDate, targetUid)
    override suspend fun getMedicationTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String, targetUid: String?) = dao.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, targetUid)
    override suspend fun deleteMedicationTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String, targetUid: String?) =
        dao.deleteMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, targetUid)
}
