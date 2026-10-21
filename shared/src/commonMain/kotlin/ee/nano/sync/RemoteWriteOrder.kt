package ee.nano.sync

import kotlinx.coroutines.sync.Mutex
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

class RemoteWriteOrder {
    internal val lock = Mutex()
    private val stateLock = SynchronizedObject()

    private var sequence = 0L

    private val issuedDeletes = LinkedHashMap<Tombstone, Long>()

    internal fun now(): Long = synchronized(stateLock) { ++sequence }

    internal fun noteDeleteIssued(record: Tombstone) = synchronized(stateLock) {
        issuedDeletes.remove(record)
        issuedDeletes[record] = ++sequence
        if (issuedDeletes.size > MAX_ISSUED_DELETES) issuedDeletes.remove(issuedDeletes.keys.first())
    }

    internal fun deleteIssuedSince(record: Tombstone, calledAt: Long): Boolean = synchronized(stateLock) {
        (issuedDeletes[record] ?: Long.MIN_VALUE) > calledAt
    }

    internal companion object {
        const val MAX_ISSUED_DELETES = 1_024
    }
}
