package ee.nano.ui.common

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

data class UndoRequest(
    val id: Long,
    val message: String,
    val actionLabel: String,
    val guard: () -> Boolean,
    val onUndo: suspend () -> Unit
)

class UndoController {

    private val nextId = AtomicLong(1L)
    private val _pending = MutableStateFlow<UndoRequest?>(null)
    val pending: StateFlow<UndoRequest?> = _pending.asStateFlow()

    fun request(
        message: String,
        actionLabel: String,
        guard: () -> Boolean = { true },
        onUndo: suspend () -> Unit
    ) {
        _pending.value = UndoRequest(
            id = nextId.getAndIncrement(),
            message = message,
            actionLabel = actionLabel,
            guard = guard,
            onUndo = onUndo
        )
    }

    suspend fun undo() {
        val request = _pending.value ?: return
        _pending.value = null
        if (!request.guard()) return
        request.onUndo()
    }

    fun dismiss(id: Long) {
        if (_pending.value?.id == id) _pending.value = null
    }
}

val LocalUndoController = staticCompositionLocalOf { UndoController() }
