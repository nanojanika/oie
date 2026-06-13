package ee.nano.ui.diary

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

import android.content.res.Configuration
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import java.util.Calendar

private fun todayIso(): String {
    val c = Calendar.getInstance()
    return "%04d-%02d-%02d".format(
        c.get(Calendar.YEAR),
        c.get(Calendar.MONTH) + 1,
        c.get(Calendar.DAY_OF_MONTH)
    )
}

private val ESTONIAN_MONTHS = listOf(
    "jaanuar", "veebruar", "märts", "aprill", "mai", "juuni",
    "juuli", "august", "september", "oktoober", "november", "detsember"
)

private fun isoToLocalDisplay(iso: String): String {
    val parts = iso.split("-")
    if (parts.size != 3) return iso
    val month = ESTONIAN_MONTHS.getOrElse(parts[1].toIntOrNull()?.minus(1) ?: -1) { parts[1] }
    return "${parts[2].trimStart('0')}. $month ${parts[0]}"
}

private fun isoToEstonianDate(iso: String): String {
    val parts = iso.split("-")
    return if (parts.size == 3) "${parts[2]}.${parts[1]}.${parts[0]}" else iso
}

private fun estonianDateToIso(display: String): String? {
    val parts = display.split(".")
    if (parts.size != 3) return null
    val day   = parts[0].toIntOrNull() ?: return null
    val month = parts[1].toIntOrNull() ?: return null
    val year  = parts[2].toIntOrNull() ?: return null
    if (day < 1 || day > 31) return null
    if (month < 1 || month > 12) return null
    if (year < 2000 || year > 2100) return null
    return "%04d-%02d-%02d".format(year, month, day)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MedicationPickerSheet(
    medications:          List<MedicationRecord>,
    initialEntry:         MedicationEntry?  = null,
    initialDate:          String?           = null,
    onSave:               (MedicationEntry) -> Unit,
    onDelete:             ((MedicationEntry) -> Unit)? = null,
    onAddCustomMedication: (MedicationRecord) -> Unit,
    onDismiss:            () -> Unit
) {
    var selectedMedicationId by rememberSaveable {
        mutableStateOf(initialEntry?.medicationId ?: medications.firstOrNull()?.id ?: 0L)
    }
    var startDate by rememberSaveable {
        mutableStateOf(isoToEstonianDate(initialEntry?.startDate ?: initialDate ?: todayIso()))
    }
    var endDate by rememberSaveable { mutableStateOf(initialEntry?.endDate?.let { isoToEstonianDate(it) }) }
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
            title      = "Alguskuupäev",
            initialIso = estonianDateToIso(startDate) ?: todayIso(),
            onConfirm  = { iso ->
                startDate = isoToEstonianDate(iso)
                if (isSingleDay) endDate = isoToEstonianDate(iso)
            },
            onDismiss  = { showStartDatePicker = false }
        )
    }
    if (showEndDatePicker) {
        DateInputDialog(
            title      = "Lõppkuupäev",
            initialIso = endDate?.let { estonianDateToIso(it) } ?: todayIso(),
            onConfirm  = { iso -> endDate = isoToEstonianDate(iso) },
            onDismiss  = { showEndDatePicker = false }
        )
    }

    if (showConfirmDelete && initialEntry != null && onDelete != null) {
        val deleteRecord    = medications.firstOrNull { it.id == initialEntry.medicationId }
        val deleteDateRange = buildString {
            append(isoToEstonianDate(initialEntry.startDate))
            if (initialEntry.endDate != null) append(" – ${isoToEstonianDate(initialEntry.endDate)}")
        }
        AlertDialog(
            onDismissRequest = { showConfirmDelete = false },
            title            = { Text("Kustuta ravimikuur?") },
            text             = {
                Text("${deleteRecord?.name ?: "Tundmatu ravim"}\n$deleteDateRange")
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
                    Text("Kustuta")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDelete = false }) {
                    Text("Tühista")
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
                            Icon(Icons.Default.Close, contentDescription = "Sulge")
                        }
                        Text(
                        text       = if (initialEntry != null) "Muuda ravimikuuri" else "Lisa ravimikuur",
                        style      = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    TopAppBar(
                        title = {
                            Text(
                                text       = if (initialEntry != null) "Muuda ravimikuuri" else "Lisa ravimikuur",
                                style      = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Default.Close, contentDescription = "Sulge")
                            }
                        },
                        colors = TopAppBarDefaults.smallTopAppBarColors(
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

                    SectionLabel("Ravim")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        medications.forEach { med ->
                            FilterChip(
                                selected = med.id == selectedMedicationId,
                                onClick  = { selectedMedicationId = med.id },
                                label    = {
                                    Text(
                                        "${med.icon.ifEmpty { med.category.icon }} ${med.name}",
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
                            Text("Lisa uus", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    SectionLabel("Periood")

                    Row(
                        modifier          = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text  = "Ühekordne ravim",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
                        )
                        Switch(
                            checked         = isSingleDay,
                            onCheckedChange = { on ->
                                isSingleDay = on
                                if (on) {
                                    endDate = startDate
                                    val isoStart = estonianDateToIso(startDate) ?: ""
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
                        label         = { Text("Algus (pp.kk.aaaa)") },
                        modifier      = Modifier.fillMaxWidth(),
                        singleLine    = true,
                        textStyle     = MaterialTheme.typography.bodySmall,
                        isError       = startDate.isNotBlank() && !startDate.matches(Regex("\\d{2}\\.\\d{2}\\.\\d{4}")),
                        trailingIcon  = {
                            IconButton(onClick = { showStartDatePicker = true }) {
                                Icon(Icons.Default.DateRange, contentDescription = "Vali kuupäev")
                            }
                        },
                        supportingText = if (startDate.matches(Regex("\\d{2}\\.\\d{2}\\.\\d{4}"))) {
                            { Text(
                                estonianDateToIso(startDate)?.let { isoToLocalDisplay(it) } ?: startDate,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            ) }
                        } else null
                    )

                    if (!isSingleDay) {
                        OutlinedTextField(
                            value         = endDate ?: "",
                            onValueChange = { endDate = it.ifBlank { null } },
                            label         = { Text("Lõpp (vabatahtlik, pp.kk.aaaa)") },
                            modifier      = Modifier.fillMaxWidth(),
                            singleLine    = true,
                            textStyle     = MaterialTheme.typography.bodySmall,
                            isError       = !endDate.isNullOrBlank() && endDate?.matches(Regex("\\d{2}\\.\\d{2}\\.\\d{4}")) == false,
                            trailingIcon  = {
                                IconButton(onClick = { showEndDatePicker = true }) {
                                    Icon(Icons.Default.DateRange, contentDescription = "Vali kuupäev")
                                }
                            },
                            supportingText = if (endDate?.matches(Regex("\\d{2}\\.\\d{2}\\.\\d{4}")) == true) {
                                { Text(
                                    endDate?.let { estonianDateToIso(it)?.let { iso -> isoToLocalDisplay(iso) } } ?: "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                ) }
                            } else null
                        )
                    }

                    SectionLabel("Olek")
                    val statuses = MedicationStatus.values()
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        statuses.forEachIndexed { idx, s ->
                            SegmentedButton(
                                selected = s == status,
                                onClick  = { status = s },
                                shape    = SegmentedButtonDefaults.itemShape(idx, statuses.size),
                                icon     = {}
                            ) {
                                Text(s.labelEt, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    SectionLabel("Meeldetuletus")
                    Row(
                        modifier          = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text  = "Luba meeldetuletus",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
                        )
                        Switch(
                            checked         = reminderEnabled,
                            onCheckedChange = { reminderEnabled = it }
                        )
                    }
                    if (reminderEnabled) {
                        OutlinedTextField(
                            value         = reminderTime,
                            onValueChange = { reminderTime = it },
                            label         = { Text("Kellaaeg (HH:mm)") },
                            modifier      = Modifier.fillMaxWidth(),
                            singleLine    = true,
                            textStyle     = MaterialTheme.typography.bodySmall,
                            isError       = !reminderTime.matches(Regex("\\d{2}:\\d{2}"))
                        )

                        val reminderTypes = ReminderType.entries
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            reminderTypes.forEachIndexed { idx, type ->
                                SegmentedButton(
                                    selected = type == reminderType,
                                    onClick  = { reminderType = type },
                                    shape    = SegmentedButtonDefaults.itemShape(idx, reminderTypes.size),
                                    icon     = {}
                                ) {
                                    Text(type.labelEt, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        if (reminderType == ReminderType.DAYS) {
                            OutlinedTextField(
                                value         = reminderIntervalDays,
                                onValueChange = { v -> if (v.all { it.isDigit() } && v.length <= 3) reminderIntervalDays = v },
                                label         = { Text("Iga N päev") },
                                modifier      = Modifier.fillMaxWidth(),
                                singleLine    = true,
                                textStyle     = MaterialTheme.typography.bodySmall,
                                isError       = reminderIntervalDays.toIntOrNull()?.let { it < 1 } ?: true
                            )
                        }

                        if (reminderType == ReminderType.WEEKDAYS) {
                            val weekdayLabels = listOf("E", "T", "K", "N", "R", "L", "P")
                            Row(
                                modifier              = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                weekdayLabels.forEachIndexed { idx, label ->
                                    val dayNum  = idx + 1
                                    val selected = dayNum in reminderWeekdays
                                    FilterChip(
                                        selected = selected,
                                        onClick  = {
                                            reminderWeekdays = if (selected)
                                                reminderWeekdays - dayNum
                                            else
                                                reminderWeekdays + dayNum
                                        },
                                        label    = {
                                            Text(label, style = MaterialTheme.typography.labelSmall)
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        val summaryText = when (reminderType) {
                            ReminderType.DAYS -> {
                                val n = reminderIntervalDays.toIntOrNull() ?: 1
                                if (n == 1) "Iga päev kell $reminderTime"
                                else "Iga $n päev kell $reminderTime"
                            }
                            ReminderType.WEEKLY   -> "Iga nädal kell $reminderTime"
                            ReminderType.MONTHLY  -> "Iga kuu kell $reminderTime"
                            ReminderType.WEEKDAYS -> {
                                val labels = listOf("E", "T", "K", "N", "R", "L", "P")
                                val sel = reminderWeekdays.sorted()
                                    .mapNotNull { labels.getOrNull(it - 1) }
                                    .joinToString(", ")
                                if (sel.isEmpty()) "Vali nädalapäev(ad)"
                                else "$sel kell $reminderTime"
                            }
                        }
                        Text(
                            text  = summaryText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        )
                    }

                    SectionLabel("Märkmed (valikuline)")
                    OutlinedTextField(
                        value         = dosage,
                        onValueChange = { dosage = it },
                        placeholder   = { Text("nt. 10mg, 1 tablett…") },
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
                                Text("Kustuta")
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = {
                                val isoStart = estonianDateToIso(startDate)
                                if (selectedMedicationId != 0L && isoStart != null) {
                                    val isoEnd = if (isSingleDay) isoStart
                                                 else endDate?.let { estonianDateToIso(it) }
                                    val entry = MedicationEntry(
                                        id                   = initialEntry?.id ?: 0L,
                                        medicationId         = selectedMedicationId,
                                        startDate            = isoStart,
                                        endDate              = isoEnd,
                                        status               = status,
                                        notes                = dosage,
                                        reminderEnabled      = reminderEnabled,
                                        reminderIntervalDays = reminderIntervalDays.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                                        reminderTime         = reminderTime.takeIf {
                                            it.matches(Regex("\\d{2}:\\d{2}"))
                                        } ?: "08:00",
                                        reminderType         = reminderType,
                                        reminderWeekdays     = reminderWeekdays.sorted().joinToString(",")
                                    )
                                    onSave(entry)
                                }
                            }
                        ) { Text("Salvesta") }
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
    var name     by remember { mutableStateOf("") }
    var dosage   by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(MedicationCategory.ANTIHISTAMINE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title            = { Text("Lisa uus ravim") },
        text             = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value         = name,
                    onValueChange = { name = it },
                    label         = { Text("Ravimi nimi") },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value         = dosage,
                    onValueChange = { dosage = it },
                    label         = { Text("Annus (vabatahtlik)") },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
                Text(
                    text  = "Kategooria",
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
                                    "${cat.icon} ${cat.labelEt}",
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
            ) { Text("Lisa") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Tühista") }
        }
    )
}
