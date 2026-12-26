package ee.nano.sync

import ee.nano.sync.CommandOutcome.FAILED
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal fun runRelationCommand(
    scope: CoroutineScope,
    errorKey: String,
    lastError: StateFlow<String?>,
    setLastError: (String?) -> Unit,
    command: suspend () -> CommandOutcome,
) {
    scope.launch {
        val outcome = try {
            command()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Relation command could not start", e)
            FAILED
        }
        when {
            outcome == FAILED -> setLastError(errorKey)
            lastError.value == errorKey -> setLastError(null)
        }
    }
}

private const val TAG = "RelationCommandRunner"
