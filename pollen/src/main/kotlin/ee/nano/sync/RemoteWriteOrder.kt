package ee.nano.sync

import kotlinx.coroutines.sync.Mutex

class RemoteWriteOrder {
    internal val lock = Mutex()

    private var sequence = 0L

    private val issuedDeletes = object : LinkedHashMap<Tombstone, Long>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Tombstone, Long>?) = size > MAX_ISSUED_DELETES
    }

    @Synchronized
    internal fun now(): Long = ++sequence

    @Synchronized
    internal fun noteDeleteIssued(record: Tombstone) {
        issuedDeletes.remove(record)
        issuedDeletes[record] = ++sequence
    }

    @Synchronized
    internal fun deleteIssuedSince(record: Tombstone, calledAt: Long): Boolean = (issuedDeletes[record] ?: Long.MIN_VALUE) > calledAt

    internal companion object {
        const val MAX_ISSUED_DELETES = 1_024
    }
}
