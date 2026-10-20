package ee.nano.domain.sync

import ee.nano.domain.model.SymptomMark

internal class RecentDayMarkWrites(
    private val clock: () -> Long,
    private val ttlMillis: Long = TTL_MILLIS,
    private val limit: Int = LIMIT
) {
    private data class Key(val account: String?, val person: String, val date: String)
    private data class Entry(val id: Long, val at: Long)

    private val entries = object : LinkedHashMap<Key, Entry>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>?): Boolean = size > limit
    }

    @Synchronized
    fun noteWritten(account: String?, person: String, mark: SymptomMark) {
        entries[Key(account, person, mark.date)] = Entry(mark.id, clock())
    }

    @Synchronized
    fun forgetDay(account: String?, person: String, date: String) {
        entries.remove(Key(account, person, date))
    }

    @Synchronized
    fun unseen(account: String?, person: String, date: String, shown: List<SymptomMark>): Long? {
        val key = Key(account, person, date)
        val live = entries[key]?.takeIf { entry -> shown.none { it.id == entry.id } && clock() - entry.at <= ttlMillis }
        if (live == null) entries.remove(key)
        return live?.id
    }

    private companion object {
        const val TTL_MILLIS = 60_000L
        const val LIMIT = 64
    }
}
