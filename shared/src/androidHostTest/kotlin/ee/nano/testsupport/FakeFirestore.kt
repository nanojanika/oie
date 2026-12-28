package ee.nano.testsupport

import android.util.SparseArray
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FirebaseFirestore as NativeFirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import dev.gitlive.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.QueryDocumentSnapshot
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.SnapshotMetadata
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import java.util.concurrent.Executor
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.unmockkConstructor
import io.mockk.verify

class FakeFirestore {

    enum class Op { SET, UPDATE, DELETE }

    enum class On {
        ALL, READ, WRITE, SET, UPDATE, DELETE;

        internal fun matches(access: On): Boolean =
            this == ALL || this == access || (this == WRITE && access in setOf(SET, UPDATE, DELETE))
    }

    data class Write(
        val op: Op,
        val path: String,
        val data: Map<String, Any?>? = null,
        val merge: Boolean = false,
        val batched: Boolean = false
    )

    val nativeDb: NativeFirebaseFirestore = mockk()
    val db: FirebaseFirestore = commonFirestore(nativeDb)

    private val notFound: FirebaseFirestoreException = firestoreError("NOT_FOUND", "No document to update")

    private val store = mutableMapOf<String, Map<String, Any?>>()
    private val faults = mutableMapOf<String, Fault>()
    private val readHooks = mutableMapOf<String, ReadHook>()
    private val applied = mutableListOf<Write>()
    private val listeners = mutableListOf<Listener>()
    private var deliveringError = false
    private val documentRefs = mutableMapOf<String, DocumentReference>()
    private val collectionRefs = mutableMapOf<String, CollectionReference>()
    private var autoIds = 0

    val writes: List<Write> get() = applied.toList()

    val issued: List<Write> get() = issuedWrites.toList()
    private val issuedWrites = mutableListOf<Write>()

    val batches: List<List<String>> get() = committedBatches.toList()
    private val committedBatches = mutableListOf<List<String>>()

    val activeListenerPaths: List<String> get() = listeners.filter { !it.removed && !it.failed }.map { it.path }

    val removedListenerPaths: List<String> get() = listeners.filter { it.removed }.map { it.path }

    init {
        every { nativeDb.collection(any()) } answers { collection(firstArg()) }
        every { nativeDb.batch() } answers { newBatch() }
        every { nativeDb.waitForPendingWrites() } answers { Tasks.forResult(null) }
    }

    fun seed(path: String, data: Map<String, Any?> = emptyMap()) {
        store[path] = copyOf(data)
    }

    fun remove(path: String) {
        store.remove(path)
    }

    fun data(path: String): Map<String, Any?>? = store[path]?.let(::copyOf)

    fun verifyServerRead(path: String) {
        verify { document(path).get(Source.SERVER) }
    }

    fun fail(
        path: String,
        error: Exception = RuntimeException("offline"),
        on: On = On.ALL,
        whenData: ((Map<String, Any?>) -> Boolean)? = null
    ) {
        faults[path] = Fault(on, error, whenData)
    }

    fun hang(path: String, on: On = On.ALL) {
        faults[path] = Fault(on, error = null)
    }

    fun onRead(path: String, hook: (call: Int) -> Exception?) {
        readHooks[path] = ReadHook(hook)
    }

    fun emit(path: String, fromCache: Boolean = false, pendingWrites: Boolean = false) =
        deliver(path, null, fromCache, pendingWrites)

    fun emitError(path: String, error: FirebaseFirestoreException = mockk(name = "listen error", relaxed = true)) = deliver(path, error)

    private fun collection(path: String): CollectionReference = collectionRefs.getOrPut(path) {
        mockk<CollectionReference>().also { c ->
            every { c.path } returns path
            every { c.id } returns path.substringAfterLast('/')
            every { c.document(any()) } answers { document("$path/${firstArg<String>()}") }
            every { c.document() } answers { document("$path/auto-${++autoIds}") }
            every { c.get() } answers { read(path) { querySnapshot(path) } }
            every { c.get(any<Source>()) } answers { read(path) { querySnapshot(path) } }
            every { c.addSnapshotListener(any<EventListener<QuerySnapshot>>()) } answers {
                register(path, isDocument = false, firstArg())
            }
            every { c.addSnapshotListener(any<MetadataChanges>(), any<EventListener<QuerySnapshot>>()) } answers {
                register(path, isDocument = false, secondArg(), metadataChanges = firstArg<MetadataChanges>() == MetadataChanges.INCLUDE)
            }
            every { c.firestore } returns nativeDb
            every {
                c.addSnapshotListener(any<Executor>(), any<MetadataChanges>(), any<EventListener<QuerySnapshot>>())
            } answers {
                register(
                    path,
                    isDocument = false,
                    listener = thirdArg(),
                    metadataChanges = secondArg<MetadataChanges>() == MetadataChanges.INCLUDE,
                )
            }
        }
    }

    private fun document(path: String): DocumentReference = documentRefs.getOrPut(path) {
        mockk<DocumentReference>().also { d ->
            every { d.firestore } returns nativeDb
            every { d.path } returns path
            every { d.id } returns path.substringAfterLast('/')
            every { d.collection(any()) } answers { collection("$path/${firstArg<String>()}") }
            every { d.set(any()) } answers { commit(listOf(Write(Op.SET, path, copyOf(firstArg())))) }
            every { d.set(any(), any<SetOptions>()) } answers {
                commit(listOf(Write(Op.SET, path, copyOf(firstArg()), merge = true)))
            }
            every { d.update(any<Map<String, Any>>()) } answers { commit(listOf(Write(Op.UPDATE, path, copyOf(firstArg())))) }
            every { d.update(any<String>(), any(), *anyVararg()) } answers {
                commit(listOf(Write(Op.UPDATE, path, fieldPairs(args))))
            }
            every { d.delete() } answers { commit(listOf(Write(Op.DELETE, path))) }
            every { d.get() } answers { read(path) { documentSnapshot(path) } }
            every { d.get(any<Source>()) } answers { read(path) { documentSnapshot(path) } }
            every { d.addSnapshotListener(any<EventListener<DocumentSnapshot>>()) } answers {
                register(path, isDocument = true, firstArg())
            }
            every {
                d.addSnapshotListener(any<Executor>(), any<MetadataChanges>(), any<EventListener<DocumentSnapshot>>())
            } answers {
                register(
                    path,
                    isDocument = true,
                    listener = thirdArg(),
                    metadataChanges = secondArg<MetadataChanges>() == MetadataChanges.INCLUDE,
                )
            }
        }
    }

    private fun newBatch(): WriteBatch {
        val pending = mutableListOf<Write>()
        var committed = false
        val batch = mockk<WriteBatch>()
        fun stage(w: Write): WriteBatch {
            check(!committed) { "A write batch can no longer be used after commit() has been called." }
            pending += w.copy(batched = true)
            return batch
        }
        every { batch.set(any(), any()) } answers { stage(Write(Op.SET, pathOf(firstArg()), copyOf(secondArg()))) }
        every { batch.set(any(), any(), any<SetOptions>()) } answers {
            stage(Write(Op.SET, pathOf(firstArg()), copyOf(secondArg()), merge = true))
        }
        every { batch.update(any(), any<Map<String, Any>>()) } answers {
            stage(Write(Op.UPDATE, pathOf(firstArg()), copyOf(secondArg())))
        }
        every { batch.update(any(), any<String>(), any(), *anyVararg()) } answers {
            stage(Write(Op.UPDATE, pathOf(firstArg()), fieldPairs(args.drop(1))))
        }
        every { batch.delete(any()) } answers { stage(Write(Op.DELETE, pathOf(firstArg()))) }
        every { batch.commit() } answers {
            check(!committed) { "A write batch can no longer be used after commit() has been called." }
            committed = true
            if (pending.size > MAX_BATCH_WRITES) {
                Tasks.forException(firestoreError("INVALID_ARGUMENT", "Maximum $MAX_BATCH_WRITES writes allowed per request"))
            } else {
                commit(pending.toList()).also { if (it.isSuccessful) committedBatches += listOf(pending.map { w -> w.path }) }
            }
        }
        return batch
    }

    private fun commit(ws: List<Write>): Task<Void> {
        issuedWrites += ws
        val staged = HashMap(store)
        for (w in ws) {
            faultAt(w.path)?.takeIf { it.on.matches(accessOf(w.op)) && it.appliesTo(w.data) }?.let { return it.task() }
            if (!apply(staged, w)) {
                return Tasks.forException(notFound)
            }
        }
        store.clear()
        store.putAll(staged)
        applied += ws
        return Tasks.forResult(null)
    }

    private fun apply(target: MutableMap<String, Map<String, Any?>>, w: Write): Boolean {
        when (w.op) {
            Op.SET -> target[w.path] = if (w.merge) target[w.path].orEmpty() + w.data!! else w.data!!
            Op.UPDATE -> target[w.path] = (target[w.path] ?: return false) + w.data!!
            Op.DELETE -> target.remove(w.path)
        }
        return true
    }

    private fun <T> read(path: String, result: () -> T): Task<T> {
        readHooks[path]?.next()?.let { return Tasks.forException(it) }
        return faultAt(path)?.takeIf { it.on.matches(On.READ) && it.whenData == null }?.task() ?: Tasks.forResult(result())
    }

    private fun faultAt(path: String): Fault? = faults[path] ?: faults[path.substringBeforeLast('/') + "/*"]

    private fun accessOf(op: Op): On = when (op) {
        Op.SET -> On.SET
        Op.UPDATE -> On.UPDATE
        Op.DELETE -> On.DELETE
    }

    private fun documentSnapshot(path: String, fromCache: Boolean = false, pendingWrites: Boolean = false): DocumentSnapshot {
        val fields = store[path]?.let(::copyOf)
        val ref = document(path)
        val snap = mockk<DocumentSnapshot>()
        every { snap.metadata } returns mockk<SnapshotMetadata> {
            every { isFromCache } returns fromCache
            every { hasPendingWrites() } returns pendingWrites
        }
        every { snap.id } returns path.substringAfterLast('/')
        every { snap.reference } returns ref
        every { snap.exists() } returns (fields != null)
        @Suppress("UNCHECKED_CAST")
        every { snap.data } returns fields as Map<String, Any>?
        every { snap.getData(any<DocumentSnapshot.ServerTimestampBehavior>()) } returns fields
        every { snap.get(any<String>()) } answers { fields?.get(firstArg()) }
        every { snap.get(any<String>(), any<DocumentSnapshot.ServerTimestampBehavior>()) } answers { fields?.get(firstArg()) }
        every { snap.contains(any<String>()) } answers { fields?.containsKey(firstArg()) == true }
        every { snap.getString(any()) } answers { fields?.get(firstArg()) as? String }
        every { snap.getBoolean(any()) } answers { fields?.get(firstArg()) as? Boolean }
        every { snap.getLong(any()) } answers { (fields?.get(firstArg()) as? Number)?.toLong() }
        return snap
    }

    private fun collectionState(path: String): Map<String, Map<String, Any?>> =
        store.filterKeys { it.startsWith("$path/") && '/' !in it.removePrefix("$path/") }.mapValues { copyOf(it.value) }

    private fun querySnapshot(
        path: String,
        fromCache: Boolean = false,
        previous: Map<String, Map<String, Any?>>? = null,
        pendingWrites: Boolean = false
    ): QuerySnapshot {
        val state = collectionState(path)
        val docs = state.keys.sorted().map { documentSnapshot(it) }
        val before = previous.orEmpty()
        val changes = (state.keys + before.keys).sorted().mapNotNull { key ->
            when {
                key !in before -> DocumentChange.Type.ADDED
                key !in state -> DocumentChange.Type.REMOVED
                state[key] != before[key] -> DocumentChange.Type.MODIFIED
                else -> null
            }?.let { documentChange(key, it) }
        }
        val meta = mockk<SnapshotMetadata> {
            every { isFromCache } returns fromCache
            every { hasPendingWrites() } returns pendingWrites
        }
        return mockk {
            every { metadata } returns meta
            every { documents } returns docs
            every { documentChanges } returns changes
            every { isEmpty } returns docs.isEmpty()
            every { size() } returns docs.size
        }
    }

    private fun documentChange(path: String, changeType: DocumentChange.Type): DocumentChange {
        val doc = mockk<QueryDocumentSnapshot> { every { id } returns path.substringAfterLast('/') }
        return mockk {
            every { type } returns changeType
            every { document } returns doc
        }
    }

    private fun register(
        path: String,
        isDocument: Boolean,
        listener: EventListener<*>,
        metadataChanges: Boolean = false
    ): ListenerRegistration {
        listeners.filter { it.path == path && it.failed && !it.removed }.forEach { it.removed = true }
        val entry = Listener(path, isDocument, listener, metadataChanges)
        listeners += entry
        return mockk {
            every { remove() } answers {
                if (deliveringError) entry.failed = true else entry.removed = true
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun deliver(path: String, error: FirebaseFirestoreException?, fromCache: Boolean = false, pendingWrites: Boolean = false) {
        val targets = listeners.filter { it.path == path && !it.removed }
        check(targets.isNotEmpty()) { "No active listener on $path" }
        targets.forEach { l ->
            if (l.removed) return@forEach
            if (l.isDocument) {
                deliveringError = error != null
                try {
                    (l.listener as EventListener<DocumentSnapshot>).onEvent(
                        if (error == null) documentSnapshot(path, fromCache, pendingWrites) else null,
                        error
                    )
                } finally {
                    deliveringError = false
                }
            } else {
                if (error == null) {
                    val snap = querySnapshot(path, fromCache, l.lastDelivered, pendingWrites)
                    if (!l.metadataChanges && l.lastDelivered != null && snap.documentChanges.isEmpty()) return@forEach
                    l.lastDelivered = collectionState(path)
                    (l.listener as EventListener<QuerySnapshot>).onEvent(snap, null)
                } else {
                    deliveringError = true
                    try {
                        (l.listener as EventListener<QuerySnapshot>).onEvent(null, error)
                    } finally {
                        deliveringError = false
                    }
                }
            }
        }
    }

    private class Listener(
        val path: String,
        val isDocument: Boolean,
        val listener: EventListener<*>,
        val metadataChanges: Boolean
    ) {
        var removed = false
        var failed = false

        var lastDelivered: Map<String, Map<String, Any?>>? = null
    }

    private class ReadHook(private val hook: (Int) -> Exception?) {
        private var calls = 0
        fun next(): Exception? = hook(++calls)
    }

    private class Fault(val on: On, val error: Exception?, val whenData: ((Map<String, Any?>) -> Boolean)? = null) {
        fun <T> task(): Task<T> = error?.let { Tasks.forException<T>(it) } ?: TaskCompletionSource<T>().task

        fun appliesTo(data: Map<String, Any?>?): Boolean = whenData?.invoke(data.orEmpty()) ?: true
    }

    private fun pathOf(ref: DocumentReference): String = ref.path

    private fun fieldPairs(args: List<Any?>): Map<String, Any?> =
        args.flatMap { if (it is Array<*>) it.toList() else listOf(it) }
            .chunked(2)
            .associate { (field, value) -> field as String to copyValue(value) }

    companion object {
        const val MAX_BATCH_WRITES = 500

        private val codes: Map<String, FirebaseFirestoreException.Code> by lazy {
            mockkConstructor(SparseArray::class)
            try {
                every { anyConstructed<SparseArray<Any>>().get(any()) } returns null
                every { anyConstructed<SparseArray<Any>>().put(any(), any()) } returns Unit
                FirebaseFirestoreException.Code.values().associateBy { it.name }
            } finally {
                unmockkConstructor(SparseArray::class)
            }
        }

        fun firestoreError(codeName: String, message: String = codeName): FirebaseFirestoreException {
            val code = codes.getValue(codeName)
            return mockk<FirebaseFirestoreException>(relaxed = true).also {
                every { it.code } returns code
                every { it.message } returns message
            }
        }

        fun permissionDenied(): FirebaseFirestoreException = firestoreError("PERMISSION_DENIED")

        @Suppress("UNCHECKED_CAST")
        private fun copyOf(data: Any?): Map<String, Any?> = copyValue(data) as Map<String, Any?>

        private fun copyValue(value: Any?): Any? = when (value) {
            is Map<*, *> -> value.entries.associateTo(LinkedHashMap()) { (k, v) -> k to copyValue(v) }
            is List<*> -> value.map(::copyValue)
            else -> value
        }
    }
}

fun commonFirestore(native: NativeFirebaseFirestore): FirebaseFirestore {
    @Suppress("UNCHECKED_CAST")
    val executors = Class.forName("dev.gitlive.firebase.firestore.internal.Compat_androidKt")
        .getMethod("getCallbackExecutors")
        .invoke(null) as MutableMap<NativeFirebaseFirestore, Executor>
    executors[native] = Executor(Runnable::run)
    return FirebaseFirestore::class.java
        .getConstructor(NativeFirebaseFirestore::class.java)
        .newInstance(native)
}
