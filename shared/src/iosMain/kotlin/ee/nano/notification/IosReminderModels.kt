@file:Suppress("MatchingDeclarationName")

package ee.nano.notification

import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.util.enumOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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
