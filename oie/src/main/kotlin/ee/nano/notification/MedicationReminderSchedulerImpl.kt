package ee.nano.notification

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.repository.IMedicationReminderScheduler

import android.content.Context

class MedicationReminderSchedulerImpl(context: Context) : IMedicationReminderScheduler {

    private val appContext = context.applicationContext

    override fun scheduleReminder(entry: MedicationEntry, medicationName: String, personName: String?, isCustom: Boolean) =
        MedicationReminderScheduler.scheduleReminder(appContext, entry, medicationName, personName, isCustom)

    override fun cancelReminder(entryId: Long, targetUid: String?) =
        MedicationReminderScheduler.cancelReminder(appContext, entryId, targetUid)

    override fun cancelReminder(entry: MedicationEntry) =
        MedicationReminderScheduler.cancelReminder(appContext, entry)

    override fun cancelAndScheduleNext(entry: MedicationEntry, medicationName: String, personName: String?, isCustom: Boolean) =
        MedicationReminderScheduler.cancelAndScheduleNext(appContext, entry, medicationName, personName, isCustom)

    override fun rescheduleAllReminders() =
        MedicationReminderScheduler.rescheduleAllReminders(appContext)

    override suspend fun replanAllReminders(): Boolean =
        MedicationReminderScheduler.rescheduleAllRemindersGated(appContext)
}
