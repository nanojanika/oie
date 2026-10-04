package ee.nano.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

const val UNDO_TIMEOUT_MS = 4_000L

const val UNDO_MAX_TIMEOUT_MS = 120_000L

fun undoTimeoutMillis(accessibilityManager: AccessibilityManager?): Long =
    accessibilityManager
        ?.calculateRecommendedTimeoutMillis(
            UNDO_TIMEOUT_MS,
            containsIcons = false,
            containsText = true,
            containsControls = true
        )
        ?.coerceIn(UNDO_TIMEOUT_MS, UNDO_MAX_TIMEOUT_MS)
        ?: UNDO_TIMEOUT_MS

data class UndoRequest(
    val id: Long,
    val message: String,
    val actionLabel: String?,
    val guard: () -> Boolean,
    val onUndo: suspend () -> Unit
)

class UndoController(
    private val scope: CoroutineScope,
    private val timeoutMillis: () -> Long = { UNDO_TIMEOUT_MS }
) {

    private val nextId = AtomicLong(1L)
    private var timeout: Job? = null
    private val _pending = MutableStateFlow<UndoRequest?>(null)
    val pending: StateFlow<UndoRequest?> = _pending.asStateFlow()

    fun request(
        message: String,
        actionLabel: String,
        guard: () -> Boolean = { true },
        onUndo: suspend () -> Unit
    ): Unit = raise(message, actionLabel, guard, onUndo)

    fun requestReported(
        message: String,
        actionLabel: String,
        nothingRestoredMessage: String,
        guard: () -> Boolean = { true },
        onUndo: suspend (report: (applied: Boolean) -> Unit) -> Unit
    ): Unit = raise(message, actionLabel, guard) {
        var reported = false
        onUndo { applied ->
            if (reported) return@onUndo
            reported = true
            if (!applied && _pending.value == null) notify(nothingRestoredMessage)
        }
    }

    fun notify(message: String): Unit = raise(message, actionLabel = null, guard = { true }) {}

    private fun raise(
        message: String,
        actionLabel: String?,
        guard: () -> Boolean,
        onUndo: suspend () -> Unit
    ) {
        val millis = timeoutMillis()
        val id = nextId.getAndIncrement()
        _pending.value = UndoRequest(
            id = id,
            message = message,
            actionLabel = actionLabel,
            guard = guard,
            onUndo = onUndo
        )
        timeout?.cancel()
        timeout = scope.launch {
            delay(millis)
            dismiss(id)
        }
    }

    suspend fun undo() {
        val request = _pending.value ?: return
        _pending.value = null
        timeout?.cancel()
        if (!request.guard()) return
        request.onUndo()
    }

    fun dismiss(id: Long) {
        if (_pending.value?.id != id) return
        _pending.value = null
        timeout?.cancel()
    }
}

class UndoViewModel : ViewModel() {

    @Volatile
    var timeoutMillis: () -> Long = { UNDO_TIMEOUT_MS }

    val controller = UndoController(viewModelScope) { timeoutMillis() }
}

@Composable
fun rememberAppUndoController(): UndoController {
    val holder: UndoViewModel = viewModel()
    val accessibilityManager = LocalAccessibilityManager.current
    DisposableEffect(holder, accessibilityManager) {
        holder.timeoutMillis = { undoTimeoutMillis(accessibilityManager) }
        onDispose { holder.timeoutMillis = { UNDO_TIMEOUT_MS } }
    }
    return holder.controller
}

val LocalUndoController = staticCompositionLocalOf { UndoController(CoroutineScope(Job().apply { cancel() })) }
