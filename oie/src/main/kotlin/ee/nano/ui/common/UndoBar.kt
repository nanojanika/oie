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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val UNDO_TIMEOUT_MS = 4_000L

@Composable
fun BoxScope.UndoBar(modifier: Modifier = Modifier) {
    val controller = LocalUndoController.current
    val request by controller.pending.collectAsState()
    val scope = rememberCoroutineScope()

    val pending = request ?: return

    LaunchedEffect(pending.id) {
        delay(UNDO_TIMEOUT_MS)
        controller.dismiss(pending.id)
    }

    Snackbar(
        modifier = modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(16.dp),
        action = {
            TextButton(
                onClick = { scope.launch { controller.undo() } },
                colors  = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor)
            ) {
                Text(pending.actionLabel)
            }
        }
    ) {
        Text(pending.message)
    }
}
