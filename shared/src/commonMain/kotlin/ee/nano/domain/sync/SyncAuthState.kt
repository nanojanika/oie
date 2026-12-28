package ee.nano.domain.sync

import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

interface SyncAuthState {
    val isAvailable: StateFlow<Boolean>
    val currentUid: StateFlow<String?>
    val lastError: StateFlow<String?>

    suspend fun awaitCurrentUid(timeout: Duration = 5.seconds): String?
    fun clearLastError()
}
