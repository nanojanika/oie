package ee.nano.ui.diary

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

@Composable
internal fun DeleteConfirmDialog(
    title:         String,
    body:          String,
    confirmLabel:  String,
    cancelLabel:   String,
    onConfirm:     () -> Unit,
    onDismiss:     () -> Unit,
    testTagPrefix: String? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title            = { Text(title) },
        text             = { Text(body) },
        confirmButton    = {
            Button(
                onClick  = onConfirm,
                modifier = if (testTagPrefix != null) Modifier.testTag("$testTagPrefix-confirm") else Modifier,
                colors   = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text(confirmLabel) }
        },
        dismissButton    = {
            TextButton(
                onClick  = onDismiss,
                modifier = if (testTagPrefix != null) Modifier.testTag("$testTagPrefix-cancel") else Modifier
            ) { Text(cancelLabel) }
        }
    )
}
