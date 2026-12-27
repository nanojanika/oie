package ee.nano.ui.diary

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.domain.model.ReminderWeekdays
import ee.nano.domain.model.medicationStatusOn

internal object MedicationCourseEntry {

    data class Input(
        val medicationId: Long,
        val startIso: String,
        val endIso: String?,
        val status: MedicationStatus,
        val dosage: String,
        val reminderRequested: Boolean,
        val reminderIntervalText: String,
        val reminderTime: String,
        val reminderType: ReminderType,
        val reminderWeekdays: Set<Int>
    )

    fun build(
        input: Input,
        initialEntry: MedicationEntry?,
        today: String
    ): MedicationEntry = MedicationEntry(
        id                   = initialEntry?.id ?: 0L,
        medicationId         = input.medicationId,
        startDate            = input.startIso,
        endDate              = input.endIso,
        status               = input.status,
        notes                = input.dosage,
        reminderEnabled      = reminderEnabledForSave(
            requested = input.reminderRequested,
            isPastCourse = isPastCourseEnd(input.endIso, today)
        ),
        reminderIntervalDays = input.reminderIntervalText.toIntOrNull()?.coerceAtLeast(1) ?: 1,
        reminderTime         = MedicationReminderTime.normalize(input.reminderTime),
        reminderType         = input.reminderType,
        reminderWeekdays     = ReminderWeekdays.format(input.reminderWeekdays),
        targetUid            = initialEntry?.targetUid,
        remoteId             = initialEntry?.remoteId,
        authorUid            = initialEntry?.authorUid
    ).let { built -> if (initialEntry != null) built.copy(createdAt = initialEntry.createdAt, updatedAt = initialEntry.updatedAt) else built }
}

internal fun MedicationPickerState.courseInput(): MedicationCourseEntry.Input = MedicationCourseEntry.Input(
    medicationId         = selectedMedicationId.value,
    startIso             = isoStart,
    endIso               = isoEnd,
    status               = statusToSave(today()),
    dosage               = dosage.value,
    reminderRequested    = reminderEnabled.value,
    reminderIntervalText = reminderIntervalDays.value,
    reminderTime         = reminderTime.value,
    reminderType         = reminderType.value,
    reminderWeekdays     = reminderWeekdays.value
)

internal const val NEW_COURSE_REMINDER_INTERVAL = "1"

internal fun newCourseInput(medicationId: Long, startIso: String, endIso: String?, today: String): MedicationCourseEntry.Input =
    MedicationCourseEntry.Input(
        medicationId         = medicationId,
        startIso             = startIso,
        endIso               = endIso,
        status               = medicationStatusOn(startIso, endIso, today),
        dosage               = "",
        reminderRequested    = false,
        reminderIntervalText = NEW_COURSE_REMINDER_INTERVAL,
        reminderTime         = MedicationReminderTime.normalize(null),
        reminderType         = ReminderType.DAYS,
        reminderWeekdays     = emptySet()
    )
