package ee.nano.ui.diary

import android.os.Build
import ee.nano.ui.common.ClearWhenTurnedReadOnly
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.theme.color
import ee.nano.ui.theme.textColor
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.ui.common.ChipWithTrailingAction
import ee.nano.ui.common.UndoBar
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.common.enumStateSaver
import ee.nano.domain.model.newRecordId
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.label
import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import ee.nano.domain.model.CustomIcon
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.SeverityTints
import ee.nano.ui.common.outlinedAssistChipBorder
import ee.nano.ui.common.outlinedFilterChipBorder
import ee.nano.ui.pollen.SpeciesLevelChip

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiaryEntrySheet(
    initialData: DiaryInitialData,
    allSymptoms: List<SymptomRecord>,
    customIcons: List<CustomIcon>,
    onSave: (DiaryEntry, List<DiarySymptom>, List<AllergenEntry>) -> Unit,
    onDelete: (Long) -> Unit,
    onQuickMarkInserted: (QuickMark) -> Unit,
    onQuickMarkDeleted: (Long) -> Unit,
    onQuickMarkUpdated: (mark: QuickMark, person: String?, onApplied: (Boolean) -> Unit) -> Unit,
    currentPersonKey: () -> String?,
    quickMarkStartHour: () -> Int,
    onAddCustomSymptom: (String, String) -> Unit,
    onAddCustomIcon: (String) -> Unit,
    onUpdateSymptomRecord: (SymptomRecord) -> Unit,
    onDeleteSymptomRecord: (SymptomRecord) -> Unit,
    onDismiss: () -> Unit,
    readOnlyMessage: String? = null,
    personLabel: String? = null
) = key(initialData.dateStr) {
    val lang = LocalAppLanguage.current
    var timeSlot        by rememberSaveable(saver = enumStateSaver<TimeSlot>()) {
        mutableStateOf(initialData.existingEntry?.timeSlot ?: TimeSlot.FULL_DAY)
    }
    var hour            by rememberSaveable { mutableStateOf(initialData.existingEntry?.hour) }
    val overallSeverity = initialData.existingEntry?.overallSeverity ?: 5
    var notes           by rememberSaveable { mutableStateOf(initialData.existingEntry?.notes ?: "") }
    var selectedSymptoms by rememberSaveable(saver = SelectedSymptomsSaver) {
        mutableStateOf(initialData.initialSelectedSymptoms)
    }
    var stationId       by rememberSaveable {
        mutableIntStateOf(PollenStation.fromIdOrDefault(initialData.stationId).id)
    }

    var quickMarks      by remember { mutableStateOf(initialData.quickMarks) }
    var showMarkPicker  by rememberSaveable { mutableStateOf(false) }
    var editingQuickMarkId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editingQuickMark = editingQuickMarkId?.let { id -> quickMarks.firstOrNull { it.id == id } }

    var saving          by remember { mutableStateOf(false) }

    var confirmingEntryDeleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmingQuickMarkId   by rememberSaveable { mutableStateOf<Long?>(null) }

    LaunchedEffect(initialData.quickMarks) {
        quickMarks = initialData.quickMarks
    }

    val readOnly = readOnlyMessage != null
    ClearWhenTurnedReadOnly(readOnly) {
        showMarkPicker = false
        editingQuickMarkId = null
        confirmingEntryDeleteId = null
        confirmingQuickMarkId = null
    }

    if (showMarkPicker && !readOnly) {
        QuickMarkPicker(
            customIcons = customIcons,
            onAddCustomIcon = onAddCustomIcon,
            onPick = { icon, slot, h ->
                onQuickMarkInserted(QuickMark(
                    id = newRecordId(),
                    date = initialData.dateStr,
                    timeSlot = slot,
                    hour = h,
                    icon = icon,
                    stationId = stationId
                ))
                showMarkPicker = false
            },
            onDismiss = { showMarkPicker = false },
            startHour = quickMarkStartHour
        )
    }

    QuickMarkLocationCard(
        mark      = editingQuickMark.takeIf { !readOnly },
        onDismiss = { editingQuickMarkId = null },
        currentPersonKey = currentPersonKey,
        onUpdated = { updated, person, onApplied ->
            onQuickMarkUpdated(updated, person, onApplied)
            quickMarks = quickMarks.map { if (it.id == updated.id) updated else it }
        }
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = FullScreenSheetDialogProperties
    ) {
        FullScreenSheetSystemBars()
        Surface(
            modifier = Modifier.fillMaxSize(),
            color    = MaterialTheme.colorScheme.background
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {

                    val keyboardCrowded = isKeyboardCrowded()
                    if (!keyboardCrowded) TopAppBar(
                    title = {
                        Column {
                            Text(
                                text       = AppStrings.get("entry.title", lang),
                                style      = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            personLabel?.let {
                                Text(
                                    text  = "${AppStrings.get("diary.entry_for", lang)} $it",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                                )
                            }
                            Text(
                                text  = initialData.displayDate,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = AppStrings.get("entry.close", lang))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.lg)
                ) {

                    readOnlyMessage?.let { message ->
                        Text(
                            text  = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f)
                        )
                    }

                    if (initialData.pollenSummary.isNotEmpty()) {
                        PollenDaySummary(initialData.pollenSummary)
                        HorizontalDivider()
                    }

                    SectionLabel(AppStrings.get("entry.location", lang))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PollenStation.entries.forEach { station ->
                            FilterChip(
                                selected = station.id == stationId,
                                border = outlinedFilterChipBorder(selected = station.id == stationId, enabled = !readOnly),
                                enabled  = !readOnly,
                                onClick  = { stationId = station.id },
                                label    = { Text(station.name(lang), style = MaterialTheme.typography.labelMedium) },
                                colors   = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                    HorizontalDivider()

                    SectionLabel(AppStrings.get("entry.time_period", lang))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TimeSlot.values().forEach { slot ->
                            FilterChip(
                                selected = slot == timeSlot,
                                border = outlinedFilterChipBorder(selected = slot == timeSlot, enabled = !readOnly),
                                enabled  = !readOnly,
                                onClick  = { timeSlot = slot; hour = hourFor(slot, hour) },
                                label    = { Text(slot.label(lang), style = MaterialTheme.typography.labelMedium) },
                                colors   = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }

                    if (timeSlot == TimeSlot.HOURLY) {
                        Row(
                            modifier          = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                        ) {
                            Text(
                                text  = "${AppStrings.get("entry.hour_label", lang)}  ${hour ?: 0}:00",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.width(80.dp)
                            )
                            Slider(
                                value         = (hour ?: 0).toFloat(),
                                onValueChange = { hour = it.toInt() },
                                enabled       = !readOnly,
                                valueRange    = 0f..23f,
                                steps         = 22,
                                modifier      = Modifier.weight(1f)
                            )
                        }
                    }

                    HorizontalDivider()

                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                        SymptomPicker(
                            allSymptoms      = allSymptoms,
                            selectedSymptoms = selectedSymptoms,
                            onToggle         = { sid, sev ->
                                selectedSymptoms = if (sev == null)
                                    selectedSymptoms - sid
                                else
                                    selectedSymptoms + (sid to sev)
                            },
                            onAddCustom = { name, icon ->
                                onAddCustomSymptom(name, icon)
                            },
                            onEditCustom = { record ->
                                onUpdateSymptomRecord(record)
                            },
                            onDeleteCustom = { record ->
                                onDeleteSymptomRecord(record)
                            },
                            enabled = !readOnly
                        )
                    }

                    HorizontalDivider()

                    MedicationsSection(activeMedications = initialData.activeMedications)

                    HorizontalDivider()

                    QuickMarksSection(
                        marks          = quickMarks,
                        onDelete       = { mark -> confirmingQuickMarkId = mark.id },
                        onAddRequested = { showMarkPicker = true },
                        onEditRequested = { mark -> editingQuickMarkId = mark.id },
                        readOnly       = readOnly
                    )

                    HorizontalDivider()

                    SectionLabel(AppStrings.get("entry.notes", lang))
                    OutlinedTextField(
                        value         = notes,
                        onValueChange = { notes = it },
                        readOnly      = readOnly,
                        placeholder   = { Text(AppStrings.get("entry.notes_placeholder", lang)) },
                        modifier      = Modifier
                            .fillMaxWidth()
                            .height(100.dp),
                        maxLines      = 5
                    )

                    Spacer(Modifier.height(Spacing.sm))
                }

                if (!readOnly) Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = Spacing.lg, vertical = if (keyboardCrowded) Spacing.xs else Spacing.md)
                ) {
                    Row(
                        modifier              = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment     = Alignment.CenterVertically
                    ) {
                        if (initialData.existingEntry != null) {
                            OutlinedButton(
                                enabled = !saving,
                                onClick = { confirmingEntryDeleteId = initialData.existingEntry.id },
                                colors  = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                )
                            ) {
                                Icon(
                                    imageVector    = Icons.Default.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(Spacing.xs))
                                Text(AppStrings.get("entry.delete", lang))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            enabled = !saving,
                            onClick = {
                                saving = true
                                val entry = buildDiaryEntryForSave(
                                    initialData     = initialData,
                                    timeSlot        = timeSlot,
                                    hour            = hour,
                                    overallSeverity = overallSeverity,
                                    notes           = notes,
                                    stationId       = stationId
                                )
                                val known = allSymptoms.mapTo(HashSet()) { it.id }
                                val symptoms = selectedSymptoms.filterKeys { known.isEmpty() || it in known }
                                onSave(entry, symptoms.map { (sid, sev) -> DiarySymptom(0, sid, sev) }, initialData.initialAllergens)
                            }
                        ) { Text(AppStrings.get("entry.save", lang)) }
                    }
                }
            }
            UndoBar(modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)))
            }
        }
    }

    val entryToDelete = initialData.existingEntry?.takeIf { it.id == confirmingEntryDeleteId && !readOnly }
    if (entryToDelete != null) {
        DeleteConfirmDialog(
            title        = AppStrings.get("calendar.delete_confirm", lang),
            body         = AppStrings.get("calendar.delete_confirm_body", lang),
            confirmLabel = AppStrings.get("calendar.delete", lang),
            cancelLabel  = AppStrings.get("calendar.cancel", lang),
            onConfirm    = {
                if (confirmingEntryDeleteId == entryToDelete.id && !saving) {
                    confirmingEntryDeleteId = null
                    onDelete(entryToDelete.id)
                }
            },
            onDismiss    = { confirmingEntryDeleteId = null }
        )
    }

    val quickMarkToDelete = confirmingQuickMarkId?.takeIf { !readOnly }?.let { id -> quickMarks.find { it.id == id } }
    if (quickMarkToDelete != null) {
        DeleteConfirmDialog(
            title        = AppStrings.get("entry.quick_mark_delete_title", lang),
            body         = AppStrings.get("entry.quick_mark_delete_body", lang)
                .replace("{mark}", quickMarkToDelete.label(lang)),
            confirmLabel = AppStrings.get("action.delete", lang),
            cancelLabel  = AppStrings.get("action.cancel", lang),
            onConfirm    = {
                if (confirmingQuickMarkId == quickMarkToDelete.id) {
                    confirmingQuickMarkId = null
                    onQuickMarkDeleted(quickMarkToDelete.id)
                    quickMarks = quickMarks.filter { it.id != quickMarkToDelete.id }
                }
            },
            onDismiss    = { confirmingQuickMarkId = null }
        )
    }
}

@Composable
private fun MedicationsSection(activeMedications: List<MedicationDayInfo>) {
    val lang = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SectionLabel(AppStrings.get("entry.medications", lang))

        if (activeMedications.isEmpty()) {
            Text(
                text  = AppStrings.get("entry.no_active_meds", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                activeMedications.forEach { med ->
                    val color = medicationCategoryColor(med.category, med.name)
                    val displayName = AppStrings.translateMedicationName(med.name, lang, med.isCustom)
                    Box(
                        modifier = Modifier
                            .background(color.copy(alpha = 0.12f), shape = MaterialTheme.shapes.small)
                            .padding(horizontal = Spacing.sm, vertical = Spacing.xs)
                    ) {
                        Text(
                            text  = "${med.category.icon} $displayName  •  ${med.status.label(lang)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = color,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickMarksSection(
    marks:           List<QuickMark>,
    onDelete:        (QuickMark) -> Unit,
    onAddRequested:  () -> Unit,
    onEditRequested: (QuickMark) -> Unit,
    readOnly:        Boolean = false
) {
    val lang = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SectionLabel(AppStrings.get("entry.quick_marks", lang))
        Text(
            text  = AppStrings.get("entry.quick_marks_hint", lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
        )

        if (marks.isEmpty()) {
            Text(
                text  = AppStrings.get("entry.no_quick_marks", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                marks.forEach { mark ->
                    if (readOnly) {
                        AssistChip(
                            onClick = { },
                            border = outlinedAssistChipBorder(enabled = false),
                            enabled = false,
                            label   = {
                                Text(
                                    mark.label(lang),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        )
                        return@forEach
                    }
                    val interactionSource = remember(mark.id) { MutableInteractionSource() }
                    ChipWithTrailingAction(
                        actionLabel       = "${AppStrings.get("entry.delete", lang)}: ${mark.label(lang)}",
                        onAction          = { onDelete(mark) },
                        onLongAction      = { onEditRequested(mark) },
                        onLongActionLabel = AppStrings.get("entry.location", lang),
                        actionTestTag     = "quick-mark-delete-${mark.id}"
                    ) {
                        AssistChip(
                            onClick  = { },
                            border   = outlinedAssistChipBorder(),
                            modifier = Modifier.combinedClickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onLongClickLabel = AppStrings.get("entry.location", lang),
                                onClick = {  },
                                onLongClick = { onEditRequested(mark) }
                            ),
                            interactionSource = interactionSource,
                            label    = {
                                Text(
                                    mark.label(lang),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    imageVector        = Icons.Default.Close,
                                    contentDescription = null,
                                    modifier           = Modifier.size(16.dp)
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                labelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
            }
        }

        if (!readOnly) {
            OutlinedButton(
                onClick  = onAddRequested,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.xs))
                Text(AppStrings.get("entry.add_quick_mark", lang))
            }
        }
    }
}

@Composable
internal fun PollenDaySummary(pollenList: List<PollenMeasurement>, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        SectionLabel(AppStrings.get("entry.pollen_today", lang))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            pollenList
                .filter { (it.concentration ?: 0f) > 0f }
                .sortedByDescending { it.concentration ?: 0f }
                .forEach { m ->
                    val ind = PollenIndicator.fromId(m.indicator)
                    val sev = PollenSeverity.fromMeasured(m.concentration, ind)
                    SpeciesLevelChip(
                        icon      = ind?.icon ?: "🌿",
                        name      = ind?.displayName(lang) ?: AppStrings.get("timeline.pollen.unknown", lang),
                        value     = m.value,
                        severity  = sev,
                        container = sev.color.copy(alpha = SeverityTints.Chip)
                    )
                }
        }
    }
}

@Composable
internal fun SectionLabel(text: String, modifier: Modifier = Modifier, isError: Boolean = false) {
    Text(
        text       = text,
        modifier   = modifier,
        style      = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color      = if (isError) MaterialTheme.colorScheme.error
                     else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun isKeyboardCrowded(): Boolean = rememberIsCompactHeight() && WindowInsets.isImeVisible

internal val FullScreenSheetDialogProperties =
    DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)

@Composable
internal fun FullScreenSheetSystemBars() {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    val lightBackground = MaterialTheme.colorScheme.background.luminance() > 0.5f
    SideEffect {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars     = lightBackground
            isAppearanceLightNavigationBars = lightBackground
        }
    }
}

internal fun buildDiaryEntryForSave(
    initialData:     DiaryInitialData,
    timeSlot:        TimeSlot,
    hour:            Int?,
    overallSeverity: Int,
    notes:           String,
    stationId:       Int
): DiaryEntry = (initialData.existingEntry ?: DiaryEntry(date = initialData.dateStr)).copy(
    date            = initialData.dateStr,
    timeSlot        = timeSlot,
    hour            = hourFor(timeSlot, hour),
    overallSeverity = overallSeverity,
    notes           = notes,
    stationId       = stationId
)

internal fun hourFor(timeSlot: TimeSlot, hour: Int?): Int? =
    if (timeSlot == TimeSlot.HOURLY) hour ?: 0 else null

internal fun DiaryEntry.asExistingEntryOrNull(): DiaryEntry? = takeIf { it.id != 0L }

private const val UNRATED = -1

internal val SelectedSymptomsSaver = Saver<MutableState<Map<Long, Int?>>, Any>(
    save    = { state -> ArrayList(state.value.flatMap { (id, severity) -> listOf(id, (severity ?: UNRATED).toLong()) }) },
    restore = { saved ->
        val flat = (saved as List<*>).map { it as Long }
        mutableStateOf(flat.chunked(2).associate { (id, severity) -> id to severity.toInt().takeIf { it != UNRATED } })
    }
)
