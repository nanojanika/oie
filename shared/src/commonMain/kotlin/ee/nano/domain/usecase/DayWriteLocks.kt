package ee.nano.domain.usecase

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class DayWriteLocks {
    private class Lock {
        val mutex = Mutex()
        var users = 0
    }

    private val locks = HashMap<String, Lock>()
    private val guard = SynchronizedObject()

    suspend fun <T> withDayLock(date: String, targetUid: String?, block: suspend () -> T): T {
        val key = "${targetUid.orEmpty()}|$date"
        val lock = synchronized(guard) { locks.getOrPut(key) { Lock() }.also { it.users++ } }
        try {
            return lock.mutex.withLock { block() }
        } finally {
            synchronized(guard) { if (--lock.users == 0) locks.remove(key) }
        }
    }

    internal val heldDays: Int get() = synchronized(guard) { locks.size }
}
