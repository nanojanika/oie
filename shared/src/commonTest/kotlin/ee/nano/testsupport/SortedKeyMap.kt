package ee.nano.testsupport

internal class SortedKeyMap<K : Comparable<K>, V>() : AbstractMutableMap<K, V>() {

    constructor(from: Map<K, V>) : this() {
        putAll(from)
    }

    private class Entry<K, V>(override val key: K, override var value: V) : MutableMap.MutableEntry<K, V> {
        override fun setValue(newValue: V): V {
            val old = value
            value = newValue
            return old
        }
    }

    private val sorted = mutableListOf<Entry<K, V>>()

    private fun indexOf(key: K): Int = sorted.binarySearch { it.key.compareTo(key) }

    override val size: Int get() = sorted.size

    override fun containsKey(key: K): Boolean = indexOf(key) >= 0

    override fun get(key: K): V? = indexOf(key).let { if (it >= 0) sorted[it].value else null }

    override fun put(key: K, value: V): V? {
        val index = indexOf(key)
        if (index >= 0) return sorted[index].setValue(value)
        sorted.add(-index - 1, Entry(key, value))
        return null
    }

    override fun remove(key: K): V? = indexOf(key).let { if (it >= 0) sorted.removeAt(it).value else null }

    override fun clear() = sorted.clear()

    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> = EntrySet()

    private inner class EntrySet : AbstractMutableSet<MutableMap.MutableEntry<K, V>>() {
        override val size: Int get() = sorted.size

        override fun add(element: MutableMap.MutableEntry<K, V>): Boolean =
            throw UnsupportedOperationException("put a key instead of adding an entry")

        override fun iterator(): MutableIterator<MutableMap.MutableEntry<K, V>> = sorted.iterator()
    }
}
