package ee.nano.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ee.nano.ui.theme.Spacing

@Composable
fun BoxScope.UndoBar(modifier: Modifier = Modifier) {
    val controller = LocalUndoController.current
    val request by controller.pending.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val pending = request ?: return

    UndoSnackbar(
        message     = pending.message,
        actionLabel = pending.actionLabel,
        modifier    = modifier,
        onUndo      = { scope.launch { controller.undo() } }
    )
}

@Composable
internal fun BoxScope.UndoSnackbar(
    message: String,
    actionLabel: String?,
    modifier: Modifier = Modifier,
    onUndo: () -> Unit
) {
    Snackbar(
        modifier = modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(Spacing.lg),
        action = actionLabel?.let { label ->
            {
                TextButton(
                    onClick = onUndo,
                    colors  = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor)
                ) {
                    Text(label)
                }
            }
        }
    ) {
        Text(message)
    }
}
