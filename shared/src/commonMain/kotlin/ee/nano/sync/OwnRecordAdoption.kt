package ee.nano.sync

import ee.nano.domain.model.OwnAdoption
import ee.nano.domain.model.OwnDocIdentity
import ee.nano.domain.model.OwnEntryIdentity
import ee.nano.domain.model.OwnMarkIdentity
import ee.nano.domain.model.OwnQuickMarkIdentity
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_DIARY_ENTRY
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_QUICK_MARK
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_SYMPTOM_MARK
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class OwnRecordAdoption(
    scope: CoroutineScope,
    own: OwnRecordsListeners,
    mirror: DiarySyncManager,
    private val pendingCleanups: IPendingCleanupRepository,
    wipe: ILocalDataWipe,
    private val lock: Mutex
) {
    private val listening = own.forSweep
    private val kinds = listOf(
        AdoptedKind("symptomMarks", KIND_DELETE_SYMPTOM_MARK, { mirror.remoteOwnSymptomMarks.value }, wipe::adoptOwnSymptomMark,
            { it.id to it.updatedAt }) { OwnMarkIdentity(it.id, it.date, it.createdAt) },
        AdoptedKind("quickMarks", KIND_DELETE_QUICK_MARK, { mirror.remoteOwnQuickMarks.value }, wipe::adoptOwnQuickMark,
            { it.id to it.updatedAt }) { OwnQuickMarkIdentity(it.id, it.date, it.icon, it.timeSlot, it.hour) },
        AdoptedKind("diaryEntries", KIND_DELETE_DIARY_ENTRY, { mirror.remoteOwnDiaryDetails.value }, wipe::adoptOwnDiaryEntry,
            { it.entry.id to it.entry.updatedAt }) { OwnEntryIdentity(it.entry.id, it.entry.date, it.entry.createdAt) },
    )
    private var heldSession: Int? = null
    private val held = HashSet<HeldRecord>()

    init {
        scope.launch {
            combine(own.collections, mirror.remoteOwnSymptomMarks, mirror.remoteOwnQuickMarks, mirror.remoteOwnDiaryDetails) { _, _, _, _ -> }
                .collect { adopt() }
        }
    }

    suspend fun adopt() = lock.withLock {
        val session = listening.session() ?: return@withLock
        if (heldSession != session) {
            held.clear()
            heldSession = session
        }
        val tombstones = try {
            tombstonesOf(pendingCleanups.getPendingRemoteCleanups())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Reading the queued deletes failed; records are kept at the next list", e)
            return@withLock
        }
        val wrote = kinds.sumOf { it.adoptListed(session, tombstones) }
        if (wrote > 0) AppLog.i(TAG) { "Kept $wrote records another writer made for this account" }
    }

    private suspend fun <T> AdoptedKind<T>.adoptListed(session: Int, tombstones: Map<Tombstone, Long>): Int {
        val listed = listening.latestList(session, collection)?.identities ?: return 0
        val due = records().withoutTombstoned(tombstones, tombstoneKind, null, stamp).filter { heldKey(it) !in held && identity(it) in listed }
        var wrote = 0
        for (record in due) {
            if (listening.latestList(session, collection) == null) break
            val result = tryAdopt(record)
            if (result == OwnAdoption.WROTE || result == OwnAdoption.HELD) held += heldKey(record)
            if (result == OwnAdoption.WROTE) wrote++
        }
        return wrote
    }

    private suspend fun <T> AdoptedKind<T>.tryAdopt(record: T): OwnAdoption? = try {
        adopt(record)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.w(TAG, "Keeping a record of $collection failed; tried again at its next list", e)
        null
    }

    private companion object {
        const val TAG = "OwnRecordAdoption"
    }
}

private class AdoptedKind<T>(
    val collection: String,
    val tombstoneKind: String,
    val records: () -> List<T>,
    val adopt: suspend (T) -> OwnAdoption,
    val stamp: (T) -> Pair<Long, Long>,
    val identity: (T) -> OwnDocIdentity
) {
    fun heldKey(record: T): HeldRecord = stamp(record).let { (id, updatedAt) -> HeldRecord(collection, id, updatedAt) }
}

private data class HeldRecord(val collection: String, val id: Long, val updatedAt: Long)

