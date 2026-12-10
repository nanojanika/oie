package ee.nano.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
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
    Surface(
        modifier        = modifier
            .align(Alignment.BottomCenter)
            .padding(Spacing.lg)
            .widthIn(max = SNACKBAR_MAX_WIDTH)
            .fillMaxWidth(),
        shape           = SnackbarDefaults.shape,
        color           = SnackbarDefaults.color,
        contentColor    = SnackbarDefaults.contentColor,
        shadowElevation = SNACKBAR_ELEVATION
    ) {
        ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
            MessageAndAction(message) {
                actionLabel?.let { label ->
                    TextButton(
                        onClick = onUndo,
                        colors  = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(label)
                    }
                }
            }
        }
    }
}

private val SNACKBAR_MAX_WIDTH = 600.dp

private val SNACKBAR_ELEVATION = 6.dp

private val ONE_LINE_MIN_HEIGHT = 48.dp

@Composable
private fun MessageAndAction(message: String, action: @Composable () -> Unit) {
    Layout(content = { Text(message); action() }) { measurables, constraints ->
        val start = Spacing.lg.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val button = measurables.getOrNull(1)?.measure(loose)
        val end = if (button == null) Spacing.lg.roundToPx() else Spacing.sm.roundToPx()
        val buttonWidth = button?.width ?: 0
        val buttonHeight = button?.height ?: 0
        val textWidth = measurables[0].maxIntrinsicWidth(Constraints.Infinity)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else start + textWidth + buttonWidth + end
        val oneLine = button == null || start + textWidth + buttonWidth + end <= width
        val textMax = (width - start - end - if (oneLine) buttonWidth else 0).coerceAtLeast(0)
        val text = measurables[0].measure(loose.copy(maxWidth = textMax))
        val edge = Spacing.md.roundToPx()
        if (oneLine) {
            val height = maxOf(ONE_LINE_MIN_HEIGHT.roundToPx(), text.height + 2 * edge, buttonHeight)
            layout(width, height) {
                text.placeRelative(start, (height - text.height) / 2)
                button?.placeRelative(width - end - buttonWidth, (height - buttonHeight) / 2)
            }
        } else {
            val buttonTop = edge + text.height
            layout(width, buttonTop + buttonHeight + Spacing.xs.roundToPx()) {
                text.placeRelative(start, edge)
                button.placeRelative(width - end - buttonWidth, buttonTop)
            }
        }
    }
}
