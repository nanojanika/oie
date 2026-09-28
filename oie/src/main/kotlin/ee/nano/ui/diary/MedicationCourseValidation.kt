package ee.nano.ui.diary

import ee.nano.domain.enum.ReminderType
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils

enum class MedicationEditorArea { MEDICATION, START_DATE, END_DATE, SCHEDULE }

enum class MedicationCourseError(val messageKey: String, val area: MedicationEditorArea) {
    MEDICATION("med.picker.error.medication", MedicationEditorArea.MEDICATION),
    START_DATE("med.picker.error.start_date", MedicationEditorArea.START_DATE),
    END_DATE("med.picker.error.end_date", MedicationEditorArea.END_DATE),
    END_BEFORE_START("med.picker.error.end_before_start", MedicationEditorArea.END_DATE),
    INTERVAL("med.picker.error.interval", MedicationEditorArea.SCHEDULE),
    MONTH_DAY("med.picker.error.month_day", MedicationEditorArea.SCHEDULE),
    WEEKDAY("med.picker.error.weekday", MedicationEditorArea.SCHEDULE)
}

internal fun firstErrorArea(errors: Set<MedicationCourseError>): MedicationEditorArea? =
    errors.minOfOrNull { it.area }

internal fun medicationErrorLine(errors: Set<MedicationCourseError>, lang: AppLanguage): String =
    errors.sortedBy { it.ordinal }.joinToString(" · ") { AppStrings.get(it.messageKey, lang) }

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
