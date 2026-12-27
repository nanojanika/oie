package ee.nano.domain.repository

import ee.nano.domain.model.SavedMedicationEntry
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.AdoptedMedicationEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import kotlinx.coroutines.flow.Flow

interface IMedicationCatalog {
    suspend fun insertMedicationWithFreshId(medication: MedicationRecord): MedicationRecord

    suspend fun adoptMedicationRecord(record: MedicationRecord, targetUid: String?): Long

    suspend fun resolveMedicationRecordId(record: MedicationRecord, targetUid: String?): Long?
    suspend fun updateMedication(medication: MedicationRecord)
    suspend fun deleteMedication(medication: MedicationRecord)

    fun getAllMedications(targetUid: String?): Flow<List<MedicationRecord>>
    suspend fun getAllMedicationsOnce(targetUid: String?): List<MedicationRecord>
    suspend fun getAllMedicationsUnfilteredOnce(): List<MedicationRecord>
    suspend fun getMedicationByName(name: String, targetUid: String?): MedicationRecord?
    suspend fun getMedicationRecord(id: Long): MedicationRecord?
}

interface IMedicationCourses {
    suspend fun insertMedicationEntryWithFreshId(entry: MedicationEntry): MedicationEntry
    suspend fun insertCourseWithTakenLogs(entry: MedicationEntry, takenLogs: List<MedicationTakenLog>): MedicationEntry

    suspend fun saveMedicationEntryByMatch(entry: MedicationEntry): SavedMedicationEntry

    suspend fun adoptMedicationEntry(remote: MedicationEntry, record: MedicationRecord?, targetUid: String?): AdoptedMedicationEntry?
    suspend fun updateMedicationEntry(entry: MedicationEntry)
    suspend fun updateMedicationStatus(id: Long, status: MedicationStatus)
    suspend fun deleteMedicationEntry(entry: MedicationEntry)
    suspend fun deleteMedicationEntryById(id: Long)
    suspend fun getMedicationEntry(id: Long): MedicationEntry?

    suspend fun getMedicationEntryByRemoteId(remoteId: Long): MedicationEntry?
    suspend fun getMedicationEntryByRemoteIdAndTarget(remoteId: Long, targetUid: String?): MedicationEntry?

    suspend fun getMedicationEntryByFlexibleId(id: Long, targetUid: String?): MedicationEntry?
    suspend fun getMedicationEntryByMatch(medicationId: Long, startDate: String, targetUid: String?): MedicationEntry?
    suspend fun getMedicationEntriesInRange(startDate: String, endDate: String, targetUid: String?): List<MedicationEntry>
    suspend fun getMedicationEntriesForDate(date: String, targetUid: String?): List<MedicationEntry>

    suspend fun getActiveMedicationEntries(today: String): List<MedicationEntry>

    suspend fun getUncompletedMedicationEntries(): List<MedicationEntry>
    suspend fun getAllMedicationEntriesOwn(): List<MedicationEntry>
    suspend fun getAllMedicationEntriesTarget(targetUid: String): List<MedicationEntry>

    fun observeMedicationEntries(targetUid: String?): Flow<List<MedicationEntry>>

    suspend fun getActiveMedicationEntriesOwn(today: String): List<MedicationEntry>

    suspend fun getActiveMedicationEntriesTarget(targetUid: String, today: String): List<MedicationEntry>
    suspend fun getMedicationEntriesForMonthOwn(startDate: String, endDate: String): List<MedicationEntry>
    suspend fun getMedicationEntriesForMonthTarget(startDate: String, endDate: String, targetUid: String): List<MedicationEntry>
}

interface IMedicationTakenLogs {
    suspend fun insertMedicationTakenLog(log: MedicationTakenLog): Long
    suspend fun deleteMedicationTakenLog(log: MedicationTakenLog)
    suspend fun getMedicationTakenLogForDate(entryId: Long, date: String, targetUid: String?): MedicationTakenLog?
    suspend fun getMedicationTakenLogsForDate(date: String, targetUid: String?): List<MedicationTakenLog>
    suspend fun getMedicationTakenLogsInRange(startDate: String, endDate: String, targetUid: String?): List<MedicationTakenLog>
    suspend fun getMedicationTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String, targetUid: String?): List<MedicationTakenLog>

    suspend fun deleteMedicationTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String, targetUid: String?): List<MedicationTakenLog>
}

interface IMedicationRepository : IMedicationCatalog, IMedicationCourses, IMedicationTakenLogs
