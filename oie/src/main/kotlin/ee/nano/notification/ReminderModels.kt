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
    today: String,
    doseDay: String = today
): ReminderDeliveryDecision {
    val entry = (validation as? ReminderValidation.Available)?.entry
    return when {
        isSnooze && doseDay != today -> SILENT_STOP
        validation is ReminderValidation.Unavailable -> show(isSnooze)
        validation is ReminderValidation.PersonRemoved -> SILENT_STOP
        entry?.reminderEnabled == false -> SILENT_STOP
        (validation as ReminderValidation.Available).takenToday ->
            ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = !isSnooze)
        entry == null -> show(isSnooze)
        entry.statusOn(today) == MedicationStatus.COMPLETED -> SILENT_STOP
        !MedicationReminderScheduler.isValidOccurrenceDate(entry, today) -> {
            val courseEnded = entry.endDate?.let { today > it } == true
            ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = !isSnooze && !courseEnded)
        }
        else -> show(isSnooze)
    }
}

private fun show(isSnooze: Boolean) = ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = !isSnooze)

private val SILENT_STOP = ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = false)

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
    val isCustom: Boolean = false,
    val doseDay: String? = null,
    val snoozeCount: Int = 0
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
        fun from(intent: Intent, nowMillis: Long): ReminderPayload? {
            val entryId = intent.getLongExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, -1L)
            if (entryId < 0) return null
            val reminderType = enumOrNull<ReminderType>(intent.getStringExtra(MedicationReminderReceiver.EXTRA_REMINDER_TYPE)) ?: ReminderType.DAYS
            return ReminderPayload(
                entryId = entryId,
                medicationId = intent.getLongExtra(MedicationReminderReceiver.EXTRA_MEDICATION_ID, -1L),
                medicationName = intent.getStringExtra(MedicationReminderReceiver.EXTRA_MED_NAME).orEmpty(),
                notes = intent.getStringExtra(MedicationReminderReceiver.EXTRA_NOTES).orEmpty(),
                triggerMillis = intent.getLongExtra(MedicationReminderReceiver.EXTRA_TRIGGER_MS, nowMillis),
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
                isCustom = intent.getBooleanExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM, false),
                doseDay = intent.getStringExtra(MedicationReminderReceiver.EXTRA_DOSE_DAY),
                snoozeCount = intent.getIntExtra(MedicationReminderReceiver.EXTRA_SNOOZE_COUNT, 0)
            )
        }
    }
}

internal fun Intent.putReminderPayload(payload: ReminderPayload): Intent = apply {
    putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, payload.entryId)
    putExtra(MedicationReminderReceiver.EXTRA_MEDICATION_ID, payload.medicationId)
    putExtra(MedicationReminderReceiver.EXTRA_MED_NAME, payload.medicationName)
    putExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM, payload.isCustom)
    putExtra(MedicationReminderReceiver.EXTRA_NOTES, payload.notes)
    putExtra(MedicationReminderReceiver.EXTRA_TRIGGER_MS, payload.triggerMillis)
    putExtra(MedicationReminderReceiver.EXTRA_TARGET_UID, payload.targetUid)
    putExtra(MedicationReminderReceiver.EXTRA_TARGET_NAME, payload.targetName)
    putExtra(MedicationReminderReceiver.EXTRA_IS_SNOOZE, payload.isSnooze)
    putExtra(MedicationReminderReceiver.EXTRA_REMINDER_TYPE, payload.reminderType.name)
    putExtra(MedicationReminderReceiver.EXTRA_REMINDER_TIME, payload.reminderTime)
    putExtra(MedicationReminderReceiver.EXTRA_INTERVAL_DAYS, payload.intervalDays)
    putExtra(MedicationReminderReceiver.EXTRA_WEEKDAYS, payload.weekdays)
    putExtra(MedicationReminderReceiver.EXTRA_START_DATE, payload.startDate)
    putExtra(MedicationReminderReceiver.EXTRA_END_DATE, payload.endDate)
    payload.remoteId?.let { putExtra(MedicationReminderReceiver.EXTRA_REMOTE_ID, it) }
    payload.doseDay?.let { putExtra(MedicationReminderReceiver.EXTRA_DOSE_DAY, it) }
    putExtra(MedicationReminderReceiver.EXTRA_SNOOZE_COUNT, payload.snoozeCount)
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
