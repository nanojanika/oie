package ee.nano.testsupport

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.notification.MedicationReminderScheduler

internal class FakeMedicationReminderScheduler : IMedicationReminderScheduler {

    sealed interface Call {
        data class Schedule(val entry: MedicationEntry, val medicationName: String, val personName: String?, val isCustom: Boolean) : Call
        data class CancelId(val entryId: Long, val targetUid: String?) : Call
        data class CancelEntry(val entry: MedicationEntry) : Call
        data class CancelAndScheduleNext(val entry: MedicationEntry, val medicationName: String, val personName: String?, val isCustom: Boolean) : Call
        data object RescheduleAll : Call
        data object ReplanAll : Call
    }

    val calls = mutableListOf<Call>()

    val cancelledKeys: List<Pair<Long, String?>>
        get() = calls.flatMap { call ->
            when (call) {
                is Call.CancelId -> listOf(call.entryId to call.targetUid)
                is Call.CancelEntry -> keysOf(call.entry)
                is Call.CancelAndScheduleNext -> keysOf(call.entry)
                else -> emptyList()
            }
        }

    val scheduled: List<Call.Schedule> get() = calls.filterIsInstance<Call.Schedule>()

    override fun scheduleReminder(entry: MedicationEntry, medicationName: String, personName: String?, isCustom: Boolean) {
        calls += Call.Schedule(entry, medicationName, personName, isCustom)
    }

    override fun cancelReminder(entryId: Long, targetUid: String?) {
        calls += Call.CancelId(entryId, targetUid)
    }

    override fun cancelReminder(entry: MedicationEntry) {
        calls += Call.CancelEntry(entry)
    }

    override fun cancelAndScheduleNext(entry: MedicationEntry, medicationName: String, personName: String?, isCustom: Boolean) {
        calls += Call.CancelAndScheduleNext(entry, medicationName, personName, isCustom)
    }

    override fun rescheduleAllReminders() {
        calls += Call.RescheduleAll
    }

    var replanSucceeds = true

    override suspend fun replanAllReminders(): Boolean {
        calls += Call.ReplanAll
        return replanSucceeds
    }

    private fun keysOf(entry: MedicationEntry): List<Pair<Long, String?>> {
        val alarmId = MedicationReminderScheduler.alarmEntryId(entry)
        return listOfNotNull(alarmId to entry.targetUid, (entry.id to entry.targetUid).takeIf { alarmId != entry.id })
    }
}
