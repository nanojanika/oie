package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.repository.IMedicationRepository
import kotlinx.coroutines.flow.Flow

class MedicationRepositoryImpl(private val dao: DiaryDao) : IMedicationRepository {

    override suspend fun insertMedication(medication: MedicationRecord): Long = dao.insertMedication(medication)
    override suspend fun updateMedication(medication: MedicationRecord) = dao.updateMedication(medication)
    override suspend fun deleteMedication(medication: MedicationRecord) = dao.deleteMedication(medication)
    override fun getAllMedications(): Flow<List<MedicationRecord>> = dao.getAllMedications()
    override suspend fun getAllMedicationsOnce(): List<MedicationRecord> = dao.getAllMedicationsOnce()

    override suspend fun insertMedicationEntry(entry: MedicationEntry): Long = dao.insertMedicationEntry(entry)
    override suspend fun updateMedicationEntry(entry: MedicationEntry) = dao.updateMedicationEntry(entry)
    override suspend fun deleteMedicationEntry(entry: MedicationEntry) = dao.deleteMedicationEntry(entry)
    override suspend fun deleteMedicationEntryById(id: Long) = dao.deleteMedicationEntryById(id)
    override suspend fun getMedicationEntriesInRange(startDate: String, endDate: String) = dao.getMedicationEntriesInRange(startDate, endDate)
    override suspend fun getMedicationEntriesForDate(date: String) = dao.getMedicationEntriesForDate(date)
    override suspend fun getActiveMedicationEntries() = dao.getActiveMedicationEntries()
    override suspend fun getActiveMedicationEntriesOwn() = dao.getActiveMedicationEntriesOwn()
    override suspend fun getActiveMedicationEntriesTarget(targetUid: String) = dao.getActiveMedicationEntriesTarget(targetUid)
    override suspend fun getMedicationEntriesForMonthOwn(startDate: String, endDate: String) = dao.getMedicationEntriesForMonthOwn(startDate, endDate)
    override suspend fun getMedicationEntriesForMonthTarget(startDate: String, endDate: String, targetUid: String) = dao.getMedicationEntriesForMonthTarget(startDate, endDate, targetUid)

    override suspend fun insertMedicationTakenLog(log: MedicationTakenLog): Long = dao.insertMedicationTakenLog(log)
    override suspend fun deleteMedicationTakenLog(log: MedicationTakenLog) = dao.deleteMedicationTakenLog(log)
    override suspend fun getMedicationTakenLogsForEntry(entryId: Long) = dao.getMedicationTakenLogsForEntry(entryId)
    override suspend fun getMedicationTakenLogForDate(entryId: Long, date: String) = dao.getMedicationTakenLogForDate(entryId, date)
    override suspend fun getMedicationTakenLogsForDate(date: String) = dao.getMedicationTakenLogsForDate(date)
    override suspend fun getMedicationTakenLogsInRange(startDate: String, endDate: String) = dao.getMedicationTakenLogsInRange(startDate, endDate)
    override suspend fun getMedicationTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String) = dao.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate)
}
