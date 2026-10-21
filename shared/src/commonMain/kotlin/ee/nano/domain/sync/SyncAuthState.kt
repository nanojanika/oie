package ee.nano.domain.sync

import kotlinx.coroutines.flow.StateFlow

interface SyncAuthState {
    val isAvailable: StateFlow<Boolean>
    val currentUid: StateFlow<String?>
    val lastError: StateFlow<String?>

    suspend fun awaitCurrentUid(timeoutMillis: Long = 5000L): String?
    fun clearLastError()
}
