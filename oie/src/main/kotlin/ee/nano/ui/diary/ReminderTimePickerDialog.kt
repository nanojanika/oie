package ee.nano.ui.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import java.time.LocalTime
import java.util.Locale

internal fun formatReminderTime(hour: Int, minute: Int): String = String.format(Locale.ROOT, "%02d:%02d", hour, minute)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderTimePickerDialog(
    initialTime: String,
    onConfirm:   (String) -> Unit,
    onDismiss:   () -> Unit
) {
    val lang = LocalAppLanguage.current
    val compactHeight = rememberIsCompactHeight()
    val start = MedicationReminderTime.parseOrNull(initialTime)
        ?: MedicationReminderTime.parseOrNull(MedicationReminderTime.DEFAULT)
        ?: LocalTime.of(8, 0)
    val pickerState = rememberTimePickerState(
        initialHour   = start.hour,
        initialMinute = start.minute,
        is24Hour      = true
    )
    var chosenKeyboardEntry by rememberSaveable { mutableStateOf(false) }
    val keyboardEntry = compactHeight || chosenKeyboardEntry
    AlertDialog(
        onDismissRequest = onDismiss,
        title            = { Text(AppStrings.get("med.picker.pick_time", lang)) },
        text             = {
            Column(
                modifier            = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (keyboardEntry) TimeInput(state = pickerState) else TimePicker(state = pickerState)
                if (!compactHeight) Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                    IconButton(onClick = { chosenKeyboardEntry = !keyboardEntry }) {
                        Icon(
                            imageVector        = if (keyboardEntry) Icons.Outlined.Schedule else Icons.Outlined.Keyboard,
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
            TextButton(onClick = { onConfirm(formatReminderTime(pickerState.hour, pickerState.minute)) }) {
                Text(AppStrings.get("action.ok", lang))
            }
        },
        dismissButton    = {
            TextButton(onClick = onDismiss) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}
