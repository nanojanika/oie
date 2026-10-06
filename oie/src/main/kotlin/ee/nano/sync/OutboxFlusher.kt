package ee.nano.sync

import ee.nano.domain.model.OutboxRow
import ee.nano.domain.model.SentRecord
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OutboxFlush
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

internal class OutboxFlusher(
    private val scope: CoroutineScope,
    private val outbox: IOutboxRepository,
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val medications: IMedicationRepository,
    private val diaryWrites: DiaryRemoteWrites,
    private val medicationWrites: MedicationRemoteWrites,
    private val syncAuth: SyncAuthState,
    private val profileStore: IUserProfileRepository,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData
) : OutboxFlush {

    private val lock = Mutex()

    private val inFlight = HashSet<Pair<Class<out OutboxRow>, Long>>()

    private val sends = Semaphore(MAX_PARALLEL_SENDS)
    private val started = AtomicBoolean(false)

    private val retryDelayMillis = AtomicLong(FIRST_RETRY_DELAY_MILLIS)
    private val retryScheduled = AtomicBoolean(false)

    private val OutboxRow.key get() = javaClass to id

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch { diaryWrites.uploaded.collect(::confirm) }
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
                .collect { if (it.uid != null && it.active) flushOutbox() }
        }
    }

    private suspend fun confirm(sent: SentRecord) {
        try {
            outbox.confirmSent(sent)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "outbox confirm failed", e)
        }
    }

    private data class FlushTrigger(val uid: String?, val active: Boolean, val children: Set<String>, val dependents: Set<String>)

    override fun flushOutbox(): Job = scope.launch {
        val ownUid = syncAuth.currentUid.value ?: return@launch
        if (profileStore.profileFlow.value.isInactive) return@launch
        val rows = lock.withLock {
            val pending = try {
                outbox.getPendingRows()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "outbox unreadable", e)
                return@launch
            }
            pending.filter { inFlight.add(it.key) }
        }
        rows.forEach { row -> launch { sends.withPermit { send(row, ownUid) } } }
    }

    private suspend fun send(row: OutboxRow, ownUid: String) {
        var changedMeanwhile = false
        try {
            val uid = writableNamespace(row.targetUid, ownUid, dependentsData, linkedChildrenData) ?: return
            val write = prepare(row, uid, ownUid)
            if (syncAuth.currentUid.value != ownUid || !outbox.isUnchanged(row)) {
                changedMeanwhile = true
                return
            }
            write()
            changedMeanwhile = !outbox.markSynced(row)
            retryDelayMillis.set(FIRST_RETRY_DELAY_MILLIS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "outbox ${row.javaClass.simpleName} send failed", e) { "row ${row.id}" }
            if (e.isPermissionDenied()) diaryWrites.reportWriteRejected()
            scheduleRetry()
        } finally {
            withContext(NonCancellable) { lock.withLock { inFlight.remove(row.key) } }
        }
        if (changedMeanwhile) flushOutbox()
    }

    private fun scheduleRetry() {
        if (!retryScheduled.compareAndSet(false, true)) return
        val pause = retryDelayMillis.getAndUpdate { minOf(it * 2, MAX_RETRY_DELAY_MILLIS) }
        scope.launch {
            delay(pause)
            retryScheduled.set(false)
            flushOutbox()
        }
    }

    private suspend fun prepare(row: OutboxRow, uid: String, ownUid: String): suspend () -> Unit {
        when (row) {
            is OutboxRow.Record -> return { medicationWrites.uploadMedicationRecordAwait(uid, row.record) }
            is OutboxRow.Course -> {
                val record = medications.getMedicationRecord(row.entry.medicationId)
                return { medicationWrites.uploadMedicationEntryAwait(uid, row.entry, record) }
            }
            is OutboxRow.Taken -> {
                val fact = MarkMedicationTakenUseCase.takenFact(row.course.remoteId ?: row.course.id, row.log.date, ownUid)
                    .copy(takenAt = row.log.takenAt, updatedAt = row.log.updatedAt)
                return { medicationWrites.uploadMedicationTakenLogAwait(uid, fact) }
            }
            is OutboxRow.Diary -> {
                val symptoms = diaryEntries.getDiarySymptomsForEntry(row.id)
                val symptomIds = symptoms.mapTo(HashSet()) { it.symptomId }
                val records = if (symptomIds.isEmpty()) emptyList() else symptomCatalog.getAllSymptomsOnce().filter { it.id in symptomIds }
                val allergens = diaryEntries.getAllergensForEntryOnce(row.id)
                return { diaryWrites.uploadDiaryEntryFullAwait(uid, row.entry, symptoms, allergens, records) }
            }
            is OutboxRow.Quick -> return { diaryWrites.uploadQuickMarkAwait(uid, row.mark) }
            is OutboxRow.Symptom -> return { diaryWrites.uploadSymptomMarkAwait(uid, row.mark) }
        }
    }

    private companion object {
        const val TAG = "OutboxFlusher"
        const val MAX_PARALLEL_SENDS = 4
        const val FIRST_RETRY_DELAY_MILLIS = 30_000L
        const val MAX_RETRY_DELAY_MILLIS = 30 * 60_000L
    }
}
