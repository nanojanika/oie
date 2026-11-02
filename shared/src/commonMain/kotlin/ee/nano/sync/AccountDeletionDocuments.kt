package ee.nano.sync

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

internal class AccountDeletionDocuments {
    private val lock = SynchronizedObject()
    private val keys = HashSet<String>()
    private val canonical = HashMap<String, Long>()

    fun read(path: String, canonicalId: () -> Long?) {
        if (path.substringAfterLast('/').toLongOrNull() != null) return
        val id = canonicalId() ?: return
        synchronized(lock) { canonical[path] = id }
    }

    fun deleting(paths: Iterable<String>) = synchronized(lock) {
        paths.forEach { path ->
            val key = keyOfPath(path) ?: return@forEach
            keys.add(key)
            canonical[path]?.let { keys.add(key.substringBeforeLast('/') + "/" + it) }
        }
    }

    fun marksOf(paths: Iterable<String>): Map<Pair<String, String>, Set<Long>> = synchronized(lock) {
        val marks = HashMap<Pair<String, String>, MutableSet<Long>>()
        paths.forEach { path ->
            val (person, collection, docId) = keyOfPath(path)?.split('/') ?: return@forEach
            val id = docId.toLongOrNull() ?: canonical[path] ?: return@forEach
            marks.getOrPut(person to collection) { HashSet() }.add(id)
        }
        marks
    }

    fun sent(person: String, collection: String, docId: Long) {
        synchronized(lock) { keys.remove(keyOf(person, collection, docId.toString())) }
    }

    fun forget(paths: Iterable<String>) = synchronized(lock) {
        paths.forEach { path ->
            val key = keyOfPath(path) ?: return@forEach
            keys.remove(key)
            canonical[path]?.let { keys.remove(key.substringBeforeLast('/') + "/" + it) }
        }
    }

    fun has(person: String, collection: String, docId: Long): Boolean =
        synchronized(lock) { keyOf(person, collection, docId.toString()) in keys }

    private companion object {
        fun keyOf(person: String, collection: String, docId: String) = "$person/$collection/$docId"

        fun keyOfPath(path: String): String? {
            val parts = path.split('/')
            val mark = parts.firstOrNull() == MARKS &&
                (parts.size == OWN_PARTS || (parts.size == DEPENDENT_PARTS && parts[2] == DEPENDENTS))
            return if (mark) parts.takeLast(KEY_PARTS).joinToString("/") else null
        }

        const val MARKS = "marks"
        const val DEPENDENTS = "dependents"
        const val OWN_PARTS = 4
        const val DEPENDENT_PARTS = 6
        const val KEY_PARTS = 3
    }
}
