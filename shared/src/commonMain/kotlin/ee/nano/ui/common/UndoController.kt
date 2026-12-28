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
import kotlinx.atomicfu.atomic
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

val UNDO_TIMEOUT = 4.seconds

val UNDO_MAX_TIMEOUT = 2.minutes

val SCREEN_READER_UNDO_TIMEOUT = 10.seconds

fun undoTimeout(
    accessibilityManager: AccessibilityManager?,
    screenReaderTimeout: Duration? = screenReaderUndoTimeout()
): Duration {
    val recommended = accessibilityManager?.calculateRecommendedTimeoutMillis(
        UNDO_TIMEOUT.inWholeMilliseconds,
        containsIcons = false,
        containsText = true,
        containsControls = true
    )?.milliseconds ?: UNDO_TIMEOUT
    return maxOf(recommended, screenReaderTimeout ?: UNDO_TIMEOUT).coerceIn(UNDO_TIMEOUT, UNDO_MAX_TIMEOUT)
}

data class UndoOutcomeMessages(
    val nothingRestored: String,
    val restored: String? = null
)

data class UndoRequest(
    val id: Long,
    val message: String,
    val actionLabel: String?,
    val guard: () -> Boolean,
    val onUndo: suspend () -> Unit
)

class UndoController(
    private val scope: CoroutineScope,
    private val announce: (String) -> Unit = {},
    private val timeLimit: () -> Duration = { UNDO_TIMEOUT }
) {

    private val nextId = atomic(1L)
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
        outcome: UndoOutcomeMessages,
        guard: () -> Boolean = { true },
        onUndo: suspend (report: (applied: Boolean) -> Unit) -> Unit
    ): Unit = raise(message, actionLabel, guard) {
        var reported = false
        onUndo { applied ->
            if (reported) return@onUndo
            reported = true
            when {
                applied -> outcome.restored?.let(announce)
                _pending.value == null -> notify(outcome.nothingRestored)
            }
        }
    }

    fun notify(message: String): Unit = raise(message, actionLabel = null, guard = { true }) {}

    private fun raise(
        message: String,
        actionLabel: String?,
        guard: () -> Boolean,
        onUndo: suspend () -> Unit
    ) {
        val limit = timeLimit()
        val id = nextId.getAndIncrement()
        _pending.value = UndoRequest(
            id = id,
            message = message,
            actionLabel = actionLabel,
            guard = guard,
            onUndo = onUndo
        )
        announce(listOfNotNull(message, actionLabel).joinToString(", "))
        timeout?.cancel()
        timeout = scope.launch {
            delay(limit)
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

    var timeLimit: () -> Duration = { UNDO_TIMEOUT }

    var announce: (String) -> Unit = {}

    val controller = UndoController(viewModelScope, { announce(it) }) { timeLimit() }
}

@Composable
fun rememberAppUndoController(): UndoController {
    val holder: UndoViewModel = viewModel { UndoViewModel() }
    val accessibilityManager = LocalAccessibilityManager.current
    val announcer = rememberAccessibilityAnnouncer()
    DisposableEffect(holder, accessibilityManager, announcer) {
        holder.timeLimit = { undoTimeout(accessibilityManager) }
        holder.announce = announcer
        onDispose {
            holder.timeLimit = { UNDO_TIMEOUT }
            holder.announce = {}
        }
    }
    return holder.controller
}

val LocalUndoController = staticCompositionLocalOf { UndoController(CoroutineScope(Job().apply { cancel() })) }
