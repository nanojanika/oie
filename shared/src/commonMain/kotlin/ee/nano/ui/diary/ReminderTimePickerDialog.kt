package ee.nano.ui.diary

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.theme.AppIcons
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import kotlinx.datetime.LocalTime

internal fun formatReminderTime(hour: Int, minute: Int): String =
    "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

@Composable
fun ReminderTimePickerDialog(
    initialTime: String,
    onConfirm:   (String) -> Unit,
    onDismiss:   () -> Unit
) {
    val lang = LocalAppLanguage.current
    val start = MedicationReminderTime.parseOrNull(initialTime)
        ?: MedicationReminderTime.parseOrNull(MedicationReminderTime.DEFAULT)
        ?: LocalTime(8, 0)
    TimePicker24hDialog(
        title         = AppStrings.get("med.picker.pick_time", lang),
        initialHour   = start.hour,
        initialMinute = start.minute,
        onConfirm     = { hour, minute -> onConfirm(formatReminderTime(hour, minute)) },
        onDismiss     = onDismiss
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimePicker24hDialog(
    title:         String,
    initialHour:   Int,
    initialMinute: Int,
    onConfirm:     (hour: Int, minute: Int) -> Unit,
    onDismiss:     () -> Unit,
    note:          String? = null
) {
    val lang = LocalAppLanguage.current
    val compactHeight = rememberIsCompactHeight()
    val pickerState = rememberTimePickerState(
        initialHour   = initialHour,
        initialMinute = initialMinute,
        is24Hour      = true
    )
    var chosenKeyboardEntry by rememberSaveable { mutableStateOf(false) }
    val keyboardEntry = compactHeight || chosenKeyboardEntry
    AlertDialog(
        onDismissRequest = onDismiss,
        title            = { Text(title) },
        text             = {
            Column(
                modifier            = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (note != null) {
                    Text(
                        text     = note,
                        style    = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.sm)
                    )
                }
                if (keyboardEntry) TimeInput(state = pickerState) else TimePicker(state = pickerState)
                if (!compactHeight) Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                    IconButton(onClick = { chosenKeyboardEntry = !keyboardEntry }) {
                        Icon(
                            imageVector        = if (keyboardEntry) AppIcons.ScheduleOutlined else AppIcons.KeyboardOutlined,
                            contentDescription = AppStrings.get(
                                if (keyboardEntry) "med.picker.time_dial" else "med.picker.time_keyboard",
                                lang
                            )
                        )
                    }
                }
            }
        },
        confirmButton    = {
            TextButton(onClick = { onConfirm(pickerState.hour, pickerState.minute) }, shape = MaterialTheme.shapes.small) {
                Text(AppStrings.get("action.ok", lang))
            }
        },
        dismissButton    = {
            TextButton(onClick = onDismiss, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}

@Composable
internal fun TimePickerButton(
    text:       String,
    clickLabel: String,
    modifier:   Modifier = Modifier,
    onClick:    () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MIN_TOUCH_TARGET)
            .clip(MaterialTheme.shapes.small)
            .border(ButtonDefaults.outlinedButtonBorder(enabled = true), MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
            .padding(ButtonDefaults.ContentPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val contentColor = MaterialTheme.colorScheme.primary
        Icon(AppIcons.Schedule, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(Spacing.sm))
        Text(text, style = MaterialTheme.typography.labelLarge, color = contentColor, modifier = Modifier.weight(1f))
    }
}
