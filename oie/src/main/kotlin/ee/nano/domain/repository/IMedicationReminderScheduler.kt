package ee.nano.domain.repository

import ee.nano.domain.model.MedicationEntry

interface IMedicationReminderScheduler {
    fun scheduleReminder(entry: MedicationEntry, medicationName: String, personName: String? = null, isCustom: Boolean)

    fun cancelReminder(entryId: Long, targetUid: String? = null)

    fun cancelReminder(entry: MedicationEntry)

    fun cancelAndScheduleNext(entry: MedicationEntry, medicationName: String, personName: String? = null, isCustom: Boolean)

    fun rescheduleAllReminders()

    suspend fun replanAllReminders(): Boolean
}
