package ee.nano.domain.repository

import ee.nano.domain.model.MedicationEntry

interface IMedicationReminderScheduler {
    fun scheduleReminder(entry: MedicationEntry, medicationName: String, personName: String? = null, isCustom: Boolean)

    fun cancelReminder(entryId: Long, targetUid: String? = null)

    fun cancelReminder(entry: MedicationEntry)

    fun cancelDeletedReminder(entryId: Long, targetUid: String? = null)

    fun cancelDeletedReminder(entry: MedicationEntry)

    fun cancelRemovedPersonReminders(targetUid: String, entryIds: Set<Long>)

    suspend fun removePersonWithReminders(targetUid: String, removeRows: suspend () -> Unit)

    fun forgetAllReminders()

    fun cancelAndScheduleNext(entry: MedicationEntry, medicationName: String, personName: String? = null, isCustom: Boolean)

    fun rescheduleAllReminders()

    suspend fun replanAllReminders(): Boolean
}
