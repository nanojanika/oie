package ee.nano.sync

import com.google.firebase.firestore.DocumentSnapshot
import ee.nano.data.remote.FirestoreFields
import java.util.concurrent.ConcurrentHashMap

internal class AccountDeletionDocuments {
    private val keys: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val canonical = ConcurrentHashMap<String, Long>()

    fun read(doc: DocumentSnapshot) {
        if (doc.id.toLongOrNull() != null) return
        doc.getLong(FirestoreFields.ID)?.let { canonical[doc.reference.path] = it }
    }

    fun deleting(paths: Iterable<String>) {
        paths.forEach { path ->
            val key = keyOfPath(path) ?: return@forEach
            keys.add(key)
            canonical[path]?.let { keys.add(key.substringBeforeLast('/') + "/" + it) }
        }
    }

    fun marksOf(paths: Iterable<String>): Map<Pair<String, String>, Set<Long>> {
        val marks = HashMap<Pair<String, String>, MutableSet<Long>>()
        paths.forEach { path ->
            val (person, collection, docId) = keyOfPath(path)?.split('/') ?: return@forEach
            val id = docId.toLongOrNull() ?: canonical[path] ?: return@forEach
            marks.getOrPut(person to collection) { HashSet() }.add(id)
        }
        return marks
    }

    fun has(person: String, collection: String, docId: Long): Boolean = keyOf(person, collection, docId.toString()) in keys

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
