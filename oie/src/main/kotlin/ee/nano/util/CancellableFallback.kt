package ee.nano.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

suspend inline fun <T> fallbackOnError(fallback: T, block: () -> T): T =
    try {
        block()
    } catch (_: CancellationException) {
        currentCoroutineContext().ensureActive()
        fallback
    } catch (_: Exception) {
        fallback
    }
