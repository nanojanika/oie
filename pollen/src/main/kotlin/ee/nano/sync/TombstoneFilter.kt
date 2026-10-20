package ee.nano.sync

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_DIARY_ENTRY
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_MEDICATION_ENTRY
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_MEDICATION_RECORD
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_MEDICATION_TAKEN_LOG
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_QUICK_MARK
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_SYMPTOM_MARK
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

internal data class Tombstone(val kind: String, val targetUid: String?, val id: Long)

internal fun tombstonesOf(cleanups: List<PendingRemoteCleanup>): Map<Tombstone, Long> =
    cleanups.filter { it.kind in PendingRemoteCleanup.DELETE_KINDS }
        .associate { Tombstone(it.kind, it.targetUid, it.loserId) to it.survivorId }

internal fun queuedTombstones(pendingCleanups: IPendingCleanupRepository, scope: CoroutineScope): StateFlow<Map<Tombstone, Long>> {
    val state = MutableStateFlow(emptyMap<Tombstone, Long>())
    scope.launch {
        try {
            pendingCleanups.observePendingRemoteCleanups().collect { state.value = tombstonesOf(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(SYNC_VIEW_MODEL_LOG_TAG, "pending remote cleanups unreadable", e)
        }
    }
    return state.asStateFlow()
}

internal fun <T> List<T>.withoutTombstoned(
    tombstones: Map<Tombstone, Long>,
    kind: String,
    targetUid: String?,
    stamp: (T) -> Pair<Long, Long>
): List<T> {
    if (tombstones.isEmpty() || isEmpty()) return this
    val kept = filterNot { record ->
        val (id, updatedAt) = stamp(record)
        val deletedAt = tombstones[Tombstone(kind, targetUid, id)]
        deletedAt != null && updatedAt <= deletedAt
    }
    return if (kept.size == size) this else kept
}

internal fun <T> StateFlow<List<T>>.hidingTombstoned(
    tombstones: StateFlow<Map<Tombstone, Long>>,
    kind: String,
    stamp: (T) -> Pair<Long, Long>
): StateFlow<List<T>> = DerivedStateFlow(this, tombstones) { records, stones -> records.withoutTombstoned(stones, kind, null, stamp) }

internal fun <T> StateFlow<Map<String, List<T>>>.hidingTombstonedByPerson(
    tombstones: StateFlow<Map<Tombstone, Long>>,
    kind: String,
    stamp: (T) -> Pair<Long, Long>
): StateFlow<Map<String, List<T>>> = DerivedStateFlow(this, tombstones) { byPerson, stones ->
    if (stones.isEmpty()) byPerson else byPerson.mapValues { (person, records) -> records.withoutTombstoned(stones, kind, person, stamp) }
}

@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class DerivedStateFlow<A, B, T>(
    private val first: StateFlow<A>,
    private val second: StateFlow<B>,
    private val transform: (A, B) -> T
) : StateFlow<T> {
    private class Memo<A, B, T>(val a: A, val b: B, val result: T)

    @Volatile private var memo: Memo<A, B, T>? = null

    override val value: T
        get() {
            val a = first.value
            val b = second.value
            memo?.let { if (it.a === a && it.b === b) return it.result }
            return transform(a, b).also { memo = Memo(a, b, it) }
        }
    override val replayCache: List<T> get() = listOf(value)
    override suspend fun collect(collector: FlowCollector<T>): Nothing {
        combine(first, second, transform).distinctUntilChanged().collect(collector)
        awaitCancellation()
    }
}

internal class SyncedMirror(
    private val own: OwnRemoteData,
    private val children: LinkedChildrenData,
    private val dependents: DependentsData,
    val restoredCopyStamp: suspend (tombstone: PendingRemoteCleanup, uid: String) -> Long? = { _, _ -> null }
) {
    fun updatedAtOf(kind: String, targetUid: String?, id: Long): Long? = when (kind) {
        KIND_DELETE_QUICK_MARK -> pick(targetUid, own.remoteOwnQuickMarks, children.childrenQuickMarks, dependents.dependentQuickMarks)
            ?.find { it.id == id }?.updatedAt
        KIND_DELETE_SYMPTOM_MARK -> pick(targetUid, own.remoteOwnSymptomMarks, children.childrenSymptomMarks, dependents.dependentSymptomMarks)
            ?.find { it.id == id }?.updatedAt
        KIND_DELETE_DIARY_ENTRY -> (pick(targetUid, own.remoteOwnDiaryDetails, children.childrenDiaryDetails, dependents.dependentDiaryDetails))
            ?.find { it.entry.id == id }?.entry?.updatedAt
        KIND_DELETE_MEDICATION_ENTRY ->
            pick(targetUid, own.remoteOwnMedicationEntries, children.childrenMedicationEntries, dependents.dependentMedicationEntries)
                ?.find { it.canonicalId == id }?.updatedAt
        KIND_DELETE_MEDICATION_RECORD ->
            pick(targetUid, own.remoteOwnMedicationRecords, children.childrenMedicationRecords, dependents.dependentMedicationRecords)
                ?.find { it.id == id }?.updatedAt
        KIND_DELETE_MEDICATION_TAKEN_LOG ->
            pick(targetUid, own.remoteOwnMedicationTakenLogs, children.childrenMedicationTakenLogs, dependents.dependentMedicationTakenLogs)
                ?.find { it.id == id }?.updatedAt
        else -> null
    }

    private fun <T> pick(
        targetUid: String?,
        ownCopies: StateFlow<List<T>>,
        childCopies: StateFlow<Map<String, List<T>>>,
        dependentCopies: StateFlow<Map<String, List<T>>>
    ): List<T>? = if (targetUid == null) ownCopies.value else childCopies.value[targetUid] ?: dependentCopies.value[targetUid]
}

internal val MedicationEntry.canonicalId: Long get() = remoteId ?: id
