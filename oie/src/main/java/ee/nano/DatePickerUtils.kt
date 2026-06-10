package ee.nano

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateInputDialog(
    title:      String,
    initialIso: String,
    onConfirm:  (String) -> Unit,
    onDismiss:  () -> Unit
) {
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = isoToUtcMillis(initialIso)
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton    = {
            TextButton(
                onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        onConfirm(utcMillisToIso(millis))
                    }
                    onDismiss()
                }
            ) { Text("OK") }
        },
        dismissButton    = {
            TextButton(onClick = onDismiss) { Text("Tühista") }
        }
    ) {
        DatePicker(
            state          = datePickerState,
            title          = {
                Text(
                    text     = title,
                    modifier = Modifier.padding(start = 24.dp, top = 16.dp),
                    style    = MaterialTheme.typography.labelLarge
                )
            },
            showModeToggle = true
        )
    }
}

fun isoToShortDisplay(iso: String): String {
    val parts = iso.split("-")
    return if (parts.size == 3) "${parts[2]}.${parts[1]}" else iso
}

fun isoToUtcMillis(iso: String): Long? {
    val parts = iso.split("-")
    if (parts.size != 3) return null
    val year  = parts[0].toIntOrNull() ?: return null
    val month = parts[1].toIntOrNull() ?: return null
    val day   = parts[2].toIntOrNull() ?: return null
    return Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
        set(year, month - 1, day, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

fun utcMillisToIso(millis: Long): String {
    val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    cal.timeInMillis = millis
    return "%04d-%02d-%02d".format(
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH)
    )
}
