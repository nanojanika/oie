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
import ee.nano.domain.sync.SyncAuthState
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

internal class PendingRemoteCleanupFlusher(
    private val scope: CoroutineScope,
    private val pendingCleanups: IPendingCleanupRepository,
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val diaryWrites: DiaryRemoteWrites,
    medicationWrites: MedicationRemoteWrites,
    private val syncAuth: SyncAuthState,
    private val profileStore: IUserProfileRepository,
    ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    clock: () -> Long = System::currentTimeMillis
) : RemoteCleanupFlush, BacklogDrain {

    private val remoteCleanupLock = Mutex()

    private val rerunRequested = AtomicBoolean(false)

    private val started = AtomicBoolean(false)

    private val retryDelayMillis = AtomicLong(FIRST_RETRY_DELAY_MILLIS)
    private val retryScheduled = AtomicBoolean(false)

    val remoteDeletes = RemoteDeleteOutbox(
        scope, pendingCleanups, RemoteDeletes(diaryWrites, medicationWrites), SyncedMirror(ownRemoteData, linkedChildrenData, dependentsData), clock,
        onSent = { failure -> if (failure == null) retryDelayMillis.set(FIRST_RETRY_DELAY_MILLIS) else onSendFailure(failure) }
    )

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            combine(
                syncAuth.currentUid,
                profileStore.profileFlow,
                linkedChildrenData.linkedChildren,
                dependentsData.dependents
            ) { uid, profile, children, dependents ->
                FlushTrigger(
                    uid = uid,
                    active = !profile.isInactive,
                    children = children.filterNot { it.isInactive }.mapTo(HashSet()) { it.uid },
                    dependents = dependents.mapTo(HashSet()) { it.id }
                )
            }
                .distinctUntilChanged()
                .collect { if (it.uid != null && it.active) flushPendingRemoteCleanups() }
        }
    }

    private data class FlushTrigger(val uid: String?, val active: Boolean, val children: Set<String>, val dependents: Set<String>)

    private fun onSendFailure(e: Exception) {
        when {
            e.isPermissionDenied() -> diaryWrites.reportWriteRejected()
            e.isRetryable() -> scheduleRetry()
        }
    }

    private fun scheduleRetry() {
        if (!retryScheduled.compareAndSet(false, true)) return
        val pause = retryDelayMillis.getAndUpdate { minOf(it * 2, MAX_RETRY_DELAY_MILLIS) }
        scope.launch {
            delay(pause)
            retryScheduled.set(false)
            flushPendingRemoteCleanups()
        }
    }

    override fun flushPendingRemoteCleanups(): Job = scope.launch {
        rerunRequested.set(true)
        if (!remoteCleanupLock.tryLock()) return@launch
        try {
            while (rerunRequested.getAndSet(false)) runPendingRemoteCleanups()
        } finally {
            remoteCleanupLock.unlock()
        }
    }

    override suspend fun drain(): DrainResult {
        try {
            return remoteCleanupLock.withLock {
                var result = DrainResult.CLEAR
                rerunRequested.set(true)
                while (rerunRequested.getAndSet(false)) result = runPendingRemoteCleanups()
                result
            }
        } finally {
            if (rerunRequested.get()) flushPendingRemoteCleanups()
        }
    }

    private suspend fun runPendingRemoteCleanups(): DrainResult {
        val ownUid = syncAuth.currentUid.value ?: return DrainResult.LEFT
        if (profileStore.profileFlow.value.isInactive) return DrainResult.LEFT
        val pending = try { pendingCleanups.getPendingRemoteCleanups() } catch (e: CancellationException) { throw e } catch (e: Exception) {
            logCleanupFailure("pending remote cleanups unreadable", e)
            return DrainResult.RETRY
        }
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
                if (runRemoteCleanup(cleanup, uid)) pendingCleanups.deletePendingRemoteCleanup(cleanup.id) else left = true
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
        if (!failed) retryDelayMillis.set(FIRST_RETRY_DELAY_MILLIS)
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
            in PendingRemoteCleanup.DELETE_KINDS -> return remoteDeletes.sendQueued(cleanup, uid)
            PendingRemoteCleanup.KIND_DIARY_ENTRY -> {
                diaryEntries.getEntryById(cleanup.survivorId)?.let { survivor ->
                    val symptoms = diaryEntries.getDiarySymptomsForEntry(survivor.id)
                    val symptomIds = symptoms.map { it.symptomId }.toSet()
                    diaryWrites.uploadDiaryEntryFullAwait(
                        uid, survivor, symptoms, diaryEntries.getAllergensForEntryOnce(survivor.id),
                        symptomCatalog.getAllSymptomsOnce().filter { it.id in symptomIds }
                    )
                }
                if (cleanup.loserId != cleanup.survivorId) diaryWrites.deleteDiaryEntryRemoteAwait(uid, cleanup.loserId)
            }
            PendingRemoteCleanup.KIND_RECONCILE_SELF_MARKS -> {
                if (cleanup.targetUid != null) return true
                val plan = planSelfMarkReconcile(dayMarks.getAllSelfSymptomMarks(), diaryWrites.fetchSymptomMarks(uid))
                plan.survivors.forEach { planned ->
                    val fresh = dayMarks.getSymptomMarkById(planned.id) ?: return@forEach
                    val merged = fresh.copy(notes = DayRecordMerge.notes(listOf(fresh.notes, planned.notes)))
                    if (merged != fresh) dayMarks.updateSymptomMark(merged)
                    diaryWrites.uploadSymptomMarkAwait(uid, merged)
                }
                plan.loserIds.forEach { diaryWrites.deleteSymptomMarkRemoteAwait(uid, it) }
            }
            else -> return false
        }
        return true
    }

    private companion object {
        const val FIRST_RETRY_DELAY_MILLIS = 30_000L
        const val MAX_RETRY_DELAY_MILLIS = 30 * 60_000L
    }
}
