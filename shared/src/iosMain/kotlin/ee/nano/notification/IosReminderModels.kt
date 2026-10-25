package ee.nano.notification

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.domain.model.statusOn
import ee.nano.util.enumOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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
        !ReminderPlanning.isValidOccurrenceDate(entry, today) -> {
            val courseEnded = entry.endDate?.let { today > it } == true
            ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = !isSnooze && !courseEnded)
        }
        else -> show(isSnooze)
    }
}

private fun show(isSnooze: Boolean) = ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = !isSnooze)

private val SILENT_STOP = ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = false)

internal fun ReminderDeliveryDecision.verdict(): OccurrenceVerdict = when {
    displayNotification -> OccurrenceVerdict.SHOW
    advanceRecurrence -> OccurrenceVerdict.SKIP
    else -> OccurrenceVerdict.STOP
}

@Serializable
internal data class ReminderPayload(
    val entryId: Long,
    val medicationId: Long,
    val medicationName: String,
    val notes: String,
    val triggerMillis: Long,
    val targetUid: String?,
    val targetName: String?,
    val isSnooze: Boolean,
    val reminderType: String,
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
        reminderType = enumOrNull<ReminderType>(reminderType) ?: ReminderType.DAYS,
        reminderWeekdays = weekdays,
        targetUid = targetUid,
        notes = notes,
        remoteId = remoteId
    )

    fun encode(): String = PAYLOAD_JSON.encodeToString(serializer(), this)

    companion object {
        fun forAlarm(
            entry: MedicationEntry,
            medicationName: String,
            personName: String?,
            isCustom: Boolean,
            triggerMillis: Long
        ) = ReminderPayload(
            entryId = ReminderPlanning.alarmEntryId(entry),
            medicationId = entry.medicationId,
            medicationName = medicationName,
            notes = entry.notes,
            triggerMillis = triggerMillis,
            targetUid = entry.targetUid,
            targetName = personName,
            isSnooze = false,
            reminderType = entry.reminderType.name,
            reminderTime = MedicationReminderTime.normalize(entry.reminderTime),
            intervalDays = entry.reminderIntervalDays,
            weekdays = entry.reminderWeekdays,
            startDate = entry.startDate,
            endDate = entry.endDate,
            remoteId = entry.remoteId,
            isCustom = isCustom
        )

        fun decodeOrNull(text: String?): ReminderPayload? =
            text?.let { runCatching { PAYLOAD_JSON.decodeFromString(serializer(), it) }.getOrNull() }?.takeIf { it.entryId >= 0 }
    }
}

private val PAYLOAD_JSON = Json { ignoreUnknownKeys = true }
