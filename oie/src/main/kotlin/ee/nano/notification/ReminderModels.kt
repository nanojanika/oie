package ee.nano.notification

import android.content.Intent
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.domain.model.statusOn
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.util.enumOrNull

internal sealed interface ReminderValidation {
    data object Unavailable : ReminderValidation
    data object PersonRemoved : ReminderValidation
    data class Available(val entry: MedicationEntry?, val takenToday: Boolean) : ReminderValidation
}

internal data class ReminderDeliveryDecision(
    val displayNotification: Boolean,
    val advanceRecurrence: Boolean
)

internal fun decideReminderDelivery(
    validation: ReminderValidation,
    isSnooze: Boolean,
    today: String
): ReminderDeliveryDecision {
    if (validation is ReminderValidation.Unavailable) {
        return ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = !isSnooze)
    }
    if (validation is ReminderValidation.PersonRemoved) {
        return ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = false)
    }
    validation as ReminderValidation.Available
    if (validation.entry?.reminderEnabled == false) {
        return ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = false)
    }
    if (validation.takenToday) {
        return ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = !isSnooze)
    }
    if (isSnooze) return ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = false)

    val entry = validation.entry
        ?: return ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = true)
    if (entry.statusOn(today) == MedicationStatus.COMPLETED) {
        return ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = false)
    }
    if (!MedicationReminderScheduler.isValidOccurrenceDate(entry, today)) {
        val courseEnded = entry.endDate?.let { today > it } == true
        return ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = !courseEnded)
    }
    return ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = true)
}

internal data class ReminderPayload(
    val entryId: Long,
    val medicationId: Long,
    val medicationName: String,
    val notes: String,
    val triggerMillis: Long,
    val targetUid: String?,
    val targetName: String?,
    val isSnooze: Boolean,
    val reminderType: ReminderType,
    val reminderTime: String,
    val intervalDays: Int,
    val weekdays: String,
    val startDate: String?,
    val endDate: String?,
    val remoteId: Long?,
    val isCustom: Boolean = false
) {
    fun toMedicationEntry(fallbackStartDate: String) = MedicationEntry(
        id = entryId,
        medicationId = medicationId,
        startDate = startDate?.takeIf { it.isNotBlank() } ?: fallbackStartDate,
        endDate = endDate,
        reminderEnabled = true,
        reminderTime = reminderTime,
        reminderIntervalDays = intervalDays,
        reminderType = reminderType,
        reminderWeekdays = weekdays,
        targetUid = targetUid,
        notes = notes,
        remoteId = remoteId
    )

    companion object {
        fun from(intent: Intent): ReminderPayload? {
            val entryId = intent.getLongExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, -1L)
            if (entryId < 0) return null
            val reminderType = enumOrNull<ReminderType>(intent.getStringExtra(MedicationReminderReceiver.EXTRA_REMINDER_TYPE)) ?: ReminderType.DAYS
            return ReminderPayload(
                entryId = entryId,
                medicationId = intent.getLongExtra(MedicationReminderReceiver.EXTRA_MEDICATION_ID, -1L),
                medicationName = intent.getStringExtra(MedicationReminderReceiver.EXTRA_MED_NAME).orEmpty(),
                notes = intent.getStringExtra(MedicationReminderReceiver.EXTRA_NOTES).orEmpty(),
                triggerMillis = intent.getLongExtra(MedicationReminderReceiver.EXTRA_TRIGGER_MS, System.currentTimeMillis()),
                targetUid = intent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_UID),
                targetName = intent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_NAME),
                isSnooze = intent.getBooleanExtra(MedicationReminderReceiver.EXTRA_IS_SNOOZE, false),
                reminderType = reminderType,
                reminderTime = MedicationReminderTime.normalize(
                    intent.getStringExtra(MedicationReminderReceiver.EXTRA_REMINDER_TIME)
                ),
                intervalDays = intent.getIntExtra(MedicationReminderReceiver.EXTRA_INTERVAL_DAYS, 1),
                weekdays = intent.getStringExtra(MedicationReminderReceiver.EXTRA_WEEKDAYS).orEmpty(),
                startDate = intent.getStringExtra(MedicationReminderReceiver.EXTRA_START_DATE),
                endDate = intent.getStringExtra(MedicationReminderReceiver.EXTRA_END_DATE),
                remoteId = intent.takeIf { it.hasExtra(MedicationReminderReceiver.EXTRA_REMOTE_ID) }
                    ?.getLongExtra(MedicationReminderReceiver.EXTRA_REMOTE_ID, -1L)
                    ?.takeIf { it >= 0L },
                isCustom = intent.getBooleanExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM, false)
            )
        }
    }
}

internal data class ReminderCourseRef(
    val entryId: Long,
    val remoteId: Long? = null,
    val medicationId: Long? = null,
    val startDate: String? = null,
    val medicationName: String = "",
    val isCustom: Boolean = false
) {
    val canonicalId: Long get() = remoteId ?: entryId
}

internal suspend fun IMedicationRepository.findCourseByMatch(
    ref: ReminderCourseRef,
    targetUid: String?
): MedicationEntry? {
    val remoteId = ref.remoteId ?: return null
    val syncedMedicationId = ref.medicationId?.takeIf { it >= 0L } ?: return null
    val startDate = ref.startDate?.takeIf { it.isNotBlank() } ?: return null
    val synced = MedicationRecord(id = syncedMedicationId, name = ref.medicationName, isCustom = ref.isCustom)
    val medicationId = resolveMedicationRecordId(synced, targetUid) ?: return null
    return getMedicationEntryByMatch(medicationId, startDate, targetUid)?.copy(remoteId = remoteId)
}
