package ee.nano.notification

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.util.AppLog

internal class IosMedicationReminderScheduler : IMedicationReminderScheduler {
    override fun scheduleReminder(entry: MedicationEntry, medicationName: String, personName: String?, isCustom: Boolean) =
        log("schedule ${entry.id}")

    override fun cancelReminder(entryId: Long, targetUid: String?) = log("cancel $entryId")
    override fun cancelReminder(entry: MedicationEntry) = log("cancel ${entry.id}")
    override fun cancelDeletedReminder(entryId: Long, targetUid: String?) = log("cancel deleted $entryId")
    override fun cancelDeletedReminder(entry: MedicationEntry) = log("cancel deleted ${entry.id}")
    override fun cancelRemovedPersonReminders(targetUid: String, entryIds: Set<Long>) = log("cancel person ${entryIds.size}")
    override suspend fun removePersonWithReminders(targetUid: String, removeRows: suspend () -> Unit) = removeRows()
    override fun forgetAllReminders() = log("forget all")
    override fun cancelAndScheduleNext(entry: MedicationEntry, medicationName: String, personName: String?, isCustom: Boolean) =
        log("next ${entry.id}")

    override fun rescheduleAllReminders() = log("reschedule all")
    override suspend fun replanAllReminders(): Boolean = true

    private fun log(what: String) = AppLog.d(TAG) { "not scheduled yet: $what" }

    private companion object {
        const val TAG = "ReminderScheduler"
    }
}
