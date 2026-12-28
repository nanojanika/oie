package ee.nano.ui.diary

import androidx.compose.runtime.*
import ee.nano.util.IClock
import ee.nano.ui.common.LocalAppClock
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.MedicationStatus.ACTIVE
import ee.nano.domain.enum.MedicationStatus.COMPLETED
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.domain.model.ReminderWeekdays
import ee.nano.domain.model.medicationStatusOn
import ee.nano.domain.model.statusOn
import ee.nano.domain.model.weekdaySet
import ee.nano.util.DateUtils

@Composable
fun rememberMedicationPickerState(
    initialEntry: MedicationEntry? = null,
    initialDate: String? = null,
    initialSingleDay: Boolean = false
): MedicationPickerState {
    val clock = LocalAppClock.current
    val today = remember { DateUtils.today(clock) }

    val selectedMedicationId = rememberSaveable {
        mutableStateOf(openingMedicationId(initialEntry))
    }
    val startDate = rememberSaveable {
        mutableStateOf(DateUtils.isoToDisplay(initialEntry?.startDate ?: initialDate ?: today))
    }
    val endDate = rememberSaveable {
        mutableStateOf(openingEndDisplay(initialEntry, startDate.value, initialSingleDay))
    }
    val status = rememberSaveable(
        saver = Saver(
            save = { state: MutableState<MedicationStatus> -> state.value.name },
            restore = { name: String -> mutableStateOf(MedicationStatus.valueOf(name)) }
        )
    ) { mutableStateOf(initialEntry?.statusOn(today) ?: ACTIVE) }
    val dosage = rememberSaveable { mutableStateOf(initialEntry?.notes ?: "") }

    val showCustomMedicationDialog = rememberSaveable { mutableStateOf(false) }
    val showConfirmDelete = rememberSaveable { mutableStateOf(false) }
    val isSingleDay = rememberSaveable {
        mutableStateOf(opensAsSingleDay(initialEntry, initialSingleDay))
    }
    val showStartDatePicker = rememberSaveable { mutableStateOf(false) }
    val showEndDatePicker = rememberSaveable { mutableStateOf(false) }

    val reminderEnabled = rememberSaveable { mutableStateOf(initialEntry?.reminderEnabled ?: false) }
    val reminderTime = rememberSaveable {
        mutableStateOf(MedicationReminderTime.normalize(initialEntry?.reminderTime))
    }
    val showTimePicker = rememberSaveable { mutableStateOf(false) }
    val showErrors = rememberSaveable { mutableStateOf(false) }
    val reminderIntervalDays = rememberSaveable { mutableStateOf((initialEntry?.reminderIntervalDays ?: 1).toString()) }
    val reminderType = rememberSaveable(
        saver = Saver(
            save = { state: MutableState<ReminderType> -> state.value.name },
            restore = { name: String -> mutableStateOf(ReminderType.valueOf(name)) }
        )
    ) { mutableStateOf(initialEntry?.reminderType ?: ReminderType.DAYS) }
    val reminderWeekdays = rememberSaveable(
        saver = Saver(
            save = { state: MutableState<Set<Int>> -> ReminderWeekdays.format(state.value) },
            restore = { s: String -> mutableStateOf(ReminderWeekdays.parse(s)) }
        )
    ) {
        mutableStateOf(initialEntry?.weekdaySet ?: emptySet())
    }

    return remember(
        selectedMedicationId,
        startDate,
        endDate,
        status,
        dosage,
        showCustomMedicationDialog,
        showConfirmDelete,
        isSingleDay,
        showStartDatePicker,
        showEndDatePicker,
        reminderEnabled,
        reminderTime,
        reminderIntervalDays,
        reminderType,
        reminderWeekdays,
        showTimePicker,
        showErrors,
        clock
    ) {
        MedicationPickerState(
            selectedMedicationId,
            startDate,
            endDate,
            status,
            dosage,
            showCustomMedicationDialog,
            showConfirmDelete,
            isSingleDay,
            showStartDatePicker,
            showEndDatePicker,
            reminderEnabled,
            reminderTime,
            reminderIntervalDays,
            reminderType,
            reminderWeekdays,
            showTimePicker,
            showErrors,
            clock
        )
    }
}

class MedicationPickerState(
    val selectedMedicationId: MutableState<Long>,
    val startDate: MutableState<String>,
    val endDate: MutableState<String?>,
    val status: MutableState<MedicationStatus>,
    val dosage: MutableState<String>,
    val showCustomMedicationDialog: MutableState<Boolean>,
    val showConfirmDelete: MutableState<Boolean>,
    val isSingleDay: MutableState<Boolean>,
    val showStartDatePicker: MutableState<Boolean>,
    val showEndDatePicker: MutableState<Boolean>,
    val reminderEnabled: MutableState<Boolean>,
    val reminderTime: MutableState<String>,
    val reminderIntervalDays: MutableState<String>,
    val reminderType: MutableState<ReminderType>,
    val reminderWeekdays: MutableState<Set<Int>>,
    val showTimePicker: MutableState<Boolean>,
    val showErrors: MutableState<Boolean>,
    private val clock: IClock
) {
    fun today(): String = DateUtils.today(clock)

    val isoStart: String get() = DateUtils.displayToIso(startDate.value) ?: ""
    val isoEnd: String? get() = if (isSingleDay.value) isoStart else endDate.value?.let { DateUtils.displayToIso(it) }

    val isScheduleShown: Boolean get() = !isSingleDay.value && !isPastCourseEnd(isoEnd, today())

    val errors: Set<MedicationCourseError> get() = validateMedicationCourse(
        medicationId = selectedMedicationId.value,
        startDisplay = startDate.value,
        endDisplay = endDate.value,
        isSingleDay = isSingleDay.value,
        scheduleShown = isScheduleShown,
        reminderType = reminderType.value,
        intervalText = reminderIntervalDays.value,
        weekdays = reminderWeekdays.value
    )

    fun dateStatus(today: String): MedicationStatus = medicationStatusOn(isoStart, isoEnd, today)

    fun statusToSave(today: String): MedicationStatus =
        medicationStatusOn(isoStart, isoEnd, today, explicitlyCompleted = status.value == COMPLETED)

    fun isEndedByHand(today: String): Boolean =
        status.value == COMPLETED && dateStatus(today) != COMPLETED

    fun statusReasonKey(today: String, doseTaken: Boolean): String = when {
        !isEndedByHand(today) -> "med.picker.status_from_dates"
        isSingleDay.value && doseTaken -> "med.picker.status_ended_by_dose"
        else -> "med.picker.status_ended_by_hand"
    }

    fun canEndToday(today: String): Boolean = !isSingleDay.value && statusToSave(today) == ACTIVE

    fun canResume(today: String): Boolean = !isSingleDay.value && isEndedByHand(today)

    fun endToday(today: String) {
        endDate.value = DateUtils.isoToDisplay(today)
        status.value = COMPLETED
    }

    fun resume() {
        status.value = ACTIVE
    }

    fun followSavedCompletion(savedCourse: MedicationEntry) {
        when {
            savedCourse.status != COMPLETED -> status.value = ACTIVE
            isSingleDay.value && isoStart == savedCourse.startDate -> status.value = COMPLETED
        }
    }

    val visibleErrors: Set<MedicationCourseError> get() = if (showErrors.value) errors else emptySet()
}

internal const val NO_MEDICATION_CHOSEN = 0L

internal fun openingMedicationId(initialEntry: MedicationEntry?): Long = initialEntry?.medicationId ?: NO_MEDICATION_CHOSEN

private fun opensAsSingleDay(initialEntry: MedicationEntry?, initialSingleDay: Boolean): Boolean =
    if (initialEntry == null) initialSingleDay else initialEntry.endDate != null && initialEntry.startDate == initialEntry.endDate

private fun openingEndDisplay(initialEntry: MedicationEntry?, startDisplay: String, initialSingleDay: Boolean): String? = when {
    initialEntry != null -> initialEntry.endDate?.let { DateUtils.isoToDisplay(it) }
    initialSingleDay -> startDisplay
    else -> null
}

internal fun isPastCourseEnd(isoEnd: String?, today: String): Boolean = isoEnd != null && isoEnd < today
