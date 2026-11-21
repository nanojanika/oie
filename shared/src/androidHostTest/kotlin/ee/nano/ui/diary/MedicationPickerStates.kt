package ee.nano.ui.diary

import androidx.compose.runtime.mutableStateOf
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.domain.model.ReminderWeekdays
import ee.nano.domain.model.statusOn
import ee.nano.domain.model.weekdaySet
import ee.nano.util.DateUtils
import ee.nano.util.IClock

internal fun pickerState(
    clock: IClock,
    medicationId: Long,
    startIso: String,
    endIso: String?,
    initialEntry: MedicationEntry? = null,
    isSingleDay: Boolean = false,
    dosage: String = initialEntry?.notes ?: "",
    reminderEnabled: Boolean = initialEntry?.reminderEnabled ?: false,
    reminderTime: String = MedicationReminderTime.normalize(initialEntry?.reminderTime),
    reminderInterval: String = (initialEntry?.reminderIntervalDays ?: 1).toString(),
    reminderType: ReminderType = initialEntry?.reminderType ?: ReminderType.DAYS,
    weekdays: Set<Int> = initialEntry?.weekdaySet ?: emptySet(),
    status: MedicationStatus? = null
): MedicationPickerState {
    val today = DateUtils.today(clock)
    val state = MedicationPickerState(
        selectedMedicationId = mutableStateOf(medicationId),
        startDate = mutableStateOf(DateUtils.isoToDisplay(startIso)),
        endDate = mutableStateOf(endIso?.let { DateUtils.isoToDisplay(it) }),
        status = mutableStateOf(status ?: initialEntry?.statusOn(today) ?: MedicationStatus.ACTIVE),
        dosage = mutableStateOf(dosage),
        showCustomMedicationDialog = mutableStateOf(false),
        showConfirmDelete = mutableStateOf(false),
        isSingleDay = mutableStateOf(isSingleDay),
        showStartDatePicker = mutableStateOf(false),
        showEndDatePicker = mutableStateOf(false),
        reminderEnabled = mutableStateOf(reminderEnabled),
        reminderTime = mutableStateOf(reminderTime),
        reminderIntervalDays = mutableStateOf(reminderInterval),
        reminderType = mutableStateOf(reminderType),
        reminderWeekdays = mutableStateOf(weekdays),
        showTimePicker = mutableStateOf(false),
        showErrors = mutableStateOf(false),
        clock = clock
    )
    if (status == null) state.dateStatus(today).takeIf { it != MedicationStatus.ACTIVE }?.let { state.status.value = it }
    return state
}

internal fun inlineCourseEntry(state: MedicationPickerState, initialEntry: MedicationEntry?): MedicationEntry = MedicationEntry(
    id                   = initialEntry?.id ?: 0L,
    medicationId         = state.selectedMedicationId.value,
    startDate            = state.isoStart,
    endDate              = state.isoEnd,
    status               = state.statusToSave(state.today()),
    notes                = state.dosage.value,
    reminderEnabled      = reminderEnabledForSave(
        requested = state.reminderEnabled.value,
        isPastCourse = isPastCourseEnd(state.isoEnd, state.today())
    ),
    reminderIntervalDays = state.reminderIntervalDays.value.toIntOrNull()?.coerceAtLeast(1) ?: 1,
    reminderTime         = MedicationReminderTime.normalize(state.reminderTime.value),
    reminderType         = state.reminderType.value,
    reminderWeekdays     = ReminderWeekdays.format(state.reminderWeekdays.value),
    targetUid            = initialEntry?.targetUid,
    remoteId             = initialEntry?.remoteId
)
