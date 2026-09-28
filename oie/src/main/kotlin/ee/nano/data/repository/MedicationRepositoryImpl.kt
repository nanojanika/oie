package ee.nano.data.repository

import ee.nano.data.local.MedicationDao
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.repository.IMedicationRepository
import kotlinx.coroutines.flow.Flow

class MedicationRepositoryImpl(private val dao: MedicationDao) : IMedicationRepository {

    override suspend fun insertMedication(medication: MedicationRecord): Long {
        val existing = dao.getMedicationByName(medication.name, medication.targetUid)
        return existing?.id ?: dao.insertMedicationWithFreshId(medication).id
    }
    override suspend fun updateMedication(medication: MedicationRecord) = dao.updateMedication(medication)
    override suspend fun deleteMedication(medication: MedicationRecord) = dao.deleteMedication(medication)
    override fun getAllMedications(targetUid: String?): Flow<List<MedicationRecord>> = dao.getAllMedications(targetUid)
    override suspend fun getAllMedicationsOnce(targetUid: String?): List<MedicationRecord> = dao.getAllMedicationsOnce(targetUid)
    override suspend fun getAllMedicationsUnfilteredOnce(): List<MedicationRecord> = dao.getAllMedicationsUnfilteredOnce()
    override suspend fun getMedicationByName(name: String, targetUid: String?): MedicationRecord? = dao.getMedicationByName(name, targetUid)

    override suspend fun insertMedicationEntry(entry: MedicationEntry): Long {
        val existing = dao.getMedicationEntryByMatch(entry.medicationId, entry.startDate, entry.targetUid)
        return existing?.id ?: dao.insertMedicationEntryWithFreshId(entry).id
    }
    override suspend fun updateMedicationEntry(entry: MedicationEntry) = dao.updateMedicationEntry(entry)
    override suspend fun deleteMedicationEntry(entry: MedicationEntry) = dao.deleteMedicationEntry(entry)
    override suspend fun deleteMedicationEntryById(id: Long) = dao.deleteMedicationEntryById(id)
    override suspend fun getMedicationEntryByMatch(medicationId: Long, startDate: String, targetUid: String?): MedicationEntry? = dao.getMedicationEntryByMatch(medicationId, startDate, targetUid)
    override suspend fun getMedicationEntriesInRange(startDate: String, endDate: String, targetUid: String?) = dao.getMedicationEntriesInRange(startDate, endDate, targetUid)
    override suspend fun getMedicationEntriesForDate(date: String, targetUid: String?) = dao.getMedicationEntriesForDate(date, targetUid)
    override suspend fun getActiveMedicationEntries() = dao.getActiveMedicationEntries()
    override suspend fun getActiveMedicationEntriesOwn() = dao.getAllMedicationEntriesOwn().filter { it.status != MedicationStatus.COMPLETED }
    override suspend fun getActiveMedicationEntriesTarget(targetUid: String) = dao.getAllMedicationEntriesTarget(targetUid).filter { it.status != MedicationStatus.COMPLETED }
    override suspend fun getMedicationEntriesForMonthOwn(startDate: String, endDate: String) = dao.getMedicationEntriesInRange(startDate, endDate, null)
    override suspend fun getMedicationEntriesForMonthTarget(startDate: String, endDate: String, targetUid: String) = dao.getMedicationEntriesInRange(startDate, endDate, targetUid)

    override suspend fun insertMedicationTakenLog(log: MedicationTakenLog): Long = dao.insertMedicationTakenLog(log)
    override suspend fun deleteMedicationTakenLog(log: MedicationTakenLog) = dao.deleteMedicationTakenLog(log)
    override suspend fun getMedicationTakenLogsForEntry(entryId: Long) = dao.getMedicationTakenLogsForEntry(entryId)
    override suspend fun getMedicationTakenLogForDate(entryId: Long, date: String, targetUid: String?) = dao.getMedicationTakenLogForDate(entryId, date, targetUid)
    override suspend fun getMedicationTakenLogsForDate(date: String, targetUid: String?) = dao.getMedicationTakenLogsForDate(date, targetUid)
    override suspend fun getMedicationTakenLogsInRange(startDate: String, endDate: String, targetUid: String?) = dao.getMedicationTakenLogsInRange(startDate, endDate, targetUid)
    override suspend fun getMedicationTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String, targetUid: String?) = dao.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, targetUid)
}
