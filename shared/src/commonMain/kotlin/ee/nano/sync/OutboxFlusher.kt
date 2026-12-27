@file:OptIn(ExperimentalAtomicApi::class)

package ee.nano.sync

import ee.nano.domain.enum.MedicationStatus
import ee.nano.util.IClock
import ee.nano.domain.model.OutboxRow
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.model.statusOn
import ee.nano.domain.model.uploadsStatusChange
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OutboxFlush
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.RemoteStamps
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.sync.SyncedCollection.DIARY_ENTRIES
import ee.nano.domain.sync.SyncedCollection.MEDICATION_ENTRIES
import ee.nano.domain.sync.SyncedCollection.MEDICATION_RECORDS
import ee.nano.domain.sync.SyncedCollection.MEDICATION_TAKEN_LOGS
import ee.nano.domain.sync.SyncedCollection.QUICK_MARKS
import ee.nano.domain.sync.SyncedCollection.SYMPTOM_MARKS
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndUpdate
import kotlin.reflect.KClass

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
    private val dependentsData: DependentsData,
    private val stamps: RemoteStamps,
    private val restoreCheck: RestoredQueueCheck,
    private val reminders: IMedicationReminderScheduler,
    private val statusQueue: RemoteDeleteQueue,
    private val clock: IClock,
    private val deletionGuard: AccountDeletionGuard
) : OutboxFlush, BacklogDrain {

    private val lock = Mutex()

    private val inFlight = HashMap<Pair<KClass<out OutboxRow>, Long>, Deferred<SendOutcome>>()

    private val sends = Semaphore(MAX_PARALLEL_SENDS)
    private val started = AtomicBoolean(false)

    private val retryDelayMillis = AtomicLong(FIRST_RETRY_DELAY_MILLIS)
    private val retryScheduled = AtomicBoolean(false)

    private val flushAfterDeletion = AtomicBoolean(false)

    private val OutboxRow.key get() = this::class to id

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch { diaryWrites.uploaded.collect(::confirm) }
        scope.launch { diaryWrites.superseded.collect { flushOutbox() } }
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
                .collect { if (it.uid != null && it.active && !it.deleting) flushOutbox() }
        }
    }

    private suspend fun confirm(sent: SentRecord) {
        val deletions = deletionGuard.since()
        if (!deletions.isClear()) return
        try {
            lock.withLock {
                if (!deletions.isClear()) return@withLock
                if (sent is SentRecord.Course && inFlight[OutboxRow.Course::class to sent.entry.id]?.isCompleted == false) return@withLock
                outbox.confirmSent(sent)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "outbox confirm failed", e)
        }
    }

    private data class FlushTrigger(val uid: String?, val active: Boolean, val children: Set<String>, val dependents: Set<String>, val deleting: Boolean)

    override fun flushOutbox(): Job = scope.launch {
        try {
            startPass(emptySet())?.forEach { it.second.await() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
        }
    }

    override suspend fun drain(): DrainResult {
        val settled = HashSet<Pair<KClass<out OutboxRow>, Long>>()
        repeat(MAX_DRAIN_PASSES) {
            val sends = try {
                startPass(settled) ?: return DrainResult.LEFT
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return DrainResult.RETRY
            }
            val outcomes = try {
                sends.map { (row, send) -> row to send.await() }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                return DrainResult.RETRY
            }
            if (outcomes.any { it.second == SendOutcome.FAILED }) return DrainResult.RETRY
            outcomes.filter { it.second == SendOutcome.SKIPPED || it.second == SendOutcome.REJECTED }.mapTo(settled) { it.first.key }
            if (outcomes.none { it.second in PROGRESS }) {
                return if (settled.isEmpty()) DrainResult.CLEAR else DrainResult.LEFT
            }
        }
        return DrainResult.RETRY
    }

    private suspend fun startPass(skip: Set<Pair<KClass<out OutboxRow>, Long>>): List<Pair<OutboxRow, Deferred<SendOutcome>>>? {
        val deletions = deletionGuard.since()
        val ownUid = syncAuth.currentUid.value ?: return null
        if (profileStore.profileFlow.value.isInactive) return null
        if (!deletions.queueMaySend()) {
            leftForDeletion()
            return null
        }
        return lock.withLock {
            val pending = try {
                outbox.getPendingRows()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "outbox unreadable", e)
                throw e
            }
            restoreCheck.onQueueRead(pending.map { it.updatedAt })
            pending.filterNot { it.key in skip }.map { row ->
                val running = inFlight[row.key]?.takeUnless { it.isCompleted }
                row to (running ?: scope.async { sends.withPermit { send(row, ownUid, deletions) } }.also { inFlight[row.key] = it })
            }
        }
    }

    private suspend fun send(row: OutboxRow, ownUid: String, deletions: AccountDeletionGuard.Since): SendOutcome {
        var outcome = SendOutcome.SKIPPED
        try {
            val uid = writableNamespace(row.targetUid, ownUid, dependentsData, linkedChildrenData) ?: return outcome
            val newer = if (restoreCheck.needsCheck(row.updatedAt)) newerServerCopy(row, uid) else null
            if (newer != null) {
                outcome = adopt(row, newer)
                return outcome
            }
            val write = prepare(row, uid, ownUid)
            if (syncAuth.currentUid.value != ownUid || !outbox.isUnchanged(row)) {
                outcome = SendOutcome.CHANGED
                return outcome
            }
            outcome = writeAndMark(row, write, deletions, ownUid)
        } catch (e: SyncService.ChildUnlinkedException) {
            AppLog.d(TAG) { "outbox row skipped: its child was unlinked" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "outbox ${row::class.simpleName} send failed", e) { "row ${row.id}" }
            if (e.isPermissionDenied()) {
                outcome = adoptIfSuperseded(row, ownUid) ?: SendOutcome.REJECTED
                if (outcome == SendOutcome.REJECTED) diaryWrites.reportWriteRejected()
            } else {
                outcome = SendOutcome.FAILED
                scheduleRetry()
            }
        } finally {
            withContext(NonCancellable) { lock.withLock { inFlight.remove(row.key) } }
            if (outcome == SendOutcome.CHANGED || outcome == SendOutcome.SUPERSEDED) flushOutbox()
        }
        return outcome
    }

    private suspend fun adopt(row: OutboxRow, newer: ServerCopy): SendOutcome {
        val outcome = if (outbox.adoptServerCopy(row, newer)) SendOutcome.SUPERSEDED else SendOutcome.CHANGED
        AppLog.i(TAG) { "${row::class.simpleName} ${row.id}: the server holds a newer copy, kept in Room ($outcome)" }
        if (outcome == SendOutcome.SUPERSEDED) {
            if (row is OutboxRow.Course) replanAdoptedCourse(row)
            diaryWrites.reportRowsReplaced()
        }
        return outcome
    }

    private suspend fun adoptIfSuperseded(row: OutboxRow, ownUid: String): SendOutcome? = try {
        writableNamespace(row.targetUid, ownUid, dependentsData, linkedChildrenData)
            ?.let { uid -> newerServerCopy(row, uid) }
            ?.let { newer -> adopt(row, newer) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.w(TAG, "the server's copy of a refused row could not be kept", e)
        null
    }

    private suspend fun writeAndMark(row: OutboxRow, write: suspend () -> Unit, deletions: AccountDeletionGuard.Since, ownUid: String): SendOutcome {
        val outcome = deletions.writeIfClear {
            write()
            row.markDocument().let { (collection, docId) -> deletionGuard.deletedDocuments.sent(row.targetUid ?: ownUid, collection, docId) }
            retryDelayMillis.store(FIRST_RETRY_DELAY_MILLIS)
            (if (outbox.markSynced(row)) SendOutcome.SENT else SendOutcome.CHANGED).also {
                if (it == SendOutcome.SENT && row is OutboxRow.Course) queueStatusAheadOfSent(row)
            }
        }
        if (outcome == null) leftForDeletion()
        return outcome ?: SendOutcome.SKIPPED
    }

    private suspend fun queueStatusAheadOfSent(row: OutboxRow.Course) {
        val today = DateUtils.today(clock)
        val now = medications.getMedicationEntry(row.id) ?: return
        val status = now.statusOn(today)
        if (!uploadsStatusChange(now.copy(status = row.entry.statusOn(today)), status)) return
        statusQueue.queueStatusChange(row.entry.canonicalId, status, row.updatedAt, row.entry.targetUid)
    }

    private fun leftForDeletion() {
        if (deletionGuard.localDataLeft) {
            AppLog.i(TAG) { "outbox held: a deleted account's rows are still on this device" }
            return
        }
        AppLog.i(TAG) { "outbox left to the account deletion" }
        if (flushAfterDeletion.compareAndSet(false, true)) {
            deletionGuard.flushWhenReleased(scope) {
                flushAfterDeletion.store(false)
                flushOutbox()
            }
        }
    }

    private fun scheduleRetry() {
        if (!retryScheduled.compareAndSet(false, true)) return
        val pause = retryDelayMillis.fetchAndUpdate { minOf(it * 2, MAX_RETRY_DELAY_MILLIS) }
        scope.launch {
            delay(pause)
            retryScheduled.store(false)
            flushOutbox()
        }
    }

    private suspend fun replanAdoptedCourse(row: OutboxRow.Course) {
        reminders.cancelReminder(row.entry)
        val course = medications.getMedicationEntry(row.id) ?: return
        if (!course.reminderEnabled || course.statusOn(DateUtils.today(clock)) == MedicationStatus.COMPLETED) return
        val record = medications.getMedicationRecord(course.medicationId)
        reminders.scheduleReminder(course, record?.name.orEmpty(), personName(course.targetUid), isCustom = record?.isCustom == true)
    }

    private fun personName(targetUid: String?): String? = when (targetUid) {
        null -> profileStore.profileFlow.value.nickname
        else -> dependentsData.dependents.value.firstOrNull { it.id == targetUid }?.nickname
            ?: linkedChildrenData.linkedChildren.value.firstOrNull { it.uid == targetUid }?.nickname
    }

    private suspend fun newerServerCopy(row: OutboxRow, uid: String): ServerCopy? {
        val (collection, remoteId) = when (row) {
            is OutboxRow.Record -> MEDICATION_RECORDS to row.id
            is OutboxRow.Course -> MEDICATION_ENTRIES to row.entry.canonicalId
            is OutboxRow.Taken -> MEDICATION_TAKEN_LOGS to medicationTakenFactId(row.course.canonicalId, row.log.date)
            is OutboxRow.Diary -> DIARY_ENTRIES to row.id
            is OutboxRow.Quick -> QUICK_MARKS to row.id
            is OutboxRow.Symptom -> SYMPTOM_MARKS to row.id
        }
        return stamps.serverCopy(uid, collection, remoteId)?.takeIf { it.updatedAt > row.updatedAt }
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
                val stored = diaryEntries.getEntryWithRows(row.id)
                val symptoms = stored?.symptoms.orEmpty()
                val symptomIds = symptoms.mapTo(HashSet()) { it.symptomId }
                val records = if (symptomIds.isEmpty()) emptyList() else symptomCatalog.getAllSymptomsOnce().filter { it.id in symptomIds }
                val allergens = stored?.allergens.orEmpty()
                return { diaryWrites.uploadDiaryEntryFullAwait(uid, row.entry, symptoms, allergens, records) }
            }
            is OutboxRow.Quick -> return { diaryWrites.uploadQuickMarkAwait(uid, row.mark) }
            is OutboxRow.Symptom -> return { diaryWrites.uploadSymptomMarkAwait(uid, row.mark) }
        }
    }

    private enum class SendOutcome { SENT, SUPERSEDED, CHANGED, SKIPPED, REJECTED, FAILED }

    private companion object {
        const val TAG = "OutboxFlusher"
        const val MAX_DRAIN_PASSES = 5
        const val MAX_PARALLEL_SENDS = 4
        const val FIRST_RETRY_DELAY_MILLIS = 30_000L
        const val MAX_RETRY_DELAY_MILLIS = 30 * 60_000L

        val PROGRESS = setOf(SendOutcome.SENT, SendOutcome.SUPERSEDED, SendOutcome.CHANGED)
    }
}

private fun OutboxRow.markDocument(): Pair<String, Long> = when (this) {
    is OutboxRow.Diary -> "diaryEntries" to entry.id
    is OutboxRow.Quick -> "quickMarks" to mark.id
    is OutboxRow.Symptom -> "symptomMarks" to mark.id
    is OutboxRow.Record -> "medicationRecords" to record.id
    is OutboxRow.Course -> OWN_COURSE_COLLECTION to entry.canonicalId
    is OutboxRow.Taken -> "medicationTakenLogs" to medicationTakenFactId(course.canonicalId, log.date)
}

