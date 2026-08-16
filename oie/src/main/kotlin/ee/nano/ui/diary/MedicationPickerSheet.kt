package ee.nano.ui.diary

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.notification.MedicationReminderReceiver
import ee.nano.ui.common.DateInputDialog
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.util.Calendar

private fun todayIso(): String {
    val c = Calendar.getInstance()
    return "%04d-%02d-%02d".format(
        c.get(Calendar.YEAR),
        c.get(Calendar.MONTH) + 1,
        c.get(Calendar.DAY_OF_MONTH)
    )
}

internal fun reminderEnabledForSave(
    requested: Boolean,
    notificationsAvailable: Boolean,
    isPastCourse: Boolean
): Boolean = requested && !isPastCourse

private fun medicationNotificationsAvailable(context: Context): Boolean {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    val channel = manager.getNotificationChannel(MedicationReminderReceiver.CHANNEL_ID)
    return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
}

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
    val lang = LocalAppLanguage.current

    var selectedMedicationId by rememberSaveable {
        mutableStateOf(initialEntry?.medicationId ?: medications.firstOrNull()?.id ?: 0L)
    }
    var startDate by rememberSaveable {
        mutableStateOf(DateUtils.isoToDisplay(initialEntry?.startDate ?: initialDate ?: todayIso()))
    }
    var endDate by rememberSaveable { mutableStateOf(initialEntry?.endDate?.let { DateUtils.isoToDisplay(it) }) }
    var status  by rememberSaveable(
        saver = Saver(
            save    = { state: MutableState<MedicationStatus> -> state.value.name },
            restore = { name: String -> mutableStateOf(MedicationStatus.valueOf(name)) }
        )
    ) { mutableStateOf(initialEntry?.status ?: MedicationStatus.ACTIVE) }
    var dosage  by rememberSaveable { mutableStateOf(initialEntry?.notes ?: "") }

    var showCustomMedicationDialog by rememberSaveable { mutableStateOf(false) }
    var showConfirmDelete          by rememberSaveable { mutableStateOf(false) }
    var isSingleDay by rememberSaveable {
        mutableStateOf(
            initialEntry != null &&
            initialEntry.endDate != null &&
            initialEntry.startDate == initialEntry.endDate
        )
    }
    var showStartDatePicker  by rememberSaveable { mutableStateOf(false) }
    var showEndDatePicker    by rememberSaveable { mutableStateOf(false) }

    var reminderEnabled      by rememberSaveable { mutableStateOf(initialEntry?.reminderEnabled ?: false) }
    var reminderTime         by rememberSaveable { mutableStateOf(initialEntry?.reminderTime ?: "08:00") }
    var reminderIntervalDays by rememberSaveable { mutableStateOf((initialEntry?.reminderIntervalDays ?: 1).toString()) }
    var reminderType         by rememberSaveable(
        saver = Saver(
            save    = { state: MutableState<ReminderType> -> state.value.name },
            restore = { name: String -> mutableStateOf(ReminderType.valueOf(name)) }
        )
    ) { mutableStateOf(initialEntry?.reminderType ?: ReminderType.DAYS) }
    var reminderWeekdays     by rememberSaveable(
        saver = Saver(
            save    = { state: MutableState<Set<Int>> -> state.value.sorted().joinToString(",") },
            restore = { s: String ->
                mutableStateOf(
                    if (s.isEmpty()) emptySet()
                    else s.split(",").mapNotNull { it.toIntOrNull() }.toSet()
                )
            }
        )
    ) {
        mutableStateOf(
            initialEntry?.reminderWeekdays
                ?.split(",")
                ?.mapNotNull { it.trim().toIntOrNull() }
                ?.toSet()
                ?: emptySet()
        )
    }

    val context = LocalContext.current
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> reminderEnabled = granted }

    val isoStart_c = DateUtils.displayToIso(startDate) ?: ""
    val isoEnd_c   = if (isSingleDay) isoStart_c else endDate?.let { DateUtils.displayToIso(it) }
    val today_c    = todayIso()
    val isPastCourse = isoEnd_c != null && isoEnd_c < today_c

    if (showCustomMedicationDialog) {
        AddCustomMedicationDialog(
            onSave    = { med ->
                onAddCustomMedication(med)
                showCustomMedicationDialog = false
            },
            onDismiss = { showCustomMedicationDialog = false }
        )
    }

    if (showStartDatePicker) {
        DateInputDialog(
            title      = AppStrings.get("analysis.start_date", lang),
            initialIso = DateUtils.displayToIso(startDate) ?: todayIso(),
            lang       = lang,
            onConfirm  = { iso ->
                startDate = DateUtils.isoToDisplay(iso)
                if (isSingleDay) endDate = DateUtils.isoToDisplay(iso)
            },
            onDismiss  = { showStartDatePicker = false }
        )
    }
    if (showEndDatePicker) {
        DateInputDialog(
            title      = AppStrings.get("analysis.end_date", lang),
            initialIso = endDate?.let { DateUtils.displayToIso(it) } ?: todayIso(),
            lang       = lang,
            onConfirm  = { iso -> endDate = DateUtils.isoToDisplay(iso) },
            onDismiss  = { showEndDatePicker = false }
        )
    }

    if (showConfirmDelete && initialEntry != null && onDelete != null) {
        val deleteRecord    = medications.firstOrNull { it.id == initialEntry.medicationId }
        val deleteName      = deleteRecord?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
            ?: AppStrings.get("med.unknown", lang)
        val deleteDateRange = buildString {
            append(DateUtils.isoToDisplay(initialEntry.startDate))
            if (initialEntry.endDate != null) append(" – ${DateUtils.isoToDisplay(initialEntry.endDate)}")
        }
        AlertDialog(
            onDismissRequest = { showConfirmDelete = false },
            title            = { Text(AppStrings.get("med.delete_course_title", lang)) },
            text             = {
                Text("$deleteName\n$deleteDateRange")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDelete = false
                        onDelete(initialEntry)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(AppStrings.get("action.delete", lang))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDelete = false }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    BackHandler(onBack = onDismiss)
    Surface(
        modifier = Modifier.fillMaxSize(),
        color    = MaterialTheme.colorScheme.background
    ) {
            Column(modifier = Modifier.fillMaxSize()) {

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
                            Text(
                                text       = if (initialEntry != null) AppStrings.get("med.picker.edit_title", lang) else AppStrings.get("med.picker.add_title", lang),
                                style      = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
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
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text       = if (initialEntry != null) AppStrings.get("med.picker.edit_title", lang) else AppStrings.get("med.picker.add_title", lang),
                                    style      = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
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
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(
                            horizontal = if (isLandscape) 12.dp else 16.dp,
                            vertical   = if (isLandscape) 4.dp  else 8.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(if (isLandscape) 8.dp else 16.dp)
                ) {

                    SectionLabel(AppStrings.get("med.picker.medication", lang))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        medications.forEach { med ->
                            val displayName = AppStrings.translateMedicationName(med.name, lang, med.isCustom)
                            FilterChip(
                                selected = med.id == selectedMedicationId,
                                onClick  = { selectedMedicationId = med.id },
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
                            onClick      = { showCustomMedicationDialog = true },
                            modifier     = Modifier.height(32.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                horizontal = 10.dp, vertical = 4.dp
                            )
                        ) {
                            Icon(Icons.Default.Add, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                             Text(AppStrings.get("med.picker.add_new", lang), style = MaterialTheme.typography.labelSmall)
                        }
                    }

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
                            checked         = isSingleDay,
                            onCheckedChange = { on ->
                                isSingleDay = on
                                if (on) {
                                    endDate = startDate
                                    val isoStart = DateUtils.displayToIso(startDate) ?: ""
                                    status = when {
                                        isoStart < todayIso() -> MedicationStatus.COMPLETED
                                        isoStart > todayIso() -> MedicationStatus.PLANNED
                                        else                  -> MedicationStatus.ACTIVE
                                    }
                                } else {
                                    endDate = null
                                }
                            }
                        )
                    }

                    OutlinedTextField(
                        value         = startDate,
                        onValueChange = { v ->
                            startDate = v
                            if (isSingleDay) endDate = v
                        },
                        label         = { Text(AppStrings.get("med.picker.start_label", lang)) },
                        modifier      = Modifier.fillMaxWidth(),
                        singleLine    = true,
                        textStyle     = MaterialTheme.typography.bodySmall,
                        isError       = startDate.isNotBlank() && !startDate.matches(Regex("\\d{2}\\.\\d{2}\\.\\d{4}")),
                        trailingIcon  = {
                            IconButton(onClick = { showStartDatePicker = true }) {
                                Icon(Icons.Default.DateRange, contentDescription = AppStrings.get("med.picker.pick_date", lang))
                            }
                        },
                        supportingText = if (startDate.matches(Regex("\\d{2}\\.\\d{2}\\.\\d{4}"))) {
                             { Text(
                                 DateUtils.displayToIso(startDate)?.let { DateUtils.formatDisplayDate(it, lang) } ?: startDate,
                                 style = MaterialTheme.typography.labelSmall,
                                 color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                             ) }
                         } else null
                    )

                    if (!isSingleDay) {
                        OutlinedTextField(
                            value         = endDate ?: "",
                            onValueChange = { endDate = it.ifBlank { null } },
                            label         = { Text(AppStrings.get("med.picker.end_label", lang)) },
                            modifier      = Modifier.fillMaxWidth(),
                            singleLine    = true,
                            textStyle     = MaterialTheme.typography.bodySmall,
                            isError       = !endDate.isNullOrBlank() && endDate?.matches(Regex("\\d{2}\\.\\d{2}\\.\\d{4}")) == false,
                            trailingIcon  = {
                                IconButton(onClick = { showEndDatePicker = true }) {
                                    Icon(Icons.Default.DateRange, contentDescription = AppStrings.get("med.picker.pick_date", lang))
                                }
                            },
                            supportingText = if (endDate?.matches(Regex("\\d{2}\\.\\d{2}\\.\\d{4}")) == true) {
                                 { Text(
                                     endDate?.let { DateUtils.displayToIso(it)?.let { iso -> DateUtils.formatDisplayDate(iso, lang) } } ?: "",
                                     style = MaterialTheme.typography.labelSmall,
                                     color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                 ) }
                             } else null
                        )
                    }

                    SectionLabel(AppStrings.get("med.picker.status", lang))
                    val statuses = MedicationStatus.values()
                    val forcedStatus = when {
                        isPastCourse -> MedicationStatus.COMPLETED
                        isoStart_c > today_c -> MedicationStatus.PLANNED
                        else -> null
                    }
                    if (forcedStatus != null && status != forcedStatus) {
                        status = forcedStatus
                    }

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        statuses.forEachIndexed { idx, s ->
                            val enabled = when (forcedStatus) {
                                MedicationStatus.COMPLETED -> s == MedicationStatus.COMPLETED
                                MedicationStatus.PLANNED   -> s == MedicationStatus.PLANNED
                                else -> true
                            }
                            SegmentedButton(
                                selected = s == status,
                                onClick  = { if (enabled) status = s },
                                shape    = SegmentedButtonDefaults.itemShape(idx, statuses.size),
                                icon     = {},
                                enabled  = enabled
                            ) {
                                Text(s.label(lang), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    if (!isSingleDay && !isPastCourse) {
                        SectionLabel(AppStrings.get("med.picker.schedule", lang))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text  = AppStrings.get("med.picker.frequency", lang),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
                            )
                            
                            val reminderTypes = ReminderType.entries
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                reminderTypes.forEach { type ->
                                    FilterChip(
                                        selected = type == reminderType,
                                        onClick  = { reminderType = type },
                                        label    = { Text(type.label(lang), style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }

                            if (reminderType == ReminderType.DAYS) {
                                val intervals = listOf(1, 2, 3, 7)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    intervals.forEach { n ->
                                        val label = when {
                                            n == 1 -> AppStrings.get("med.picker.freq_daily", lang)
                                            n == 2 -> AppStrings.get("med.picker.freq_every_2nd", lang)
                                            else -> AppStrings.get("med.picker.freq_every_n", lang).replace("{n}", n.toString())
                                        }
                                        FilterChip(
                                            selected = reminderIntervalDays == n.toString(),
                                            onClick = { reminderIntervalDays = n.toString() },
                                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }

                            if (reminderType == ReminderType.WEEKDAYS || reminderType == ReminderType.WEEKLY) {
                                val weekdayLabels = AppStrings.weekdays(lang)
                                Row(
                                    modifier              = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    weekdayLabels.forEachIndexed { idx, label ->
                                        val dayNum  = idx + 1
                                        val selected = if (reminderType == ReminderType.WEEKLY) {
                                            dayNum in reminderWeekdays
                                        } else {
                                            dayNum in reminderWeekdays
                                        }
                                        FilterChip(
                                            selected = selected,
                                            onClick  = {
                                                reminderWeekdays = if (selected)
                                                    reminderWeekdays - dayNum
                                                else {
                                                    if (reminderType == ReminderType.WEEKLY) setOf(dayNum)
                                                    else reminderWeekdays + dayNum
                                                }
                                            },
                                            label    = {
                                                Text(label, style = MaterialTheme.typography.labelSmall)
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }

                            if (reminderType == ReminderType.MONTHLY) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text  = AppStrings.get("med.picker.monthly_day", lang),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        val days = (1..31).toList()
                                        days.forEach { d ->
                                            FilterChip(
                                                selected = reminderIntervalDays == d.toString(),
                                                onClick  = { reminderIntervalDays = d.toString() },
                                                label    = { Text(d.toString(), style = MaterialTheme.typography.labelSmall) },
                                                modifier = Modifier.size(width = 44.dp, height = 32.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!isPastCourse) {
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
                                checked         = reminderEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) 
                                            != PackageManager.PERMISSION_GRANTED) {
                                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            reminderEnabled = true
                                        }
                                    } else {
                                        reminderEnabled = enabled
                                    }
                                }
                            )
                        }
                        if (reminderEnabled) {
                            OutlinedTextField(
                                value         = reminderTime,
                                onValueChange = { reminderTime = it },
                                label         = { Text(AppStrings.get("med.picker.time_label", lang)) },
                                modifier      = Modifier.fillMaxWidth(),
                                singleLine    = true,
                                textStyle     = MaterialTheme.typography.bodySmall,
                                isError       = !reminderTime.matches(Regex("\\d{2}:\\d{2}"))
                            )
                        }

                        val atTime = AppStrings.get("med.picker.at_time", lang)
                        val summaryText = if (isSingleDay) {
                             val timeStr = if (reminderEnabled) " $atTime $reminderTime" else ""
                             "${AppStrings.get("med.picker.single_day", lang)}$timeStr"
                        } else {
                            val freqText = when (reminderType) {
                                ReminderType.DAYS -> {
                                    val n = reminderIntervalDays.toIntOrNull() ?: 1
                                    when {
                                        n == 1 -> AppStrings.get("med.picker.freq_daily", lang)
                                        n == 2 -> AppStrings.get("med.picker.freq_every_2nd", lang)
                                        else -> AppStrings.get("med.picker.freq_every_n", lang).replace("{n}", n.toString())
                                    }
                                }
                                ReminderType.WEEKLY, ReminderType.WEEKDAYS -> {
                                    val labels = AppStrings.weekdays(lang)
                                    val sel = reminderWeekdays.sorted()
                                        .mapNotNull { labels.getOrNull(it - 1) }
                                        .joinToString(", ")
                                    if (sel.isEmpty()) AppStrings.get("med.picker.select_weekdays", lang)
                                    else sel
                                }
                                ReminderType.MONTHLY -> {
                                    val d = reminderIntervalDays.toIntOrNull() ?: 1
                                    "${AppStrings.get("med.picker.monthly_day", lang)} $d"
                                }
                            }
                            val timeStr = if (reminderEnabled) " $atTime $reminderTime" else ""
                            "$freqText$timeStr"
                        }

                        Text(
                            text  = summaryText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        )
                    }

                    SectionLabel(AppStrings.get("med.picker.notes", lang))
                    OutlinedTextField(
                        value         = dosage,
                        onValueChange = { dosage = it },
                        placeholder   = { Text(AppStrings.get("med.picker.notes_placeholder", lang)) },
                        modifier      = Modifier
                            .fillMaxWidth()
                            .height(if (isLandscape) 56.dp else 80.dp),
                        maxLines      = 3
                    )

                    Spacer(Modifier.height(if (isLandscape) 2.dp else 8.dp))
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(
                            horizontal = if (isLandscape) 12.dp else 16.dp,
                            vertical   = if (isLandscape) 4.dp  else 12.dp
                        )
                ) {
                    Row(
                        modifier              = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment     = Alignment.CenterVertically
                    ) {
                        if (initialEntry != null && onDelete != null) {
                            OutlinedButton(
                                onClick = { showConfirmDelete = true },
                                colors  = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                )
                            ) {
                                Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(AppStrings.get("action.delete", lang))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = {
                                if (selectedMedicationId != 0L && isoStart_c.isNotEmpty()) {
                                    val notificationsAvailable = medicationNotificationsAvailable(context)
                                    val entry = MedicationEntry(
                                        id                   = initialEntry?.id ?: 0L,
                                        medicationId         = selectedMedicationId,
                                        startDate            = isoStart_c,
                                        endDate              = isoEnd_c,
                                        status               = status,
                                        notes                = dosage,
                                        reminderEnabled      = reminderEnabledForSave(
                                            requested = reminderEnabled,
                                            notificationsAvailable = notificationsAvailable,
                                            isPastCourse = isPastCourse
                                        ),
                                        reminderIntervalDays = reminderIntervalDays.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                                        reminderTime         = reminderTime.takeIf {
                                            it.matches(Regex("\\d{2}:\\d{2}"))
                                        } ?: "08:00",
                                        reminderType         = reminderType,
                                        reminderWeekdays     = reminderWeekdays.sorted().joinToString(","),
                                        targetUid            = initialEntry?.targetUid,
                                        remoteId             = initialEntry?.remoteId
                                    )
                                    onSave(entry)
                                }
                            }
                        ) { Text(AppStrings.get("action.save", lang)) }
                    }
                }
            }
        }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddCustomMedicationDialog(
    onSave:    (MedicationRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val lang = LocalAppLanguage.current
    var name     by remember { mutableStateOf("") }
    var dosage   by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(MedicationCategory.ANTIHISTAMINE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title            = { Text(AppStrings.get("med.custom.title", lang)) },
        text             = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value         = name,
                    onValueChange = { name = it },
                    label         = { Text(AppStrings.get("med.custom.name_label", lang)) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value         = dosage,
                    onValueChange = { dosage = it },
                    label         = { Text(AppStrings.get("med.custom.dosage_label", lang)) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
                Text(
                    text  = AppStrings.get("med.custom.category", lang),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MedicationCategory.values().forEach { cat ->
                        FilterChip(
                            selected = cat == category,
                            onClick  = { category = cat },
                            label    = {
                                Text(
                                    "${cat.icon} ${cat.label(lang)}",
                                    style    = MaterialTheme.typography.labelSmall,
                                    fontSize = 11.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = medicationCategoryColor(cat).copy(alpha = 0.18f),
                                selectedLabelColor     = medicationCategoryColor(cat)
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick  = {
                    if (name.isNotBlank()) {
                        onSave(
                            MedicationRecord(
                                name     = name.trim(),
                                dosage   = dosage.trim(),
                                category = category,
                                icon     = category.icon,
                                isCustom = true
                            )
                        )
                    }
                },
                enabled = name.isNotBlank()
            ) { Text(AppStrings.get("action.add", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}
