package ee.nano.data.repository

import android.content.Context
import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.MedicationEntry
import ee.nano.notification.MedicationReminderScheduler

class MedicationUnitOfWork(
    private val dao: DiaryDao,
    private val context: Context
) {

    suspend fun insertMedicationWithReminder(entry: MedicationEntry): MedicationEntry {
        val insertedId = dao.insertMedicationEntry(entry)
        val entryWithId = entry.copy(id = insertedId)
        entryWithId.scheduleReminderIfEnabled()
        return entryWithId
    }

    suspend fun updateMedicationWithReminder(entry: MedicationEntry) {
        dao.updateMedicationEntry(entry)
        entry.cancelReminder()
        entry.scheduleReminderIfEnabled()
    }

    suspend fun deleteMedicationWithReminder(entry: MedicationEntry) {
        dao.deleteMedicationEntry(entry)
        entry.cancelReminder()
    }

    suspend fun deleteMedicationByIdWithReminder(id: Long) {
        dao.deleteMedicationEntryById(id)
        MedicationReminderScheduler.cancelReminder(context, id)
    }

    private suspend fun MedicationEntry.scheduleReminderIfEnabled() {
        if (!reminderEnabled) return
        MedicationReminderScheduler.scheduleReminder(context, this, medicationName())
    }

    private fun MedicationEntry.cancelReminder() =
        MedicationReminderScheduler.cancelReminder(context, id)

    private suspend fun MedicationEntry.medicationName(): String =
        dao.getAllMedicationsOnce().find { it.id == medicationId }?.name.orEmpty()
}
