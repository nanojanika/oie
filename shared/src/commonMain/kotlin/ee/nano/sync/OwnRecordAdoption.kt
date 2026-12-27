package ee.nano.sync

import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.OwnAdoption
import ee.nano.domain.model.OwnAdoption.HELD
import ee.nano.domain.model.OwnAdoption.WROTE
import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.domain.model.OwnDocIdentity
import ee.nano.domain.model.OwnEntryIdentity
import ee.nano.domain.model.OwnMarkIdentity
import ee.nano.domain.model.OwnQuickMarkIdentity
import ee.nano.domain.model.OwnTakenIdentity
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_DIARY_ENTRY
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_MEDICATION_ENTRY
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_MEDICATION_TAKEN_LOG
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_QUICK_MARK
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_SYMPTOM_MARK
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.sync.OwnCollection
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Suppress("LongParameterList")
internal class OwnRecordAdoption(
    private val scope: CoroutineScope,
    own: OwnRecordsListeners,
    mirror: OwnMirror,
    private val pendingCleanups: IPendingCleanupRepository,
    wipe: ILocalDataWipe,
    private val lock: Mutex,
    private val deletionGuard: AccountDeletionGuard = AccountDeletionGuard(),
) {
    private val listening = own.forSweep
    private val diary = mirror.diary
    private val medication = mirror.medication
    private val kinds = listOf(
        AdoptedKind("symptomMarks", KIND_DELETE_SYMPTOM_MARK, { diary.remoteOwnSymptomMarks.value }, { it.id to it.updatedAt },
            listedAs = { mark, list -> mark.identity().takeIf { it in list.identities } }) { mark, _ -> wipe.adoptOwnSymptomMark(mark) },
        AdoptedKind("quickMarks", KIND_DELETE_QUICK_MARK, { diary.remoteOwnQuickMarks.value }, { it.id to it.updatedAt },
            listedAs = { mark, list -> mark.identity().takeIf { it in list.identities } }) { mark, _ -> wipe.adoptOwnQuickMark(mark) },
        AdoptedKind("diaryEntries", KIND_DELETE_DIARY_ENTRY, { diary.remoteOwnDiaryDetails.value }, { it.entry.id to it.entry.updatedAt },
            listedAs = { entry, list -> entry.identity().takeIf { it in list.identities } }) { entry, _ -> wipe.adoptOwnDiaryEntry(entry) },
        AdoptedKind(OWN_COURSE_COLLECTION, KIND_DELETE_MEDICATION_ENTRY, { medication.remoteOwnMedicationEntries.value }, { it.canonicalId to it.updatedAt },
            listedAs = { course, list -> list.courseIdentityOf(course) }) { course, _ ->
            wipe.adoptOwnCourse(course, medication.remoteOwnMedicationRecords.value.firstOrNull { it.id == course.medicationId })
        },
        AdoptedKind("medicationTakenLogs", KIND_DELETE_MEDICATION_TAKEN_LOG, { medication.remoteOwnMedicationTakenLogs.value }, { it.id to it.updatedAt },
            listedAs = { log, list -> takenIdentityOf(log, list) }) { log, identity -> wipe.adoptOwnTakenLog(log, identity as OwnTakenIdentity) },
    )

    private fun takenIdentityOf(log: MedicationTakenLog, list: OwnCollection): OwnTakenIdentity? =
        listening.deliveredCourses()[log.medicationEntryId]?.takeIf { log.id in list.ids }?.let { OwnTakenIdentity(log.id, it, log.date) }
    private val _rowsChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val rowsChanged: SharedFlow<Unit> = _rowsChanged.asSharedFlow()
    private var heldSession: Int? = null
    private val held = HashSet<HeldRecord>()

    init {
        scope.launch {
            combine(
                own.collections, diary.remoteOwnSymptomMarks, diary.remoteOwnQuickMarks, diary.remoteOwnDiaryDetails,
                medication.remoteOwnMedicationEntries, medication.remoteOwnMedicationRecords, medication.remoteOwnMedicationTakenLogs
            ) { }.collect { adopt() }
        }
    }

    suspend fun adopt() = lock.withLock {
        val session = listening.session()?.first ?: return@withLock
        val deletions = deletionGuard.since()
        if (!deletions.isClear()) return@withLock retryOnRelease()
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
        val wrote = kinds.sumOf { it.adoptListed(session, tombstones, deletions) }
        if (!deletions.isClear()) retryOnRelease()
        if (wrote > 0) {
            _rowsChanged.tryEmit(Unit)
            AppLog.i(TAG) { "Kept $wrote records another writer made for this account" }
        }
    }

    private var retryPending = false

    private fun retryOnRelease() {
        if (retryPending) return
        retryPending = true
        scope.launch {
            deletionGuard.running.first { !it }
            lock.withLock { retryPending = false }
            adopt()
        }
    }

    private suspend fun <T> AdoptedKind<T>.adoptListed(session: Int, tombstones: Map<Tombstone, Long>, deletions: AccountDeletionGuard.Since): Int {
        val list = listening.latestList(session, collection) ?: return 0
        val due = records().withoutTombstoned(tombstones, tombstoneKind, null, stamp).filter { heldKey(it) !in held }
            .mapNotNull { record -> listedAs(record, list)?.let { record to it } }
        var wrote = 0
        for ((record, identity) in due) {
            if (listening.latestList(session, collection) == null || !deletions.isClear()) break
            val result = tryAdopt(record, identity, deletions)
            if (result == WROTE || result == HELD) held += heldKey(record)
            if (result == WROTE) wrote++
        }
        return wrote
    }

    private suspend fun <T> AdoptedKind<T>.tryAdopt(record: T, identity: OwnDocIdentity, deletions: AccountDeletionGuard.Since): OwnAdoption? = try {
        deletions.writeIfClear { adopt(record, identity) }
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
    val stamp: (T) -> Pair<Long, Long>,
    val listedAs: (T, OwnCollection) -> OwnDocIdentity?,
    val adopt: suspend (T, OwnDocIdentity) -> OwnAdoption
) {
    fun heldKey(record: T): HeldRecord = stamp(record).let { (id, updatedAt) -> HeldRecord(collection, id, updatedAt) }
}

private fun SymptomMark.identity() = OwnMarkIdentity(id, date, createdAt)
private fun QuickMark.identity() = OwnQuickMarkIdentity(id, date, icon, timeSlot, hour)
private fun DiaryEntryWithDetails.identity() = OwnEntryIdentity(entry.id, entry.date, entry.createdAt)

private fun OwnCollection.courseIdentityOf(course: MedicationEntry): OwnDocIdentity? =
    identities.firstOrNull { it is OwnCourseIdentity && it.docId == course.canonicalId && it.createdAt == course.createdAt }

private data class HeldRecord(val collection: String, val id: Long, val updatedAt: Long)

