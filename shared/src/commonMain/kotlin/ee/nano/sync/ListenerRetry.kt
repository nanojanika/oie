package ee.nano.sync

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

import ee.nano.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class ListenerRetry(
    private val scope: CoroutineScope,
    private val baseDelayMs: Long = BASE_DELAY_MS,
    private val maxDelayMs: Long = MAX_DELAY_MS,
    private val maxAttempts: Int = MAX_ATTEMPTS
) {
    private val lock = SynchronizedObject()
    private val stopped = mutableMapOf<String, () -> Unit>()
    private val failures = mutableMapOf<String, Int>()
    private val jobs = mutableMapOf<String, Job>()

    fun failed(key: String, register: () -> Unit) {
        synchronized(lock) {
            jobs.remove(key)?.cancel()
            stopped[key] = register
            val attempt = (failures[key] ?: 0) + 1
            failures[key] = attempt
            if (attempt > maxAttempts) {
                AppLog.w(TAG, "Listener stays stopped after $maxAttempts retries") { key }
                return
            }
            val wait = (baseDelayMs shl (attempt - 1).coerceAtMost(MAX_SHIFT)).coerceAtMost(maxDelayMs)
            jobs[key] = scope.launch {
                delay(wait)
                val again = synchronized(lock) {
                    jobs.remove(key)
                    stopped.remove(key)
                } ?: return@launch
                again()
            }
        }
    }

    fun delivered(key: String) {
        synchronized(lock) { failures.remove(key) }
    }

    fun retryNow() {
        val all = synchronized(lock) {
            jobs.values.forEach { it.cancel() }
            jobs.clear()
            failures.clear()
            stopped.values.toList().also { stopped.clear() }
        }
        all.forEach { it() }
    }

    fun restartGivenUp(key: String? = null) {
        val again = synchronized(lock) {
            val keys = stopped.keys.filter { (key == null || it == key) && (failures[it] ?: 0) > maxAttempts }
            keys.mapNotNull { k ->
                failures.remove(k)
                stopped.remove(k)
            }
        }
        again.forEach { it() }
    }

    fun isStopped(key: String): Boolean = synchronized(lock) { key in stopped }

    fun cancel(key: String) {
        synchronized(lock) {
            jobs.remove(key)?.cancel()
            stopped.remove(key)
            failures.remove(key)
        }
    }

    fun cancelAll() {
        synchronized(lock) {
            jobs.values.forEach { it.cancel() }
            jobs.clear()
            stopped.clear()
            failures.clear()
        }
    }

    companion object {
        private const val TAG = "ListenerRetry"
        internal const val BASE_DELAY_MS = 2_000L
        internal const val MAX_DELAY_MS = 60_000L
        internal const val MAX_ATTEMPTS = 6
        private const val MAX_SHIFT = 20
    }
}
