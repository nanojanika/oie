package ee.nano.domain.sync

import ee.nano.domain.model.SymptomMark
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

internal class RecentDayMarkWrites(
    private val clock: () -> Long,
    private val ttlMillis: Long = TTL_MILLIS,
    private val limit: Int = LIMIT
) {
    private data class Key(val account: String?, val person: String, val date: String)
    private data class Entry(val id: Long, val at: Long)

    private val lock = SynchronizedObject()

    private val entries = LinkedHashMap<Key, Entry>()

    fun noteWritten(account: String?, person: String, mark: SymptomMark) {
        synchronized(lock) {
            entries[Key(account, person, mark.date)] = Entry(mark.id, clock())
            if (entries.size > limit) entries.remove(entries.keys.first())
        }
    }

    fun forgetDay(account: String?, person: String, date: String) {
        synchronized(lock) {
            entries.remove(Key(account, person, date))
        }
    }

    fun unseen(account: String?, person: String, date: String, shown: List<SymptomMark>): Long? = synchronized(lock) {
        val key = Key(account, person, date)
        val live = entries[key]?.takeIf { entry -> shown.none { it.id == entry.id } && clock() - entry.at <= ttlMillis }
        if (live == null) entries.remove(key)
        live?.id
    }

    private companion object {
        const val TTL_MILLIS = 60_000L
        const val LIMIT = 64
    }
}
