package ee.nano.sync

import ee.nano.domain.model.OwnDocIdentity
import ee.nano.domain.sync.OwnCollection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal class OwnSnapshots {
    private val last = HashMap<String, Map<Long, OwnDocIdentity?>>()
    private val removed = HashMap<String, Map<Long, OwnDocIdentity>>()

    private val _collections = MutableStateFlow<Map<String, OwnCollection>>(emptyMap())
    val collections: StateFlow<Map<String, OwnCollection>> = _collections.asStateFlow()

    private val _removed = MutableStateFlow<Map<String, Set<Long>>>(emptyMap())
    val removedDocuments: StateFlow<Map<String, Set<Long>>> = _removed.asStateFlow()

    private var roomCheck = false

    fun restart(collection: String) {
        last.remove(collection)
        if (collection == OWN_COURSE_COLLECTION) roomCheck = true
    }

    fun rearmRoomCheck() {
        roomCheck = true
    }

    fun roomCheckDue(): Boolean = roomCheck

    fun takeRoomCheck(): OwnCollection? =
        _collections.value[OWN_COURSE_COLLECTION]?.takeIf { roomCheck && it.fromServer }?.also { roomCheck = false }

    fun failed(collection: String) {
        _collections.update { it - collection }
    }

    fun note(collection: String, fromServer: Boolean, docs: Map<Long, OwnDocIdentity?>) {
        val before = last[collection]
        val pending = HashMap(removed[collection].orEmpty())
        pending.keys.removeAll(docs.keys)
        if (fromServer && before != null) {
            before.forEach { (id, identity) -> if (id !in docs && identity != null) pending[id] = identity }
        }
        if (pending.isEmpty()) removed.remove(collection) else removed[collection] = pending
        last[collection] = if (fromServer || before == null) docs else before + docs
        _collections.update { it + (collection to OwnCollection(docs.keys, fromServer, docs.values.filterNotNull().toSet())) }
        _removed.value = removed.mapValues { (_, gone) -> gone.keys }
    }

    fun take(ready: (OwnDocIdentity) -> Boolean): List<OwnDocIdentity> {
        val taken = removed.values.flatMap { it.values }.filter(ready)
        removed.keys.toList().forEach { collection ->
            removed[collection] = removed.getValue(collection).filterValues { it !in taken }
        }
        removed.values.removeAll { it.isEmpty() }
        _removed.value = removed.mapValues { (_, gone) -> gone.keys }
        return taken
    }

    fun clear() {
        last.clear()
        removed.clear()
        roomCheck = false
        _collections.value = emptyMap()
        _removed.value = emptyMap()
    }
}

internal const val OWN_COURSE_COLLECTION = "medicationEntries"
