package ee.nano.ui.diary

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.ui.common.rememberIsLandscape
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
    val isLandscape = rememberIsLandscape()
    val start = MedicationReminderTime.parseOrNull(initialTime)
        ?: MedicationReminderTime.parseOrNull(MedicationReminderTime.DEFAULT)
        ?: LocalTime.of(8, 0)
    val pickerState = rememberTimePickerState(
        initialHour   = start.hour,
        initialMinute = start.minute,
        is24Hour      = true
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title            = { Text(AppStrings.get("med.picker.pick_time", lang)) },
        text             = { if (isLandscape) TimeInput(state = pickerState) else TimePicker(state = pickerState) },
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
