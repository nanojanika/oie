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
import ee.nano.domain.sync.RemoteCleanupFlush
import ee.nano.domain.sync.SyncAuthState
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.util.concurrent.atomic.AtomicBoolean

internal class PendingRemoteCleanupFlusher(
    private val scope: CoroutineScope,
    private val pendingCleanups: IPendingCleanupRepository,
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val diaryWrites: DiaryRemoteWrites,
    private val syncAuth: SyncAuthState,
    private val profileStore: IUserProfileRepository,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData
) : RemoteCleanupFlush {

    private val remoteCleanupLock = Mutex()

    private val rerunRequested = AtomicBoolean(false)

    override fun flushPendingRemoteCleanups(): Job = scope.launch {
        rerunRequested.set(true)
        if (!remoteCleanupLock.tryLock()) return@launch
        try {
            while (rerunRequested.getAndSet(false)) runPendingRemoteCleanups()
        } finally {
            remoteCleanupLock.unlock()
        }
    }

    private suspend fun runPendingRemoteCleanups() {
        val ownUid = syncAuth.currentUid.value ?: return
        if (profileStore.profileFlow.value.isInactive) return
        val pending = try { pendingCleanups.getPendingRemoteCleanups() } catch (e: CancellationException) { throw e } catch (e: Exception) {
            logCleanupFailure("pending remote cleanups unreadable", e)
            return
        }
        for (cleanup in pending) {
            val uid = cleanupUid(cleanup.targetUid, ownUid) ?: continue
            try {
                if (runRemoteCleanup(cleanup, uid)) pendingCleanups.deletePendingRemoteCleanup(cleanup.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logCleanupFailure("remote cleanup ${cleanup.kind} failed", e) { "loser ${cleanup.loserId}" }
            }
        }
    }

    private fun logCleanupFailure(what: String, e: Exception, detail: (() -> String)? = null) {
        AppLog.w(SYNC_VIEW_MODEL_LOG_TAG, what, e, detail)
    }

    private fun cleanupUid(targetUid: String?, ownUid: String): String? = when {
        targetUid == null -> ownUid
        dependentsData.dependents.value.any { it.id == targetUid } -> targetUid
        linkedChildrenData.linkedChildren.value.any { it.uid == targetUid && !it.isInactive } -> targetUid
        else -> null
    }

    private suspend fun runRemoteCleanup(cleanup: PendingRemoteCleanup, uid: String): Boolean {
        when (cleanup.kind) {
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
}
