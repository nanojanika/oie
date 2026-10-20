package ee.nano.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

suspend inline fun <T> fallbackOnError(fallback: T, what: String, block: () -> T): T =
    try {
        block()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        AppLog.w(FALLBACK_TAG, "$what failed; using the fallback", e)
        fallback
    } catch (e: Exception) {
        AppLog.w(FALLBACK_TAG, "$what failed; using the fallback", e)
        fallback
    }

@PublishedApi
internal const val FALLBACK_TAG = "Fallback"
