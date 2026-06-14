package ee.nano.data.repository

import android.content.Context
import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.MedicationEntry
import ee.nano.notification.MedicationReminderScheduler

class MedicationUnitOfWork(
    private val dao:     DiaryDao,
    private val context: Context
) {

    suspend fun insertMedicationWithReminder(entry: MedicationEntry): MedicationEntry {
        val insertedId = dao.insertMedicationEntry(entry)
        val entryWithId = entry.copy(id = insertedId)
        if (entry.reminderEnabled) {
            val name = dao.getAllMedicationsOnce().find { it.id == entry.medicationId }?.name ?: ""
            MedicationReminderScheduler.scheduleReminder(context, entryWithId, name)
        }
        return entryWithId
    }

    suspend fun updateMedicationWithReminder(entry: MedicationEntry) {
        dao.updateMedicationEntry(entry)
        MedicationReminderScheduler.cancelReminder(context, entry.id)
        if (entry.reminderEnabled) {
            val name = dao.getAllMedicationsOnce().find { it.id == entry.medicationId }?.name ?: ""
            MedicationReminderScheduler.scheduleReminder(context, entry, name)
        }
    }

    suspend fun deleteMedicationWithReminder(entry: MedicationEntry) {
        dao.deleteMedicationEntry(entry)
        MedicationReminderScheduler.cancelReminder(context, entry.id)
    }

    suspend fun deleteMedicationByIdWithReminder(id: Long) {
        dao.deleteMedicationEntryById(id)
        MedicationReminderScheduler.cancelReminder(context, id)
    }
}
