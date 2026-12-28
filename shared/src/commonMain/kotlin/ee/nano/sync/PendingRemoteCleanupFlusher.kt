@file:OptIn(ExperimentalAtomicApi::class)

package ee.nano.sync

import ee.nano.domain.model.DayRecordMerge
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RemoteCleanupFlush
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.RemoteStamps
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.sync.SyncedCollection
import ee.nano.domain.sync.SyncedCollection.DIARY_ENTRIES
import ee.nano.domain.sync.SyncedCollection.SYMPTOM_MARKS
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndUpdate
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal class PendingRemoteCleanupFlusher(
    private val scope: CoroutineScope,
    private val pendingCleanups: IPendingCleanupRepository,
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val diaryWrites: DiaryRemoteWrites,
    private val medicationWrites: MedicationRemoteWrites,
    private val syncAuth: SyncAuthState,
    private val profileStore: IUserProfileRepository,
    ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val stamps: RemoteStamps,
    private val restoreCheck: RestoredQueueCheck,
    clock: () -> Long,
    writeOrder: RemoteWriteOrder = RemoteWriteOrder(),
    private val deletionGuard: AccountDeletionGuard
) : RemoteCleanupFlush, BacklogDrain {

    private val remoteCleanupLock = Mutex()

    private val rerunRequested = AtomicBoolean(false)

    private val started = AtomicBoolean(false)

    private val retryDelayMillis = AtomicLong(FIRST_RETRY_DELAY.inWholeMilliseconds)
    private val retryScheduled = AtomicBoolean(false)

    private val flushAfterDeletion = AtomicBoolean(false)

    private val deleteOutbox = RemoteDeleteOutbox(
        scope,
        pendingCleanups,
        RemoteDeletes(diaryWrites, medicationWrites, writeOrder),
        SyncedMirror(ownRemoteData, linkedChildrenData, dependentsData, ::restoredCopyStamp),
        clock,
        onSent = { failure -> if (failure == null) retryDelayMillis.store(FIRST_RETRY_DELAY.inWholeMilliseconds) else onSendFailure(failure) }
    )

    val remoteDeletes: RemoteDeleteQueue = StatusQueueingDeletes(deleteOutbox, pendingCleanups) { flushPendingRemoteCleanups() }

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            combine(
                syncAuth.currentUid,
                profileStore.profileFlow,
                linkedChildrenData.linkedChildren,
                dependentsData.dependents,
                deletionGuard.running
            ) { uid, profile, children, dependents, deleting ->
                FlushTrigger(
                    uid = uid,
                    active = !profile.isInactive,
                    children = children.filterNot { it.isInactive }.mapTo(HashSet()) { it.uid },
                    dependents = dependents.mapTo(HashSet()) { it.id },
                    deleting = deleting
                )
            }
                .distinctUntilChanged()
                .collect { if (it.uid != null && it.active && !it.deleting) flushPendingRemoteCleanups() }
        }
    }

    private data class FlushTrigger(val uid: String?, val active: Boolean, val children: Set<String>, val dependents: Set<String>, val deleting: Boolean)

    private fun onSendFailure(e: Exception) {
        when {
            e.isPermissionDenied() -> diaryWrites.reportWriteRejected()
            e.isRetryable() -> scheduleRetry()
        }
    }

    private fun leftForDeletion() {
        if (deletionGuard.localDataLeft) {
            AppLog.i(SYNC_VIEW_MODEL_LOG_TAG) { "remote cleanups held: a deleted account's rows are still on this device" }
            return
        }
        AppLog.i(SYNC_VIEW_MODEL_LOG_TAG) { "remote cleanups left to the account deletion" }
        if (flushAfterDeletion.compareAndSet(false, true)) {
            deletionGuard.flushWhenReleased(scope) {
                flushAfterDeletion.store(false)
                flushPendingRemoteCleanups()
            }
        }
    }

    private fun scheduleRetry() {
        if (!retryScheduled.compareAndSet(false, true)) return
        val pause = retryDelayMillis.fetchAndUpdate { minOf(it * 2, MAX_RETRY_DELAY.inWholeMilliseconds) }.milliseconds
        scope.launch {
            delay(pause)
            retryScheduled.store(false)
            flushPendingRemoteCleanups()
        }
    }

    override fun flushPendingRemoteCleanups(): Job = scope.launch {
        rerunRequested.store(true)
        if (!remoteCleanupLock.tryLock()) return@launch
        try {
            while (rerunRequested.exchange(false)) runPendingRemoteCleanups()
        } finally {
            remoteCleanupLock.unlock()
        }
    }

    override suspend fun drain(): DrainResult {
        try {
            return remoteCleanupLock.withLock {
                var result = DrainResult.CLEAR
                rerunRequested.store(true)
                while (rerunRequested.exchange(false)) result = runPendingRemoteCleanups()
                result
            }
        } finally {
            if (rerunRequested.load()) flushPendingRemoteCleanups()
        }
    }

    private suspend fun runPendingRemoteCleanups(): DrainResult {
        val deletions = deletionGuard.since()
        val ownUid = syncAuth.currentUid.value ?: return DrainResult.LEFT
        if (profileStore.profileFlow.value.isInactive) return DrainResult.LEFT
        if (!deletions.queueMaySend()) {
            leftForDeletion()
            return DrainResult.LEFT
        }
        val pending = try {
            pendingCleanups.getPendingRemoteCleanups()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logCleanupFailure("pending remote cleanups unreadable", e)
            return DrainResult.RETRY
        }
        restoreCheck.onQueueRead(pending.map(::restoreStamp))
        var failed = false
        var retryable = false
        var left = false
        var rejected = false
        for (cleanup in pending) {
            val uid = cleanupUid(cleanup.targetUid, ownUid)
            if (uid == null) {
                left = true
                continue
            }
            try {
                val sent = deletions.writeIfClear { runRemoteCleanup(cleanup, uid) }
                if (sent == true) pendingCleanups.deletePendingRemoteCleanup(cleanup.id) else left = true
                if (sent == null) leftForDeletion()
            } catch (e: SyncService.ChildUnlinkedException) {
                left = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logCleanupFailure("remote cleanup ${cleanup.kind} failed", e) { "loser ${cleanup.loserId}" }
                failed = true
                if (e.isRetryable()) retryable = true else left = true
                if (!(rejected && e.isPermissionDenied())) onSendFailure(e)
                rejected = rejected || e.isPermissionDenied()
            }
        }
        if (!failed) retryDelayMillis.store(FIRST_RETRY_DELAY.inWholeMilliseconds)
        return when {
            retryable -> DrainResult.RETRY
            left -> DrainResult.LEFT
            else -> DrainResult.CLEAR
        }
    }

    private fun Exception.isRetryable() = !isPermissionDenied() && this !is SyncService.DependentBeingDeletedException

    private fun logCleanupFailure(what: String, e: Exception, detail: (() -> String)? = null) {
        AppLog.w(SYNC_VIEW_MODEL_LOG_TAG, what, e, detail)
    }

    private fun cleanupUid(targetUid: String?, ownUid: String): String? =
        writableNamespace(targetUid, ownUid, dependentsData, linkedChildrenData)

    private suspend fun runRemoteCleanup(cleanup: PendingRemoteCleanup, uid: String): Boolean {
        when (cleanup.kind) {
            in PendingRemoteCleanup.DELETE_KINDS -> return deleteOutbox.sendQueued(cleanup, uid)
            in PendingRemoteCleanup.STATUS_KINDS -> sendStatusChange(cleanup, uid)
            PendingRemoteCleanup.KIND_DIARY_ENTRY -> {
                val survivor = diaryEntries.getEntryWithRows(cleanup.survivorId)?.entry
                val restored = survivor != null && restoreCheck.needsCheck(survivor.updatedAt)
                fun newerOnServer(stamp: Long?) = survivor != null && stamp != null && stamp > survivor.updatedAt
                if (survivor != null && !(restored && newerOnServer(serverStamp(uid, survivor.id)))) {
                    diaryEntries.getEntryWithRows(survivor.id)?.let { now ->
                        val symptomIds = now.symptoms.map { it.symptomId }.toSet()
                        val records = symptomCatalog.getAllSymptomsOnce().filter { it.id in symptomIds }
                        sendUnlessSuperseded(uid, DIARY_ENTRIES, now.entry.id, now.entry.updatedAt) {
                            diaryWrites.uploadDiaryEntryFullAwait(uid, now.entry, now.symptoms, now.allergens, records)
                        }
                    }
                }
                if (cleanup.loserId != cleanup.survivorId && !(restored && newerOnServer(serverStamp(uid, cleanup.loserId)))) {
                    diaryWrites.deleteDiaryEntryRemoteAwait(uid, cleanup.loserId)
                }
            }
            PendingRemoteCleanup.KIND_RECONCILE_SELF_MARKS -> {
                if (cleanup.targetUid != null) return true
                val remoteMarks = diaryWrites.fetchSymptomMarks(uid)
                val plan = planSelfMarkReconcile(dayMarks.getAllSelfSymptomMarks(), remoteMarks)
                val serverMarks = remoteMarks.associateBy { it.id }
                plan.survivors.forEach { planned ->
                    val fresh = dayMarks.getSymptomMarkById(planned.id) ?: return@forEach
                    val newer = serverMarks[fresh.id]?.takeIf { it.updatedAt > fresh.updatedAt }
                    if (newer != null && restoreCheck.needsCheck(fresh.updatedAt)) return@forEach
                    val merged = if (newer == null) {
                        fresh.copy(notes = DayRecordMerge.notes(listOf(fresh.notes, planned.notes)))
                    } else {
                        val otherNotes = remoteMarks.filter { it.id in plan.loserIds && it.date == fresh.date }.sortedBy { it.createdAt }.map { it.notes }
                        newer.copy(date = fresh.date, targetUid = null, notes = DayRecordMerge.notes(listOf(newer.notes) + otherNotes))
                    }
                    if (merged != fresh) dayMarks.updateSymptomMark(merged)
                    val sent = dayMarks.getSymptomMarkById(planned.id) ?: return@forEach
                    sendUnlessSuperseded(uid, SYMPTOM_MARKS, sent.id, sent.updatedAt) { diaryWrites.uploadSymptomMarkAwait(uid, sent) }
                }
                plan.loserIds.forEach { diaryWrites.deleteSymptomMarkRemoteAwait(uid, it) }
            }
            else -> return false
        }
        return true
    }

    private suspend fun sendUnlessSuperseded(uid: String, collection: SyncedCollection, id: Long, stamp: Long, send: suspend () -> Unit) {
        try {
            send()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!e.isPermissionDenied() || (stamps.serverUpdatedAt(uid, collection, id) ?: 0L) <= stamp) throw e
            AppLog.i(SYNC_VIEW_MODEL_LOG_TAG) { "merged ${collection.name} $id not sent: the server holds a newer edit" }
        }
    }

    private suspend fun sendStatusChange(change: PendingRemoteCleanup, uid: String) {
        val status = PendingRemoteCleanup.STATUS_KINDS.getValue(change.kind)
        try {
            medicationWrites.uploadMedicationStatusAwait(uid, change.loserId, status, change.survivorId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!e.isPermissionDenied() && !e.isNotFound()) throw e
            AppLog.d(SYNC_VIEW_MODEL_LOG_TAG) { "status change of course ${change.loserId} dropped: ${if (e.isNotFound()) "gone" else "refused as stale"}" }
        }
    }

    private suspend fun serverStamp(uid: String, entryId: Long): Long? = stamps.serverUpdatedAt(uid, DIARY_ENTRIES, entryId)

    private suspend fun restoredCopyStamp(tombstone: PendingRemoteCleanup, uid: String): Long? =
        if (restoreCheck.needsCheck(tombstone.survivorId)) stamps.serverUpdatedAt(uid, collectionOf(tombstone.kind), tombstone.loserId) else null

    private fun restoreStamp(cleanup: PendingRemoteCleanup): Long = when (cleanup.kind) {
        in PendingRemoteCleanup.DELETE_KINDS -> cleanup.survivorId
        in PendingRemoteCleanup.STATUS_KINDS -> Long.MAX_VALUE
        else -> 0L
    }

    private companion object {
        val FIRST_RETRY_DELAY = 30.seconds
        val MAX_RETRY_DELAY = 30.minutes
    }
}
