package ee.nano.ui.diary

import ee.nano.ui.common.PlatformBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.MedicationStatus.ACTIVE
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.ReminderType.DAYS
import ee.nano.domain.enum.ReminderType.MONTHLY
import ee.nano.domain.enum.ReminderType.WEEKDAYS
import ee.nano.domain.enum.ReminderType.WEEKLY
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.ui.common.DateInputDialog
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.ui.common.TextInputKind
import ee.nano.ui.common.rememberDoneClearsFocus
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.diary.ReminderSwitchOnAction.REQUEST_PERMISSION
import ee.nano.ui.diary.ReminderSwitchOnAction.SHOW_RATIONALE
import ee.nano.ui.diary.ReminderSwitchOnAction.TURN_ON
import ee.nano.ui.common.rememberAccessibilityAnnouncer
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import kotlinx.coroutines.delay
import ee.nano.ui.theme.MedicationGrey
import ee.nano.ui.theme.Spacing
import ee.nano.ui.common.outlinedFilterChipBorder

@Composable
fun MedicationPickerSheet(
    medications:          List<MedicationRecord>,
    initialEntry:         MedicationEntry?  = null,
    initialDate:          String?           = null,
    initialSingleDay:     Boolean           = false,
    targetPersonName:     String?           = null,
    onSave:               (MedicationEntry) -> Unit,
    onDelete:             ((MedicationEntry) -> Unit)? = null,
    onAddCustomMedication: (MedicationRecord) -> Unit,
    onDismiss:            () -> Unit
) {
    val lang  = LocalAppLanguage.current
    val state = rememberMedicationPickerState(initialEntry, initialDate, initialSingleDay)
    FollowSavedCompletion(state, initialEntry)
    val compactHeight = rememberIsCompactHeight()

    val errorRequesters = remember { MedicationEditorArea.entries.associateWith { BringIntoViewRequester() } }
    var failedSaves by rememberSaveable { mutableIntStateOf(0) }
    var saveSent by remember { mutableStateOf(false) }
    var announcedSave by rememberSaveable { mutableIntStateOf(0) }
    var announcedLine by rememberSaveable { mutableStateOf("") }
    val errorLine = medicationErrorLine(state.visibleErrors, lang)
    val announceForAccessibility = rememberAccessibilityAnnouncer()
    LaunchedEffect(failedSaves) {
        if (failedSaves == 0) return@LaunchedEffect
        awaitErrorTextsMeasured()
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
        announceForAccessibility(errorLine)
    }

    val notificationPermission = rememberNotificationPermissionState()
    var showNotificationRationale by rememberSaveable { mutableStateOf(false) }
    val launchNotificationPermission = rememberNotificationPermissionRequester { granted ->
        if (notificationPermission.onRequestResult(granted)) state.reminderEnabled.value = true
    }
    val requestNotificationPermission = {
        notificationPermission.beforeRequest()
        launchNotificationPermission()
    }
    val openNotificationSettings = rememberNotificationSettingsOpener()
    val openAlarmSettings = rememberExactAlarmSettingsOpener()

    if (showNotificationRationale) {
        NotificationRationaleDialog(
            onContinue = {
                showNotificationRationale = false
                requestNotificationPermission()
            },
            onDismiss = { showNotificationRationale = false }
        )
    }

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
            initialIso = state.isoStart.ifEmpty { state.today() },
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
            initialIso = state.isoEnd ?: state.today(),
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

    PlatformBackHandler(onBack = onDismiss)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color    = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            MedicationPickerTopBar(
                compactHeight    = compactHeight,
                isEdit           = initialEntry != null,
                targetPersonName = targetPersonName,
                authorUid        = initialEntry?.authorUid,
                onDismiss        = onDismiss
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (compactHeight) 12.dp else 16.dp, vertical = if (compactHeight) 4.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 8.dp else 16.dp)
            ) {
                TodayDoseSection(initialEntry, medications)

                MedicationSelectorSection(medications, state, errorRequesters.getValue(MedicationEditorArea.MEDICATION))

                PeriodSection(
                    state,
                    startRequester = errorRequesters.getValue(MedicationEditorArea.START_DATE),
                    endRequester   = errorRequesters.getValue(MedicationEditorArea.END_DATE)
                )

                StatusSection(state, medications, doseTaken = isTakenToday(initialEntry))

                if (state.isScheduleShown) {
                    ScheduleSection(state, errorRequesters.getValue(MedicationEditorArea.SCHEDULE))
                }

                if (!isPastCourseEnd(state.isoEnd, state.today())) {
                    ReminderSection(
                        state                      = state,
                        permission                 = notificationPermission,
                        onRequestPermission        = requestNotificationPermission,
                        onShowRationale            = { showNotificationRationale = true },
                        onOpenNotificationSettings = openNotificationSettings,
                        onOpenAlarmSettings        = openAlarmSettings
                    )
                }

                NotesSection(state, compactHeight)
            }

            MedicationPickerActionButtons(
                compactHeight = compactHeight,
                isEdit      = initialEntry != null && onDelete != null,
                errorLine   = errorLine,
                onDelete    = { state.showConfirmDelete.value = true },
                onSave      = save@{
                    if (saveSent) return@save
                    if (state.errors.isNotEmpty()) {
                        state.showErrors.value = true
                        failedSaves++
                    } else {
                        val entry = MedicationCourseEntry.build(state.courseInput(), initialEntry, state.today())
                        saveSent = true
                        onSave(entry)
                    }
                }
            )
        }
    }
}

@Composable
private fun MedicationPickerTopBar(
    compactHeight:    Boolean,
    isEdit:           Boolean,
    targetPersonName: String?,
    authorUid:        String?,
    onDismiss:        () -> Unit
) {
    val lang = LocalAppLanguage.current
    val title = if (isEdit) AppStrings.get("med.picker.edit_title", lang)
                else AppStrings.get("med.picker.add_title", lang)

    if (compactHeight) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(start = Spacing.md, end = Spacing.xs, top = Spacing.xxs, bottom = Spacing.xxs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                targetPersonName?.let {
                    Text(
                        text  = "${AppStrings.get("diary.entry_for", lang)} $it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                }
                EntryAuthorLine(authorUid)
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = AppStrings.get("action.close", lang))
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
                    EntryAuthorLine(authorUid)
                }
            },
            actions = {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = AppStrings.get("action.close", lang))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
        )
    }
}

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
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
            onClick      = { state.showCustomMedicationDialog.value = true },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            shape = MaterialTheme.shapes.small
        ) {
            Icon(Icons.Default.Add, null, Modifier.size(14.dp))
            Spacer(Modifier.width(Spacing.xs))
            Text(AppStrings.get("med.picker.add_new", lang), style = MaterialTheme.typography.labelSmall)
        }
        medications.forEach { med ->
            val displayName = AppStrings.translateMedicationName(med.name, lang, med.isCustom)
            val chipSelected = med.id == state.selectedMedicationId.value
            FilterChip(
                selected = chipSelected,
                border = outlinedFilterChipBorder(selected = chipSelected),
                onClick  = { state.selectedMedicationId.value = med.id },
                label    = {
                    Text(
                        "${med.icon.ifEmpty { med.category.icon }} $displayName",
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = medicationCategoryColor(med.category, med.name).copy(alpha = 0.18f),
                    selectedLabelColor     = medicationCategoryColor(med.category, med.name)
                )
            )
        }
    }
    if (state.selectedMedicationId.value == NO_MEDICATION_CHOSEN && MedicationCourseError.MEDICATION !in state.visibleErrors) {
        Text(
            text  = AppStrings.get("med.picker.choose_medication", lang),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
        )
    }
    FieldError(state, MedicationCourseError.MEDICATION)
    }
}

@Composable
internal fun SingleDayRow(state: MedicationPickerState, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    val today = state.today()
    SwitchRow(AppStrings.get("med.picker.single_day", lang), state.isSingleDay.value, modifier) { on ->
        state.isSingleDay.value = on
        if (on) {
            state.endDate.value = state.startDate.value
            state.status.value = state.dateStatus(today)
        } else {
            state.endDate.value = null
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, modifier: Modifier = Modifier, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier          = modifier
            .fillMaxWidth()
            .heightIn(min = MIN_TOUCH_TARGET)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text  = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
        )
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun PeriodSection(
    state:          MedicationPickerState,
    startRequester: BringIntoViewRequester,
    endRequester:   BringIntoViewRequester
) {
    val lang = LocalAppLanguage.current

    SectionLabel(AppStrings.get("med.picker.period", lang))

    SingleDayRow(state)

    OutlinedTextField(
        value         = state.startDate.value,
        onValueChange = { v ->
            state.startDate.value = v
            if (state.isSingleDay.value) state.endDate.value = v
        },
        keyboardOptions = TextInputKind.TYPED_DATE.keyboardOptions,
        keyboardActions = rememberDoneClearsFocus(),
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
                DateUtils.displayToIso(state.startDate.value)?.let { DateUtils.isoToDisplay(it) } ?: state.startDate.value,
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
            keyboardOptions = TextInputKind.TYPED_DATE.keyboardOptions,
            keyboardActions = rememberDoneClearsFocus(),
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
                    state.endDate.value?.let { DateUtils.displayToIso(it)?.let { iso -> DateUtils.isoToDisplay(iso) } } ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                ) }
            } else null
        )
    }
}

@Composable
private fun StatusSection(state: MedicationPickerState, medications: List<MedicationRecord>, doseTaken: Boolean) {
    val lang = LocalAppLanguage.current
    val today = state.today()

    val forcedStatus = state.dateStatus(today).takeIf { it != ACTIVE }
    var lastForced by rememberSaveable { mutableStateOf(forcedStatus?.name) }
    if (forcedStatus?.name != lastForced) {
        if (forcedStatus == null) state.status.value = ACTIVE
        lastForced = forcedStatus?.name
    }

    if (forcedStatus != null && state.status.value != forcedStatus) {
        state.status.value = forcedStatus
    }

    val record = medications.firstOrNull { it.id == state.selectedMedicationId.value }
    val color = record?.let { medicationCategoryColor(it.category, it.name) } ?: MedicationGrey
    MedicationStatusLine(
        status      = state.statusToSave(today),
        color       = color,
        reasonKey   = state.statusReasonKey(today, doseTaken),
        lang        = lang
    )
    when {
        state.canEndToday(today) -> StatusActionButton(AppStrings.get("med.picker.end_today", lang)) { state.endToday(today) }
        state.canResume(today) -> StatusActionButton(AppStrings.get("med.picker.resume", lang)) { state.resume() }
    }
}

@Composable
internal fun MedicationStatusLine(
    status:      MedicationStatus,
    color:       Color,
    reasonKey:   String,
    lang:        AppLanguage,
    modifier:    Modifier = Modifier
) {
    Column(
        modifier            = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        SectionLabel(AppStrings.get("med.picker.status", lang))
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            MedicationStatusBadge(status, color, lang, Modifier.testTag(MEDICATION_STATUS_BADGE_TAG))
            Text(
                text  = AppStrings.get(reasonKey, lang),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
            )
        }
    }
}

@Composable
private fun StatusActionButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, shape = MaterialTheme.shapes.small) {
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

internal const val MEDICATION_STATUS_BADGE_TAG = "medication-status-badge"

@Composable
private fun ScheduleSection(state: MedicationPickerState, requester: BringIntoViewRequester) {
    val lang = LocalAppLanguage.current
    SectionLabel(AppStrings.get("med.picker.schedule", lang))
    Column(
        modifier            = Modifier.bringIntoViewRequester(requester),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        Text(
            text  = AppStrings.get("med.picker.frequency", lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.fillMaxWidth()) {
            ReminderType.entries.forEach { type ->
                val chipSelected = type == state.reminderType.value
                FilterChip(
                    selected = chipSelected,
                    border = outlinedFilterChipBorder(selected = chipSelected),
                    onClick  = {
                        if (type == DAYS && type != state.reminderType.value &&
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

        if (state.reminderType.value == DAYS) {
            val intervals = DAYS_INTERVAL_CHOICES
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.fillMaxWidth()) {
                intervals.forEach { n ->
                    val label = when {
                        n == 1 -> AppStrings.get("med.picker.freq_daily", lang)
                        n == 2 -> AppStrings.get("med.picker.freq_every_2nd", lang)
                        else -> AppStrings.getPlural("med.picker.freq_every_n", n, lang).replace("{n}", n.toString())
                    }
                    val chipSelected = state.reminderIntervalDays.value == n.toString()
                    FilterChip(
                        selected = chipSelected,
                        border = outlinedFilterChipBorder(selected = chipSelected),
                        onClick = { state.reminderIntervalDays.value = n.toString() },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            FieldError(state, MedicationCourseError.INTERVAL)
        }

        if (state.reminderType.value == WEEKDAYS || state.reminderType.value == WEEKLY) {
            val weekdayLabels = AppStrings.weekdays(lang)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                weekdayLabels.forEachIndexed { idx, label ->
                    val dayNum  = idx + 1
                    val selected = dayNum in state.reminderWeekdays.value
                    FilterChip(
                        selected = selected,
                        border = outlinedFilterChipBorder(selected = selected),
                        onClick  = {
                            state.reminderWeekdays.value = if (selected)
                                state.reminderWeekdays.value - dayNum
                            else {
                                if (state.reminderType.value == WEEKLY) setOf(dayNum)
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

        if (state.reminderType.value == MONTHLY) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text  = AppStrings.get("med.picker.monthly_day", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    (1..31).forEach { d ->
                        val chipSelected = state.reminderIntervalDays.value == d.toString()
                        FilterChip(
                            selected = chipSelected,
                            border = outlinedFilterChipBorder(selected = chipSelected),
                            onClick  = { state.reminderIntervalDays.value = d.toString() },
                            label    = { Text(d.toString(), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.width(MIN_TOUCH_TARGET)
                        )
                    }
                }
                FieldError(state, MedicationCourseError.MONTH_DAY)
            }
        }
    }
}

@Composable
internal fun ReminderSection(
    state:                      MedicationPickerState,
    permission:                 NotificationPermissionState,
    onRequestPermission:        () -> Unit,
    onShowRationale:            () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenAlarmSettings:        () -> Unit
) {
    val lang = LocalAppLanguage.current

    SectionLabel(AppStrings.get("med.picker.reminder", lang))
    SwitchRow(AppStrings.get("med.picker.enable_reminder", lang), state.reminderEnabled.value) { enabled ->
        if (!enabled) {
            state.reminderEnabled.value = false
        } else {
            turnReminderOn(state, permission, onRequestPermission, onShowRationale)
        }
    }
    ReminderPermissionRows(state, permission, onRequestPermission, onShowRationale, onOpenNotificationSettings, onOpenAlarmSettings)
    if (state.reminderEnabled.value) {
        TimePickerButton(
            text       = "${AppStrings.get("med.picker.time_label", lang)}: ${state.reminderTime.value}",
            clickLabel = AppStrings.get("med.picker.pick_time", lang)
        ) { state.showTimePicker.value = true }
    }

    val summaryText = formatReminderSummary(state, lang)
    Text(
        text  = summaryText,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    )
}

@Composable
private fun NotesSection(state: MedicationPickerState, compactHeight: Boolean) {
    val lang = LocalAppLanguage.current
    SectionLabel(AppStrings.get("med.picker.notes", lang))
    OutlinedTextField(
        value         = state.dosage.value,
        onValueChange = { state.dosage.value = it },
        keyboardOptions = TextInputKind.FREE_TEXT.keyboardOptions,
        placeholder   = { Text(AppStrings.get("med.picker.notes_placeholder", lang)) },
        modifier      = Modifier.fillMaxWidth().height(if (compactHeight) 56.dp else 80.dp),
        maxLines      = 3
    )
}

@Composable
private fun MedicationPickerActionButtons(
    compactHeight: Boolean,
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
            .padding(horizontal = if (compactHeight) 12.dp else 16.dp, vertical = if (compactHeight) 4.dp else 12.dp)
    ) {
        if (errorLine.isNotEmpty()) {
            Text(
                text     = errorLine,
                style    = MaterialTheme.typography.labelMedium,
                color    = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = Spacing.xs)
            )
        }
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment     = Alignment.CenterVertically
        ) {
            if (isEdit) {
                OutlinedButton(
                    onClick = onDelete,
                    colors  = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    shape = MaterialTheme.shapes.small
                ) {
                    Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.xs))
                    Text(AppStrings.get("action.delete", lang))
                }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = onSave, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("action.save", lang)) }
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
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                shape = MaterialTheme.shapes.small
            ) { Text(AppStrings.get("action.delete", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}

private fun turnReminderOn(
    state:               MedicationPickerState,
    permission:          NotificationPermissionState,
    onRequestPermission: () -> Unit,
    onShowRationale:     () -> Unit
) {
    permission.refresh()
    when (reminderSwitchOnAction(permission.status)) {
        TURN_ON            -> state.reminderEnabled.value = true
        REQUEST_PERMISSION -> onRequestPermission()
        SHOW_RATIONALE     -> onShowRationale()
    }
}

@Composable
private fun ReminderPermissionRows(
    state:                      MedicationPickerState,
    permission:                 NotificationPermissionState,
    onRequestPermission:        () -> Unit,
    onShowRationale:            () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenAlarmSettings:        () -> Unit
) {
    val lang = LocalAppLanguage.current
    val platform = permission.platform
    if (showNotificationsOffRow(state.reminderEnabled.value, permission.status, platform.notificationsAvailable)) {
        val askAction = notificationsOffRowAction(permission.status)
        ReminderHintRow(
            text        = AppStrings.get("med.picker.notifications_off", lang),
            actionLabel = AppStrings.get(
                if (askAction == null) "med.picker.open_notification_settings" else "med.picker.allow_notifications", lang
            ),
            isWarning   = true,
            onAction    = when (askAction) {
                REQUEST_PERMISSION -> onRequestPermission
                SHOW_RATIONALE     -> onShowRationale
                else                                      -> onOpenNotificationSettings
            }
        )
    }
    if (showExactAlarmHint(state.reminderEnabled.value, platform.exactAlarmsAllowed)) {
        ReminderHintRow(
            text        = AppStrings.get("med.picker.exact_alarms_off", lang),
            actionLabel = AppStrings.get("med.picker.open_alarm_settings", lang),
            isWarning   = false,
            onAction    = onOpenAlarmSettings
        )
    }
}

@Composable
private fun ReminderHintRow(text: String, actionLabel: String, isWarning: Boolean, onAction: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text  = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (isWarning) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onAction, shape = MaterialTheme.shapes.small) { Text(actionLabel) }
    }
}

@Composable
internal fun NotificationRationaleDialog(onContinue: () -> Unit, onDismiss: () -> Unit) {
    val lang = LocalAppLanguage.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title            = { Text(AppStrings.get("med.picker.notif_rationale_title", lang)) },
        text             = { Text(AppStrings.get("med.picker.notif_rationale_text", lang)) },
        confirmButton = {
            TextButton(onClick = onContinue, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("med.picker.notif_rationale_continue", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("med.picker.notif_rationale_not_now", lang)) }
        }
    )
}

private val DAYS_INTERVAL_CHOICES = listOf(1, 2, 3, 7)

private const val ERROR_EDIT_ANNOUNCE_DELAY_MS = 700L

private suspend fun awaitErrorTextsMeasured() {
    withFrameNanos { }
}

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
            DAYS -> {
                val n = state.reminderIntervalDays.value.toIntOrNull() ?: 1
                when {
                    n == 1 -> AppStrings.get("med.picker.freq_daily", lang)
                    n == 2 -> AppStrings.get("med.picker.freq_every_2nd", lang)
                    else -> AppStrings.getPlural("med.picker.freq_every_n", n, lang).replace("{n}", n.toString())
                }
            }
            WEEKLY, WEEKDAYS -> {
                val labels = AppStrings.weekdays(lang)
                val sel = state.reminderWeekdays.value.sorted()
                    .mapNotNull { labels.getOrNull(it - 1) }
                    .joinToString(", ")
                if (sel.isEmpty()) AppStrings.get("med.picker.select_weekdays", lang)
                else sel
            }
            MONTHLY -> {
                val d = state.reminderIntervalDays.value.toIntOrNull() ?: 1
                "${AppStrings.get("med.picker.monthly_day", lang)} $d"
            }
        }
        val timeStr = if (state.reminderEnabled.value) " $atTime ${state.reminderTime.value}" else ""
        "$freqText$timeStr"
    }
}

internal fun reminderEnabledForSave(
    requested: Boolean,
    isPastCourse: Boolean
): Boolean = requested && !isPastCourse
