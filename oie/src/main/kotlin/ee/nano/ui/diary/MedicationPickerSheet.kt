package ee.nano.ui.diary

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.notification.MedicationReminderReceiver
import ee.nano.ui.common.DateInputDialog
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MedicationPickerSheet(
    medications:          List<MedicationRecord>,
    initialEntry:         MedicationEntry?  = null,
    initialDate:          String?           = null,
    targetPersonName:     String?           = null,
    onSave:               (MedicationEntry) -> Unit,
    onDelete:             ((MedicationEntry) -> Unit)? = null,
    onAddCustomMedication: (MedicationRecord) -> Unit,
    onDismiss:            () -> Unit
) {
    val lang  = LocalAppLanguage.current
    val state = rememberMedicationPickerState(medications, initialEntry, initialDate)
    val context = LocalContext.current
    val isLandscape = rememberIsLandscape()

    val errorRequesters = remember { MedicationEditorArea.entries.associateWith { BringIntoViewRequester() } }
    var failedSaves by rememberSaveable { mutableIntStateOf(0) }
    var announcedSave by rememberSaveable { mutableIntStateOf(0) }
    var announcedLine by rememberSaveable { mutableStateOf("") }
    val errorLine = medicationErrorLine(state.visibleErrors, lang)
    val view = LocalView.current
    LaunchedEffect(failedSaves) {
        if (failedSaves == 0) return@LaunchedEffect
        withFrameNanos { }
        firstErrorArea(state.visibleErrors)?.let { errorRequesters.getValue(it).bringIntoView() }
    }
    LaunchedEffect(failedSaves, errorLine) {
        if (failedSaves == 0 || errorLine.isEmpty()) return@LaunchedEffect
        if (announcedSave == failedSaves) {
            if (announcedLine == errorLine) return@LaunchedEffect
            delay(ERROR_EDIT_ANNOUNCE_DELAY_MS)
        }
        announcedSave = failedSaves
        announcedLine = errorLine
        view.announceForAccessibility(errorLine)
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> state.reminderEnabled.value = granted }

    if (state.showCustomMedicationDialog.value) {
        AddCustomMedicationDialog(
            onSave    = { med ->
                onAddCustomMedication(med)
                state.showCustomMedicationDialog.value = false
            },
            onDismiss = { state.showCustomMedicationDialog.value = false }
        )
    }

    if (state.showStartDatePicker.value) {
        DateInputDialog(
            title      = AppStrings.get("analysis.start_date", lang),
            initialIso = state.isoStart.ifEmpty { DateUtils.today() },
            lang       = lang,
            onConfirm  = { iso ->
                state.startDate.value = DateUtils.isoToDisplay(iso)
                if (state.isSingleDay.value) state.endDate.value = DateUtils.isoToDisplay(iso)
                state.showStartDatePicker.value = false
            },
            onDismiss  = { state.showStartDatePicker.value = false }
        )
    }
    if (state.showEndDatePicker.value) {
        DateInputDialog(
            title      = AppStrings.get("analysis.end_date", lang),
            initialIso = state.isoEnd ?: DateUtils.today(),
            lang       = lang,
            onConfirm  = { iso ->
                state.endDate.value = DateUtils.isoToDisplay(iso)
                state.showEndDatePicker.value = false
            },
            onDismiss  = { state.showEndDatePicker.value = false }
        )
    }

    if (state.showTimePicker.value) {
        ReminderTimePickerDialog(
            initialTime = state.reminderTime.value,
            onConfirm   = { time ->
                state.reminderTime.value = time
                state.showTimePicker.value = false
            },
            onDismiss   = { state.showTimePicker.value = false }
        )
    }

    if (state.showConfirmDelete.value && initialEntry != null && onDelete != null) {
        DeleteMedicationEntryDialog(
            entry       = initialEntry,
            medications = medications,
            onConfirm   = {
                state.showConfirmDelete.value = false
                onDelete(initialEntry)
            },
            onDismiss   = { state.showConfirmDelete.value = false }
        )
    }

    BackHandler(onBack = onDismiss)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color    = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            MedicationPickerTopBar(
                isLandscape      = isLandscape,
                isEdit           = initialEntry != null,
                targetPersonName = targetPersonName,
                onDismiss        = onDismiss
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isLandscape) 12.dp else 16.dp, vertical = if (isLandscape) 4.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (isLandscape) 8.dp else 16.dp)
            ) {
                MedicationSelectorSection(medications, state, errorRequesters.getValue(MedicationEditorArea.MEDICATION))

                PeriodSection(
                    state,
                    startRequester = errorRequesters.getValue(MedicationEditorArea.START_DATE),
                    endRequester   = errorRequesters.getValue(MedicationEditorArea.END_DATE)
                )

                StatusSection(state)

                if (state.isScheduleShown) {
                    ScheduleSection(state, errorRequesters.getValue(MedicationEditorArea.SCHEDULE))
                }

                if (!isPastCourseEnd(state.isoEnd)) {
                    ReminderSection(state, notifPermissionLauncher)
                }

                NotesSection(state, isLandscape)
            }

            MedicationPickerActionButtons(
                isLandscape = isLandscape,
                isEdit      = initialEntry != null && onDelete != null,
                errorLine   = errorLine,
                onDelete    = { state.showConfirmDelete.value = true },
                onSave      = {
                    if (state.errors.isNotEmpty()) {
                        state.showErrors.value = true
                        failedSaves++
                    } else {
                        val notificationsAvailable = medicationNotificationsAvailable(context)
                        val entry = MedicationEntry(
                            id                   = initialEntry?.id ?: 0L,
                            medicationId         = state.selectedMedicationId.value,
                            startDate            = state.isoStart,
                            endDate              = state.isoEnd,
                            status               = state.status.value,
                            notes                = state.dosage.value,
                            reminderEnabled      = reminderEnabledForSave(
                                requested = state.reminderEnabled.value,
                                notificationsAvailable = notificationsAvailable,
                                isPastCourse = isPastCourseEnd(state.isoEnd)
                            ),
                            reminderIntervalDays = state.reminderIntervalDays.value.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                            reminderTime         = MedicationReminderTime.normalize(state.reminderTime.value),
                            reminderType         = state.reminderType.value,
                            reminderWeekdays     = state.reminderWeekdays.value.sorted().joinToString(","),
                            targetUid            = initialEntry?.targetUid,
                            remoteId             = initialEntry?.remoteId
                        )
                        onSave(entry)
                    }
                }
            )
        }
    }
}

@Composable
private fun MedicationPickerTopBar(
    isLandscape:      Boolean,
    isEdit:           Boolean,
    targetPersonName: String?,
    onDismiss:        () -> Unit
) {
    val lang = LocalAppLanguage.current
    val title = if (isEdit) AppStrings.get("med.picker.edit_title", lang)
                else AppStrings.get("med.picker.add_title", lang)

    if (isLandscape) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = AppStrings.get("action.close", lang))
            }
            Spacer(Modifier.width(8.dp))
            Column {
                Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                targetPersonName?.let {
                    Text(
                        text  = "${AppStrings.get("diary.entry_for", lang)} $it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                }
            }
        }
    } else {
        @OptIn(ExperimentalMaterial3Api::class)
        TopAppBar(
            title = {
                Column {
                    Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    targetPersonName?.let {
                        Text(
                            text  = "${AppStrings.get("diary.entry_for", lang)} $it",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                        )
                    }
                }
            },
            navigationIcon = {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = AppStrings.get("action.close", lang))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicationSelectorSection(
    medications: List<MedicationRecord>,
    state:       MedicationPickerState,
    requester:   BringIntoViewRequester
) {
    val lang = LocalAppLanguage.current
    SectionLabel(
        AppStrings.get("med.picker.medication", lang),
        isError = MedicationCourseError.MEDICATION in state.visibleErrors
    )
    Column(
        modifier            = Modifier.bringIntoViewRequester(requester),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        medications.forEach { med ->
            val displayName = AppStrings.translateMedicationName(med.name, lang, med.isCustom)
            FilterChip(
                selected = med.id == state.selectedMedicationId.value,
                onClick  = { state.selectedMedicationId.value = med.id },
                label    = {
                    Text(
                        "${med.icon.ifEmpty { med.category.icon }} $displayName",
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 11.sp
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = medicationCategoryColor(med.category, med.name).copy(alpha = 0.18f),
                    selectedLabelColor     = medicationCategoryColor(med.category, med.name)
                )
            )
        }
        OutlinedButton(
            onClick      = { state.showCustomMedicationDialog.value = true },
            modifier     = Modifier.height(32.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Icon(Icons.Default.Add, null, Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(AppStrings.get("med.picker.add_new", lang), style = MaterialTheme.typography.labelSmall)
        }
    }
    FieldError(state, MedicationCourseError.MEDICATION)
    }
}

@Composable
private fun PeriodSection(
    state:          MedicationPickerState,
    startRequester: BringIntoViewRequester,
    endRequester:   BringIntoViewRequester
) {
    val lang = LocalAppLanguage.current
    val today = remember { DateUtils.today() }

    SectionLabel(AppStrings.get("med.picker.period", lang))

    Row(
        modifier          = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text  = AppStrings.get("med.picker.single_day", lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
        )
        Switch(
            checked         = state.isSingleDay.value,
            onCheckedChange = { on ->
                state.isSingleDay.value = on
                if (on) {
                    state.endDate.value = state.startDate.value
                    val isoStart = DateUtils.displayToIso(state.startDate.value) ?: ""
                    state.status.value = when {
                        isoStart < today -> MedicationStatus.COMPLETED
                        isoStart > today -> MedicationStatus.PLANNED
                        else             -> MedicationStatus.ACTIVE
                    }
                } else {
                    state.endDate.value = null
                }
            }
        )
    }

    OutlinedTextField(
        value         = state.startDate.value,
        onValueChange = { v ->
            state.startDate.value = v
            if (state.isSingleDay.value) state.endDate.value = v
        },
        label         = { Text(AppStrings.get("med.picker.start_label", lang)) },
        modifier      = Modifier.fillMaxWidth().bringIntoViewRequester(startRequester),
        singleLine    = true,
        textStyle     = MaterialTheme.typography.bodySmall,
        isError       = MedicationCourseError.START_DATE in state.visibleErrors ||
            (state.startDate.value.isNotBlank() && !state.startDate.value.matches(Regex("\\d{2}\\.\\d{2}\\.\\d{4}"))),
        trailingIcon  = {
            IconButton(onClick = { state.showStartDatePicker.value = true }) {
                Icon(Icons.Default.DateRange, contentDescription = AppStrings.get("med.picker.pick_date", lang))
            }
        },
        supportingText = if (MedicationCourseError.START_DATE in state.visibleErrors) {
            { FieldErrorText(MedicationCourseError.START_DATE) }
        } else if (state.startDate.value.matches(Regex("\\d{2}\\.\\d{2}\\.\\d{4}"))) {
            { Text(
                DateUtils.displayToIso(state.startDate.value)?.let { DateUtils.formatDisplayDate(it, lang) } ?: state.startDate.value,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
            ) }
        } else null
    )

    if (!state.isSingleDay.value) {
        val endError = state.visibleErrors.firstOrNull {
            it == MedicationCourseError.END_DATE || it == MedicationCourseError.END_BEFORE_START
        }
        OutlinedTextField(
            value         = state.endDate.value ?: "",
            onValueChange = { state.endDate.value = it.ifBlank { null } },
            label         = { Text(AppStrings.get("med.picker.end_label", lang)) },
            modifier      = Modifier.fillMaxWidth().bringIntoViewRequester(endRequester),
            singleLine    = true,
            textStyle     = MaterialTheme.typography.bodySmall,
            isError       = endError != null ||
                (!state.endDate.value.isNullOrBlank() && state.endDate.value?.matches(Regex("\\d{2}\\.\\d{2}\\.\\d{4}")) == false),
            trailingIcon  = {
                IconButton(onClick = { state.showEndDatePicker.value = true }) {
                    Icon(Icons.Default.DateRange, contentDescription = AppStrings.get("med.picker.pick_date", lang))
                }
            },
            supportingText = if (endError != null) {
                { FieldErrorText(endError) }
            } else if (state.endDate.value?.matches(Regex("\\d{2}\\.\\d{2}\\.\\d{4}")) == true) {
                { Text(
                    state.endDate.value?.let { DateUtils.displayToIso(it)?.let { iso -> DateUtils.formatDisplayDate(iso, lang) } } ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                ) }
            } else null
        )
    }
}

@Composable
private fun StatusSection(state: MedicationPickerState) {
    val lang = LocalAppLanguage.current
    val today = remember { DateUtils.today() }

    SectionLabel(AppStrings.get("med.picker.status", lang))

    val isPast = isPastCourseEnd(state.isoEnd)
    val isFuture = state.isoStart > today

    val forcedStatus = when {
        isPast   -> MedicationStatus.COMPLETED
        isFuture -> MedicationStatus.PLANNED
        else     -> null
    }

    if (forcedStatus != null && state.status.value != forcedStatus) {
        state.status.value = forcedStatus
    }

    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        MedicationStatus.entries.forEachIndexed { idx, s ->
            val enabled = when (forcedStatus) {
                MedicationStatus.COMPLETED -> s == MedicationStatus.COMPLETED
                MedicationStatus.PLANNED   -> s == MedicationStatus.PLANNED
                else -> true
            }
            SegmentedButton(
                selected = s == state.status.value,
                onClick  = { if (enabled) state.status.value = s },
                shape    = SegmentedButtonDefaults.itemShape(idx, MedicationStatus.entries.size),
                icon     = {},
                enabled  = enabled
            ) {
                Text(s.label(lang), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleSection(state: MedicationPickerState, requester: BringIntoViewRequester) {
    val lang = LocalAppLanguage.current
    SectionLabel(AppStrings.get("med.picker.schedule", lang))
    Column(
        modifier            = Modifier.bringIntoViewRequester(requester),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text  = AppStrings.get("med.picker.frequency", lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ReminderType.entries.forEach { type ->
                FilterChip(
                    selected = type == state.reminderType.value,
                    onClick  = {
                        if (type == ReminderType.DAYS && type != state.reminderType.value &&
                            state.reminderIntervalDays.value !in DAYS_INTERVAL_CHOICES.map { it.toString() }
                        ) {
                            state.reminderIntervalDays.value = "1"
                        }
                        state.reminderType.value = type
                    },
                    label    = { Text(type.label(lang), style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        if (state.reminderType.value == ReminderType.DAYS) {
            val intervals = DAYS_INTERVAL_CHOICES
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                intervals.forEach { n ->
                    val label = when {
                        n == 1 -> AppStrings.get("med.picker.freq_daily", lang)
                        n == 2 -> AppStrings.get("med.picker.freq_every_2nd", lang)
                        else -> AppStrings.get("med.picker.freq_every_n", lang).replace("{n}", n.toString())
                    }
                    FilterChip(
                        selected = state.reminderIntervalDays.value == n.toString(),
                        onClick = { state.reminderIntervalDays.value = n.toString() },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            FieldError(state, MedicationCourseError.INTERVAL)
        }

        if (state.reminderType.value == ReminderType.WEEKDAYS || state.reminderType.value == ReminderType.WEEKLY) {
            val weekdayLabels = AppStrings.weekdays(lang)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                weekdayLabels.forEachIndexed { idx, label ->
                    val dayNum  = idx + 1
                    val selected = dayNum in state.reminderWeekdays.value
                    FilterChip(
                        selected = selected,
                        onClick  = {
                            state.reminderWeekdays.value = if (selected)
                                state.reminderWeekdays.value - dayNum
                            else {
                                if (state.reminderType.value == ReminderType.WEEKLY) setOf(dayNum)
                                else state.reminderWeekdays.value + dayNum
                            }
                        },
                        label    = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            FieldError(state, MedicationCourseError.WEEKDAY)
        }

        if (state.reminderType.value == ReminderType.MONTHLY) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text  = AppStrings.get("med.picker.monthly_day", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    (1..31).forEach { d ->
                        FilterChip(
                            selected = state.reminderIntervalDays.value == d.toString(),
                            onClick  = { state.reminderIntervalDays.value = d.toString() },
                            label    = { Text(d.toString(), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.width(44.dp)
                        )
                    }
                }
                FieldError(state, MedicationCourseError.MONTH_DAY)
            }
        }
    }
}

@Composable
private fun ReminderSection(
    state: MedicationPickerState,
    notifPermissionLauncher: ActivityResultLauncher<String>
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current

    SectionLabel(AppStrings.get("med.picker.reminder", lang))
    Row(
        modifier          = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text  = AppStrings.get("med.picker.enable_reminder", lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
        )
        Switch(
            checked         = state.reminderEnabled.value,
            onCheckedChange = { enabled ->
                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        state.reminderEnabled.value = true
                    }
                } else {
                    state.reminderEnabled.value = enabled
                }
            }
        )
    }
    if (state.reminderEnabled.value) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(ButtonDefaults.outlinedShape)
                .border(ButtonDefaults.outlinedButtonBorder(enabled = true), ButtonDefaults.outlinedShape)
                .clickable(
                    role         = Role.Button,
                    onClickLabel = AppStrings.get("med.picker.pick_time", lang)
                ) { state.showTimePicker.value = true }
                .padding(ButtonDefaults.ContentPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val contentColor = MaterialTheme.colorScheme.primary
            Icon(Icons.Default.Schedule, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "${AppStrings.get("med.picker.time_label", lang)}: ${state.reminderTime.value}",
                style    = MaterialTheme.typography.labelLarge,
                color    = contentColor,
                modifier = Modifier.weight(1f)
            )
        }
    }

    val summaryText = formatReminderSummary(state, lang)
    Text(
        text  = summaryText,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    )
}

@Composable
private fun NotesSection(state: MedicationPickerState, isLandscape: Boolean) {
    val lang = LocalAppLanguage.current
    SectionLabel(AppStrings.get("med.picker.notes", lang))
    OutlinedTextField(
        value         = state.dosage.value,
        onValueChange = { state.dosage.value = it },
        placeholder   = { Text(AppStrings.get("med.picker.notes_placeholder", lang)) },
        modifier      = Modifier.fillMaxWidth().height(if (isLandscape) 56.dp else 80.dp),
        maxLines      = 3
    )
}

@Composable
private fun MedicationPickerActionButtons(
    isLandscape: Boolean,
    isEdit:      Boolean,
    errorLine:   String,
    onDelete:    () -> Unit,
    onSave:      () -> Unit
) {
    val lang = LocalAppLanguage.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = if (isLandscape) 12.dp else 16.dp, vertical = if (isLandscape) 4.dp else 12.dp)
    ) {
        if (errorLine.isNotEmpty()) {
            Text(
                text     = errorLine,
                style    = MaterialTheme.typography.labelMedium,
                color    = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
            )
        }
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment     = Alignment.CenterVertically
        ) {
            if (isEdit) {
                OutlinedButton(
                    onClick = onDelete,
                    colors  = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(AppStrings.get("action.delete", lang))
                }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = onSave) { Text(AppStrings.get("action.save", lang)) }
        }
    }
}

@Composable
private fun DeleteMedicationEntryDialog(
    entry:       MedicationEntry,
    medications: List<MedicationRecord>,
    onConfirm:   () -> Unit,
    onDismiss:   () -> Unit
) {
    val lang = LocalAppLanguage.current
    val deleteRecord    = medications.firstOrNull { it.id == entry.medicationId }
    val deleteName      = deleteRecord?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
        ?: AppStrings.get("med.unknown", lang)
    val deleteDateRange = buildString {
        append(DateUtils.isoToDisplay(entry.startDate))
        if (entry.endDate != null) append(" – ${DateUtils.isoToDisplay(entry.endDate)}")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title            = { Text(AppStrings.get("med.delete_course_title", lang)) },
        text             = { Text("$deleteName\n$deleteDateRange") },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text(AppStrings.get("action.delete", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}

private val DAYS_INTERVAL_CHOICES = listOf(1, 2, 3, 7)

private const val ERROR_EDIT_ANNOUNCE_DELAY_MS = 700L

@Composable
private fun FieldError(state: MedicationPickerState, error: MedicationCourseError) {
    if (error in state.visibleErrors) FieldErrorText(error)
}

@Composable
private fun FieldErrorText(error: MedicationCourseError) {
    Text(
        text  = AppStrings.get(error.messageKey, LocalAppLanguage.current),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.error
    )
}

private fun formatReminderSummary(state: MedicationPickerState, lang: AppLanguage): String {
    val atTime = AppStrings.get("med.picker.at_time", lang)
    return if (state.isSingleDay.value) {
        val timeStr = if (state.reminderEnabled.value) " $atTime ${state.reminderTime.value}" else ""
        "${AppStrings.get("med.picker.single_day", lang)}$timeStr"
    } else {
        val freqText = when (state.reminderType.value) {
            ReminderType.DAYS -> {
                val n = state.reminderIntervalDays.value.toIntOrNull() ?: 1
                when {
                    n == 1 -> AppStrings.get("med.picker.freq_daily", lang)
                    n == 2 -> AppStrings.get("med.picker.freq_every_2nd", lang)
                    else -> AppStrings.get("med.picker.freq_every_n", lang).replace("{n}", n.toString())
                }
            }
            ReminderType.WEEKLY, ReminderType.WEEKDAYS -> {
                val labels = AppStrings.weekdays(lang)
                val sel = state.reminderWeekdays.value.sorted()
                    .mapNotNull { labels.getOrNull(it - 1) }
                    .joinToString(", ")
                if (sel.isEmpty()) AppStrings.get("med.picker.select_weekdays", lang)
                else sel
            }
            ReminderType.MONTHLY -> {
                val d = state.reminderIntervalDays.value.toIntOrNull() ?: 1
                "${AppStrings.get("med.picker.monthly_day", lang)} $d"
            }
        }
        val timeStr = if (state.reminderEnabled.value) " $atTime ${state.reminderTime.value}" else ""
        "$freqText$timeStr"
    }
}

private fun medicationNotificationsAvailable(context: Context): Boolean {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    val channel = manager.getNotificationChannel(MedicationReminderReceiver.CHANNEL_ID)
    return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
}

internal fun reminderEnabledForSave(
    requested: Boolean,
    notificationsAvailable: Boolean,
    isPastCourse: Boolean
): Boolean = requested && !isPastCourse
