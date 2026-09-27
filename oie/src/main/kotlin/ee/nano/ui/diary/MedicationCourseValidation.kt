package ee.nano.ui.diary

import ee.nano.domain.enum.ReminderType
import ee.nano.util.DateUtils

enum class MedicationCourseError(val messageKey: String) {
    MEDICATION("med.picker.error.medication"),
    START_DATE("med.picker.error.start_date"),
    END_DATE("med.picker.error.end_date"),
    END_BEFORE_START("med.picker.error.end_before_start"),
    INTERVAL("med.picker.error.interval"),
    MONTH_DAY("med.picker.error.month_day"),
    WEEKDAY("med.picker.error.weekday")
}

private val DISPLAY_DATE = Regex("\\d{2}\\.\\d{2}\\.\\d{4}")

private fun strictDisplayToIso(display: String): String? =
    display.takeIf { DISPLAY_DATE.matches(it) }
        ?.let { DateUtils.displayToIso(it) }
        ?.takeIf { DateUtils.isoToDisplay(it) == display }

internal fun validateMedicationCourse(
    medicationId: Long,
    startDisplay: String,
    endDisplay: String?,
    isSingleDay: Boolean,
    scheduleShown: Boolean,
    reminderType: ReminderType,
    intervalText: String,
    weekdays: Set<Int> = emptySet()
): Set<MedicationCourseError> {
    val errors = linkedSetOf<MedicationCourseError>()
    if (medicationId == 0L) errors += MedicationCourseError.MEDICATION

    val isoStart = strictDisplayToIso(startDisplay)
    if (isoStart == null) errors += MedicationCourseError.START_DATE

    if (!isSingleDay && !endDisplay.isNullOrBlank()) {
        val isoEnd = strictDisplayToIso(endDisplay)
        when {
            isoEnd == null -> errors += MedicationCourseError.END_DATE
            isoStart != null && isoEnd < isoStart -> errors += MedicationCourseError.END_BEFORE_START
        }
    }

    if (scheduleShown) {
        val n = intervalText.toIntOrNull()
        when (reminderType) {
            ReminderType.DAYS -> if (n == null || n < 1) errors += MedicationCourseError.INTERVAL
            ReminderType.MONTHLY -> if (n == null || n !in 1..31) errors += MedicationCourseError.MONTH_DAY
            ReminderType.WEEKDAYS -> if (weekdays.none { it in 1..7 }) errors += MedicationCourseError.WEEKDAY
            ReminderType.WEEKLY -> Unit
        }
    }
    return errors
}
