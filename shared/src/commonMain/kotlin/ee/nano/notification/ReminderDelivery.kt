package ee.nano.notification

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.statusOn
import ee.nano.notification.OccurrenceVerdict.SHOW
import ee.nano.notification.OccurrenceVerdict.SKIP
import ee.nano.notification.OccurrenceVerdict.STOP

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
    displayNotification -> SHOW
    advanceRecurrence -> SKIP
    else -> STOP
}
