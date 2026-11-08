package ee.nano.ui.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.common.enumStateSaver
import ee.nano.util.DateUtils

internal const val NEW_ENTRY_OVERALL_SEVERITY = 5

internal data class UnifiedEntryForm(
    val marked: Boolean?,
    val symptoms: Map<Long, Int?>,
    val timeSlot: TimeSlot,
    val hour: Int?,
    val notes: String,
    val medicationId: Long?,
    val startDisplay: String,
    val endDisplay: String
) {
    fun entryFieldsDiffer(other: UnifiedEntryForm): Boolean =
        symptoms != other.symptoms ||
            timeSlot != other.timeSlot ||
            hourFor(timeSlot, hour) != hourFor(other.timeSlot, other.hour) ||
            notes != other.notes

    val hasCourse: Boolean get() = medicationId != null

    companion object {
        fun opened(initialData: DiaryInitialData): UnifiedEntryForm = UnifiedEntryForm(
            marked       = null,
            symptoms     = initialData.initialSelectedSymptoms,
            timeSlot     = initialData.existingEntry?.timeSlot ?: TimeSlot.FULL_DAY,
            hour         = initialData.existingEntry?.hour,
            notes        = initialData.existingEntry?.notes ?: "",
            medicationId = null,
            startDisplay = DateUtils.isoToDisplay(initialData.dateStr),
            endDisplay   = ""
        )
    }
}

@Stable
internal class UnifiedCourseFields(
    val medicationId: MutableState<Long?>,
    val startDisplay: MutableState<String>,
    val endDisplay: MutableState<String>
)

@Stable
internal class UnifiedEntryFields(
    val markedChoice: MutableState<Boolean?>,
    val symptoms: MutableState<Map<Long, Int?>>,
    val timeSlot: MutableState<TimeSlot>,
    val hour: MutableState<Int?>,
    val notes: MutableState<String>,
    val course: UnifiedCourseFields
) {
    fun form(): UnifiedEntryForm = UnifiedEntryForm(
        marked       = markedChoice.value,
        symptoms     = symptoms.value,
        timeSlot     = timeSlot.value,
        hour         = hour.value,
        notes        = notes.value,
        medicationId = course.medicationId.value,
        startDisplay = course.startDisplay.value,
        endDisplay   = course.endDisplay.value
    )
}

@Composable
internal fun rememberUnifiedEntryFields(opened: UnifiedEntryForm): UnifiedEntryFields {
    val markedChoice = rememberSaveable { mutableStateOf(opened.marked) }
    val symptoms = rememberSaveable(saver = SelectedSymptomsSaver) { mutableStateOf(opened.symptoms) }
    val timeSlot = rememberSaveable(saver = enumStateSaver<TimeSlot>()) { mutableStateOf(opened.timeSlot) }
    val hour = rememberSaveable { mutableStateOf(opened.hour) }
    val notes = rememberSaveable { mutableStateOf(opened.notes) }
    val medicationId = rememberSaveable { mutableStateOf(opened.medicationId) }
    val startDisplay = rememberSaveable { mutableStateOf(opened.startDisplay) }
    val endDisplay = rememberSaveable { mutableStateOf(opened.endDisplay) }
    return remember(markedChoice, symptoms, timeSlot, hour, notes, medicationId, startDisplay, endDisplay) {
        UnifiedEntryFields(markedChoice, symptoms, timeSlot, hour, notes, UnifiedCourseFields(medicationId, startDisplay, endDisplay))
    }
}

internal sealed interface UnifiedSaveResult {
    data class Invalid(val errors: Set<MedicationCourseError>) : UnifiedSaveResult
    data object EntrySent : UnifiedSaveResult
    data object Done : UnifiedSaveResult
}

internal data class UnifiedSaveRequest(
    val initialData: DiaryInitialData,
    val opened: UnifiedEntryForm,
    val form: UnifiedEntryForm,
    val allSymptoms: List<SymptomRecord>,
    val state: CalendarSectionState,
    val today: String
)

internal fun unifiedCourseErrors(form: UnifiedEntryForm, today: String): Set<MedicationCourseError> {
    val medicationId = form.medicationId ?: return emptySet()
    val endIso = form.endDisplay.takeIf { it.isNotBlank() }?.let { DateUtils.displayToIso(it) }
    return validateMedicationCourse(
        medicationId  = medicationId,
        startDisplay  = form.startDisplay,
        endDisplay    = form.endDisplay.ifBlank { null },
        isSingleDay   = false,
        scheduleShown = !isPastCourseEnd(endIso, today),
        reminderType  = ReminderType.DAYS,
        intervalText  = NEW_COURSE_REMINDER_INTERVAL
    )
}

internal fun unifiedCourseEntry(form: UnifiedEntryForm, today: String): MedicationEntry? {
    val medicationId = form.medicationId ?: return null
    val endIso = form.endDisplay.takeIf { it.isNotBlank() }?.let { DateUtils.displayToIso(it) }
    return DateUtils.displayToIso(form.startDisplay)
        ?.takeIf { form.endDisplay.isBlank() || endIso != null }
        ?.let { startIso -> MedicationCourseEntry.build(newCourseInput(medicationId, startIso, endIso, today), initialEntry = null, today = today) }
}

internal fun CalendarSectionState.markedDates(): Set<String> = resolveSymptomMarkedDates(
    activeTargetUid = activeTargetUid,
    showOwnData = showOwnData,
    activeChildSymptomMarks = activeChildSymptomMarks,
    localMarkedDates = localMarkedDates,
    remoteOwnSymptomDates = remoteOwnSymptomDates
)

internal fun saveUnifiedEntry(
    request: UnifiedSaveRequest,
    actions: CalendarSectionActions,
    onMarkRemoved: (RemovedDayMark) -> Unit
): UnifiedSaveResult {
    val errors = unifiedCourseErrors(request.form, request.today)
    if (errors.isNotEmpty()) return UnifiedSaveResult.Invalid(errors)
    request.form.marked?.let { wanted -> applyMarkedDay(request, wanted, actions, onMarkRemoved) }
    val entrySent = request.form.entryFieldsDiffer(request.opened)
    if (entrySent) saveEntryPart(request, actions)
    unifiedCourseEntry(request.form, request.today)?.let(actions.onSaveMedicationEntry)
    return if (entrySent) UnifiedSaveResult.EntrySent else UnifiedSaveResult.Done
}

private fun applyMarkedDay(
    request: UnifiedSaveRequest,
    wanted: Boolean,
    actions: CalendarSectionActions,
    onMarkRemoved: (RemovedDayMark) -> Unit
) {
    val date = request.initialData.dateStr
    val state = request.state
    if (wanted == date in state.markedDates()) return
    when (resolveSymptomDayTapAction(
        isReadOnly = state.isSymptomTabReadOnly,
        activeTargetUid = state.activeTargetUid,
        date = date,
        localMarkedDates = state.localMarkedDates,
        remoteOwnSymptomDates = state.remoteOwnSymptomDates
    )) {
        SymptomDayTapAction.NONE -> Unit
        SymptomDayTapAction.DELEGATE -> actions.onSymptomDayTap(date, onMarkRemoved)
        SymptomDayTapAction.TOGGLE_LOCAL -> actions.onToggleSymptomMark(date, null, onMarkRemoved)
    }
}

private fun saveEntryPart(request: UnifiedSaveRequest, actions: CalendarSectionActions) {
    val initialData = request.initialData
    val form = request.form
    val entry = buildDiaryEntryForSave(
        initialData     = initialData,
        timeSlot        = form.timeSlot,
        hour            = form.hour,
        overallSeverity = initialData.existingEntry?.overallSeverity ?: NEW_ENTRY_OVERALL_SEVERITY,
        notes           = form.notes,
        stationId       = PollenStation.fromIdOrDefault(initialData.stationId).id
    )
    val known = request.allSymptoms.mapTo(HashSet()) { it.id }
    val symptoms = form.symptoms.filterKeys { known.isEmpty() || it in known }
    actions.onSaveDiaryEntry(entry, symptoms.map { (sid, sev) -> DiarySymptom(0, sid, sev) }, initialData.initialAllergens)
}
