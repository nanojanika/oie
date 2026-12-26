package ee.nano.ui.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.enum.TimeSlot.FULL_DAY
import ee.nano.domain.enum.TimeSlot.HOURLY
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.PREDEFINED_QUICK_MARK_ICONS
import ee.nano.ui.common.TextInputKind
import ee.nano.ui.common.enumStateSaver
import ee.nano.ui.common.outlinedFilterChipBorder
import ee.nano.ui.common.rememberDoneClearsFocus
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import ee.nano.util.LocalAppLanguage

internal const val QUICK_MARK_NEUTRAL_HOUR = 12

internal fun quickMarkStartHour(date: String, clock: IClock): Int =
    if (date == DateUtils.today(clock)) DateUtils.currentHour(clock) else QUICK_MARK_NEUTRAL_HOUR

@Composable
fun QuickMarkPicker(
    customIcons: List<CustomIcon>,
    onAddCustomIcon: (String) -> Unit,
    onPick:    (icon: String, timeSlot: TimeSlot, hour: Int?) -> Unit,
    onDismiss: () -> Unit,
    startHour: () -> Int
) {
    val lang = LocalAppLanguage.current

    var selectedIcon  by rememberSaveable { mutableStateOf<String?>(null) }
    var timeSlot      by rememberSaveable(saver = enumStateSaver<TimeSlot>()) { mutableStateOf(FULL_DAY) }
    var hour          by rememberSaveable { mutableStateOf<Int?>(null) }
    var showCustomDlg by rememberSaveable { mutableStateOf(false) }
    var showHourDlg   by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title  = { Text(AppStrings.get("quickmark.add_title", lang), fontWeight = FontWeight.Bold) },
        text   = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                PickerHeading(AppStrings.get("quickmark.time_period", lang))
                TimeSlotChips(selected = timeSlot) { slot ->
                    timeSlot = slot
                    if (slot == HOURLY && hour == null) hour = startHour()
                }
                hour?.takeIf { timeSlot == HOURLY }?.let { HourButton(hour = it, onClick = { showHourDlg = true }) }

                PickerHeading(AppStrings.get("quickmark.choose_mark", lang))
                EmojiGrid(
                    icons       = (PREDEFINED_QUICK_MARK_ICONS + customIcons.map { it.icon }).distinct(),
                    selected    = selectedIcon,
                    onSelect    = { selectedIcon = it },
                    onAddCustom = { showCustomDlg = true }
                )
            }
        },
        confirmButton = {
            val icon = selectedIcon
            Button(
                onClick = { if (icon != null) onPick(icon, timeSlot, hour.takeIf { timeSlot == HOURLY }) },
                enabled = icon != null,
                shape = MaterialTheme.shapes.small
            ) {
                Text(AppStrings.get("action.add", lang))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )

    if (showCustomDlg) {
        CustomIconDialog(onDismiss = { showCustomDlg = false }) { emoji ->
            if (emoji.isNotBlank()) { onAddCustomIcon(emoji.trim()); selectedIcon = emoji.trim() }
            showCustomDlg = false
        }
    }
    val shownHour = hour
    if (showHourDlg && shownHour != null) {
        HourDialog(initialHour = shownHour, onDismiss = { showHourDlg = false }) { hour = it; showHourDlg = false }
    }
}

@Composable
private fun HourDialog(initialHour: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val lang = LocalAppLanguage.current
    TimePicker24hDialog(
        title         = AppStrings.get("quickmark.pick_hour", lang),
        initialHour   = initialHour,
        initialMinute = 0,
        note          = AppStrings.get("quickmark.hour_note", lang),
        onConfirm     = { hour, _ -> onConfirm(hour) },
        onDismiss     = onDismiss
    )
}

@Composable
private fun PickerHeading(text: String) {
    Text(
        text       = text,
        style      = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
    )
}

@Composable
private fun TimeSlotChips(selected: TimeSlot, onSelect: (TimeSlot) -> Unit) {
    val lang = LocalAppLanguage.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        TimeSlot.values().forEach { slot ->
            FilterChip(
                selected = slot == selected,
                border   = outlinedFilterChipBorder(selected = slot == selected),
                onClick  = { onSelect(slot) },
                label    = { Text(slot.label(lang), style = MaterialTheme.typography.labelSmall) },
                colors   = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}

@Composable
private fun EmojiGrid(icons: List<String>, selected: String?, onSelect: (String) -> Unit, onAddCustom: () -> Unit) {
    val lang = LocalAppLanguage.current
    FlowRow(modifier = Modifier.selectableGroup()) {
        icons.forEach { emoji ->
            EmojiButton(emoji = emoji, selected = emoji == selected, onClick = { onSelect(emoji) })
        }
        OutlinedButton(onClick = onAddCustom, shape = MaterialTheme.shapes.small) {
            Text("+", fontSize = EmojiSize.Body)
            Spacer(Modifier.width(Spacing.xs))
            Text(AppStrings.get("quickmark.add_custom", lang), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun HourButton(hour: Int, onClick: () -> Unit) {
    val lang = LocalAppLanguage.current
    TimePickerButton(
        text       = "${AppStrings.get("quickmark.hour", lang)} ${formatReminderTime(hour, 0)}",
        clickLabel = AppStrings.get("quickmark.pick_hour", lang),
        modifier   = Modifier.testTag("quickmark-hour"),
        onClick    = onClick
    )
}

@Composable
private fun EmojiButton(
    emoji:    String,
    selected: Boolean,
    onClick:  () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer
             else MaterialTheme.colorScheme.surfaceVariant

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .testTag("quickmark-emoji-$emoji")
            .clip(CircleShape)
            .background(bg)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text = emoji, fontSize = EmojiSize.AvatarSmall, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CustomIconDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val lang = LocalAppLanguage.current
    var text by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(AppStrings.get("quickmark.custom_title", lang)) },
        text  = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    AppStrings.get("quickmark.custom_hint", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )
                OutlinedTextField(
                    value         = text,
                    onValueChange = { text = it },
                    keyboardOptions = TextInputKind.EMOJI.keyboardOptions,
                    keyboardActions = rememberDoneClearsFocus(),
                    placeholder   = { Text("🌿") },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                enabled = text.isNotBlank(),
                shape = MaterialTheme.shapes.small
            ) { Text(AppStrings.get("action.add", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}
