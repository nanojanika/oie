package ee.nano.ui.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.common.DateInputDialog
import ee.nano.ui.common.LocalAppClock
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.ui.common.TextInputKind
import ee.nano.ui.common.ValueSlider
import ee.nano.ui.common.outlinedFilterChipBorder
import ee.nano.ui.common.isPlatformImeVisible
import ee.nano.ui.common.rememberAccessibilityAnnouncer
import ee.nano.ui.common.rememberDoneClearsFocus
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.diary.MedicationCourseError.END_BEFORE_START
import ee.nano.ui.diary.MedicationCourseError.END_DATE
import ee.nano.ui.diary.MedicationCourseError.MEDICATION
import ee.nano.ui.diary.MedicationCourseError.START_DATE
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

internal const val UNIFIED_ENTRY_SHEET_TAG = "unified-entry-sheet"
internal const val UNIFIED_MARKED_DAY_TAG = "unified-marked-day"
internal const val UNIFIED_SAVE_TAG = "unified-entry-save"

internal const val UNIFIED_TITLE_TAG = "unified-entry-title"
internal const val UNIFIED_START_FIELD_TAG = "unified-course-start"
internal const val UNIFIED_END_FIELD_TAG = "unified-course-end"

private const val NEW_SYMPTOM_SEVERITY = 3

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnifiedEntrySheet(
    initialData: DiaryInitialData,
    state: CalendarSectionState,
    actions: CalendarSectionActions,
    onMarkRemoved: (RemovedDayMark) -> Unit,
    personLabel: String,
    readOnlyMessage: String? = null
) = key(initialData.dateStr) {
    val lang = LocalAppLanguage.current
    val today = DateUtils.today(LocalAppClock.current)
    val allSymptoms = state.allSymptoms + initialData.syncedSymptomRecords
    val markedLive = initialData.dateStr in state.markedDates()
    val dayShown = (state.calendarState as? CalendarUiState.Ready)?.days?.any { !it.isPadding && it.dateStr == initialData.dateStr } == true
    val opened = remember { UnifiedEntryForm.opened(initialData) }
    val fields = rememberUnifiedEntryFields(opened)
    val keyboardCrowded = rememberIsCompactHeight() && isPlatformImeVisible()
    var showErrors by rememberSaveable { mutableStateOf(false) }
    var saveSent by remember { mutableStateOf(false) }
    val errors = if (showErrors) unifiedCourseErrors(fields.form(), today) else emptySet()
    val announce = rememberAccessibilityAnnouncer()
    val readOnly = readOnlyMessage != null

    Dialog(onDismissRequest = actions.onDismissDiarySheet, properties = FullScreenSheetDialogProperties) {
        FullScreenSheetSystemBars()
        Surface(modifier = Modifier.fillMaxSize().testTag(UNIFIED_ENTRY_SHEET_TAG), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                if (!keyboardCrowded) UnifiedEntryTopBar(initialData.displayDate, personLabel, onClose = actions.onDismissDiarySheet)
                UnifiedEntryBody(
                    fields = fields,
                    markedLive = markedLive,
                    allSymptoms = allSymptoms,
                    medications = state.mergedMedications,
                    errors = errors,
                    readOnlyMessage = readOnlyMessage,
                    markEditable = !readOnly && !state.isSymptomTabReadOnly && dayShown
                )
                if (!readOnly) UnifiedSaveBar(errorLine = medicationErrorLine(errors, lang), enabled = !saveSent) save@{
                    if (saveSent) return@save
                    val request = UnifiedSaveRequest(initialData, opened, fields.form(), allSymptoms, state, today)
                    when (val result = saveUnifiedEntry(request, actions, onMarkRemoved)) {
                        is UnifiedSaveResult.Invalid -> {
                            showErrors = true
                            announce(medicationErrorLine(result.errors, lang))
                        }
                        UnifiedSaveResult.EntrySent -> saveSent = true
                        UnifiedSaveResult.Done -> {
                            saveSent = true
                            actions.onDismissDiarySheet()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.UnifiedEntryBody(
    fields: UnifiedEntryFields,
    markedLive: Boolean,
    allSymptoms: List<SymptomRecord>,
    medications: List<MedicationRecord>,
    errors: Set<MedicationCourseError>,
    readOnlyMessage: String?,
    markEditable: Boolean
) {
    val lang = LocalAppLanguage.current
    val enabled = readOnlyMessage == null
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        readOnlyMessage?.let { message ->
            Text(text = message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f))
        }
        MarkedDaySwitch(checked = fields.markedChoice.value ?: markedLive, enabled = markEditable) { fields.markedChoice.value = it }
        HorizontalDivider()
        UnifiedSymptomSection(allSymptoms, fields.symptoms, enabled)
        HorizontalDivider()
        UnifiedTimeSection(fields.timeSlot, fields.hour, enabled)
        HorizontalDivider()
        SectionLabel(AppStrings.get("entry.notes", lang))
        OutlinedTextField(
            value         = fields.notes.value,
            onValueChange = { fields.notes.value = it },
            keyboardOptions = TextInputKind.FREE_TEXT.keyboardOptions,
            readOnly      = !enabled,
            placeholder   = { Text(AppStrings.get("entry.notes_placeholder", lang)) },
            modifier      = Modifier.fillMaxWidth().height(100.dp),
            maxLines      = 5
        )
        HorizontalDivider()
        UnifiedCourseSection(medications, fields, errors, enabled)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnifiedEntryTopBar(displayDate: String, personLabel: String, onClose: () -> Unit) {
    val lang = LocalAppLanguage.current
    TopAppBar(
        modifier = Modifier.semantics { isTraversalGroup = true },
        title = {
            Column(modifier = Modifier.testTag(UNIFIED_TITLE_TAG).semantics(mergeDescendants = true) { heading(); traversalIndex = -1f }) {
                Text(text = AppStrings.get("diary.unified.title", lang), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text  = "${AppStrings.get("diary.entry_for", lang)} $personLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
                Text(text = displayDate, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f))
            }
        },
        actions = {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = AppStrings.get("entry.close", lang))
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
    )
}

@Composable
private fun MarkedDaySwitch(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val lang = LocalAppLanguage.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MIN_TOUCH_TARGET)
            .testTag(UNIFIED_MARKED_DAY_TAG)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .semantics { stateDescription = AppStrings.get(if (checked) "a11y.switch_on" else "a11y.switch_off", lang) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = Spacing.md)) {
            Text(
                text  = AppStrings.get("diary.unified.marked_day", lang),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text  = AppStrings.get("diary.unified.marked_day_hint", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun UnifiedSymptomSection(allSymptoms: List<SymptomRecord>, selected: MutableState<Map<Long, Int?>>, enabled: Boolean) {
    val lang = LocalAppLanguage.current
    SectionLabel(AppStrings.get("symptom.title", lang))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        allSymptoms.forEach { symptom ->
            val isSelected = symptom.id in selected.value
            FilterChip(
                selected = isSelected,
                border   = outlinedFilterChipBorder(selected = isSelected, enabled = enabled),
                enabled  = enabled,
                onClick  = {
                    selected.value = if (isSelected) selected.value - symptom.id else selected.value + (symptom.id to NEW_SYMPTOM_SEVERITY)
                },
                label    = {
                    Text("${symptom.icon} ${AppStrings.translateSymptomName(symptom.nameEt, lang)}", style = MaterialTheme.typography.labelMedium)
                },
                colors   = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
    if (selected.value.isNotEmpty()) {
        Text(
            text  = AppStrings.get("symptom.strength_heading", lang),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
        )
    }
    selected.value.forEach { (sid, severity) ->
        allSymptoms.find { it.id == sid }?.let { symptom ->
            UnifiedSymptomStrength(symptom, severity, enabled) { selected.value = selected.value + (sid to it) }
        }
    }
}

@Composable
private fun UnifiedSymptomStrength(symptom: SymptomRecord, severity: Int?, enabled: Boolean, onChange: (Int) -> Unit) {
    val lang = LocalAppLanguage.current
    val name = "${symptom.icon} ${AppStrings.translateSymptomName(symptom.nameEt, lang)}"
    val feelingText = severity?.let { "$it/5" } ?: AppStrings.get("symptom.not_rated", lang)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        Text(
            text     = name,
            style    = MaterialTheme.typography.bodySmall,
            color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
            modifier = Modifier.weight(0.4f)
        )
        ValueSlider(
            value         = (severity ?: NEW_SYMPTOM_SEVERITY).toFloat(),
            onValueChange = { onChange(it.toInt().coerceIn(1, 5)) },
            enabled       = enabled,
            valueRange    = 1f..5f,
            steps         = 3,
            modifier      = Modifier.weight(0.6f).semantics {
                contentDescription = name
                stateDescription   = feelingText
            }
        )
        Text(text = feelingText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
    }
}

@Composable
private fun UnifiedTimeSection(timeSlot: MutableState<TimeSlot>, hour: MutableState<Int?>, enabled: Boolean) {
    val lang = LocalAppLanguage.current
    SectionLabel(AppStrings.get("entry.time_period", lang))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TimeSlot.entries.forEach { slot ->
            FilterChip(
                selected = slot == timeSlot.value,
                border   = outlinedFilterChipBorder(selected = slot == timeSlot.value, enabled = enabled),
                enabled  = enabled,
                onClick  = {
                    timeSlot.value = slot
                    hour.value = hourFor(slot, hour.value)
                },
                label    = { Text(slot.label(lang), style = MaterialTheme.typography.labelMedium) },
                colors   = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
    if (timeSlot.value == TimeSlot.HOURLY) {
        val hourText = "${AppStrings.get("entry.hour_label", lang)}  ${hour.value ?: 0}:00"
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Text(text = hourText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(80.dp))
            ValueSlider(
                value         = (hour.value ?: 0).toFloat(),
                onValueChange = { hour.value = it.toInt() },
                enabled       = enabled,
                valueRange    = 0f..23f,
                steps         = 22,
                modifier      = Modifier.weight(1f).semantics { contentDescription = hourText }
            )
        }
    }
}

@Composable
private fun UnifiedCourseSection(
    medications: List<MedicationRecord>,
    fields: UnifiedEntryFields,
    errors: Set<MedicationCourseError>,
    enabled: Boolean
) {
    val lang = LocalAppLanguage.current
    val course = fields.course
    SectionLabel(AppStrings.get("med.picker.medication", lang), isError = MEDICATION in errors)
    Text(
        text  = AppStrings.get("diary.unified.course_hint", lang),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        medications.forEach { med ->
            val chipSelected = med.id == course.medicationId.value
            FilterChip(
                selected = chipSelected,
                border   = outlinedFilterChipBorder(selected = chipSelected, enabled = enabled),
                enabled  = enabled,
                onClick  = { course.medicationId.value = if (chipSelected) null else med.id },
                label    = {
                    Text(
                        "${med.icon.ifEmpty { med.category.icon }} ${AppStrings.translateMedicationName(med.name, lang, med.isCustom)}",
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                colors   = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = medicationCategoryColor(med.category, med.name).copy(alpha = 0.18f),
                    selectedLabelColor     = medicationCategoryColor(med.category, med.name)
                )
            )
        }
    }
    if (course.medicationId.value == null) return
    UnifiedDateField(
        value = course.startDisplay,
        fallback = course.startDisplay.value,
        label = AppStrings.get("med.picker.start_label", lang),
        pickerTitle = AppStrings.get("analysis.start_date", lang),
        error = START_DATE.takeIf { it in errors },
        enabled = enabled,
        tag = UNIFIED_START_FIELD_TAG
    )
    UnifiedDateField(
        value = course.endDisplay,
        fallback = course.startDisplay.value,
        label = AppStrings.get("med.picker.end_label", lang),
        pickerTitle = AppStrings.get("analysis.end_date", lang),
        error = errors.firstOrNull { it == END_DATE || it == END_BEFORE_START },
        enabled = enabled,
        tag = UNIFIED_END_FIELD_TAG
    )
}

@Composable
private fun UnifiedDateField(
    value: MutableState<String>,
    fallback: String,
    label: String,
    pickerTitle: String,
    error: MedicationCourseError?,
    enabled: Boolean,
    tag: String
) {
    val lang = LocalAppLanguage.current
    val today = DateUtils.today(LocalAppClock.current)
    var picking by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value          = value.value,
        onValueChange  = { value.value = it },
        keyboardOptions = TextInputKind.TYPED_DATE.keyboardOptions,
        keyboardActions = rememberDoneClearsFocus(),
        label          = { Text(label) },
        enabled        = enabled,
        singleLine     = true,
        isError        = error != null,
        modifier       = Modifier.fillMaxWidth().testTag(tag),
        textStyle      = MaterialTheme.typography.bodySmall,
        trailingIcon   = {
            IconButton(onClick = { picking = true }, enabled = enabled) {
                Icon(Icons.Default.DateRange, contentDescription = AppStrings.get("med.picker.pick_date", lang))
            }
        },
        supportingText = error?.let { found ->
            { Text(AppStrings.get(found.messageKey, lang), color = MaterialTheme.colorScheme.error) }
        }
    )
    if (picking && enabled) {
        DateInputDialog(
            title      = pickerTitle,
            initialIso = DateUtils.displayToIso(value.value) ?: DateUtils.displayToIso(fallback) ?: today,
            lang       = lang,
            onConfirm  = { iso ->
                value.value = DateUtils.isoToDisplay(iso)
                picking = false
            },
            onDismiss  = { picking = false }
        )
    }
}

@Composable
private fun UnifiedSaveBar(errorLine: String, enabled: Boolean, onSave: () -> Unit) {
    val lang = LocalAppLanguage.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text     = errorLine,
                style    = MaterialTheme.typography.bodySmall,
                color    = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f)
            )
            Button(enabled = enabled, onClick = onSave, modifier = Modifier.testTag(UNIFIED_SAVE_TAG), shape = MaterialTheme.shapes.small) {
                Text(AppStrings.get("entry.save", lang))
            }
        }
    }
}
