package ee.nano.sync

import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import ee.nano.domain.sync.RelationCommandErrors
import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.FirebaseFirestoreException
import dev.gitlive.firebase.firestore.Source
import ee.nano.data.remote.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_QUICK_MARK
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_SYMPTOM_MARK
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_DIARY_ENTRY
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_MEDICATION_ENTRY
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_MEDICATION_RECORD
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_MEDICATION_TAKEN_LOG
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.sync.*
import ee.nano.notification.ReminderSyncManager
import ee.nano.notification.ReminderSyncInstallState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.absoluteValue
import ee.nano.util.AppLog

class SyncService internal constructor(
    private val scope: CoroutineScope,
    private val profileStore: ISyncProfileStore,
    private val medications: IMedicationRepository,
    private val localDataWipe: ILocalDataWipe,
    private val reminders: IMedicationReminderScheduler,
    private val firebase: IFirebaseProvider,
    private val installRecord: InstallRecord,
    private val systemNotifications: SystemNotificationPlatform,
    private val reminderInstallState: ReminderSyncInstallState,
    private val pendingCleanups: IPendingCleanupRepository,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: IClock,
    writeOrder: RemoteWriteOrder = RemoteWriteOrder(),
    private val accountDeletionGuard: AccountDeletionGuard = AccountDeletionGuard(),
    private val outbox: IOutboxRepository,
) : SyncAuthState, OwnRemoteData, LinkedChildrenData, DependentsData, LinkedParentsData, ListenerSettlement,
    RelationsState, RelationCommands, DiaryRemoteWrites, MedicationRemoteWrites, AccountCommands, RemoteStamps {
    private val authManager = AuthSyncManager(scope)
    private val profileManager = ProfileSyncManager(scope, profileStore)
    private val _writeRejected = MutableStateFlow(false)
    private val _uploaded = MutableSharedFlow<SentRecord>(extraBufferCapacity = UPLOADED_BUFFER)
    override val uploaded: SharedFlow<SentRecord> = _uploaded.asSharedFlow()
    private val _superseded = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val superseded: SharedFlow<Unit> = _superseded.asSharedFlow()
    private val rowsReplaced = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val diaryManager = DiarySyncManager(scope, _uploaded::tryEmit, { _superseded.tryEmit(Unit) }) { _writeRejected.value = true }
    private val medicationManager = MedicationSyncManager(scope, clock, _uploaded::tryEmit, { _superseded.tryEmit(Unit) }) { _writeRejected.value = true }
    private val relationManager = RelationSyncManager(scope, profileStore)

    private val tombstones = queuedTombstones(pendingCleanups, scope)

    private val dependentTarget =
        DependentTargetResolver(profileManager.dependents, profileManager.dependentsConfirmedFor, profileManager.linkedChildren, authManager.currentUid)
    private val heldBack = HeldBackWrites(scope, dependentTarget, writeOrder, pendingCleanups) { _writeRejected.value = true }
    private val unlinked = UnlinkedChildren(localDataWipe, profileStore)
    private val childRetry = ChildRecordListenersRetry(scope, unlinked, profileManager.linkedChildren) { listenToChildMarks(it) }

    override val isAvailable: StateFlow<Boolean> = authManager.isAvailable
    override val currentUid: StateFlow<String?> = authManager.currentUid
    override val linkedChildren: StateFlow<List<LinkedChild>> = profileManager.linkedChildren
    override val linkedChildrenLoaded: StateFlow<Boolean> = profileManager.linkedChildrenLoaded
    private val coParents: CoParentListeners = CoParentListeners(
        onFailed = { coParentRetry.failed(SyncTarget.Child(it)) },
        onDelivered = { coParentRetry.delivered(SyncTarget.Child(it)) }
    )
    private val coParentRetry: ChildRecordListenersRetry =
        ChildRecordListenersRetry(scope, unlinked, profileManager.linkedChildren, keyPrefix = "co-parents") { childUid ->
            authManager.db?.let { coParents.listen(it, childUid) }
        }
    override val childrenLinkedParents: StateFlow<Map<String, List<LinkedParent>>> = coParents.parentsOfChildren
    override val childrenQuickMarks: StateFlow<Map<String, List<QuickMark>>> = diaryManager.childrenQuickMarks.hidingTombstonedByPerson(tombstones, KIND_DELETE_QUICK_MARK) { it.id to it.updatedAt }
    override val childrenDiaryEntries: StateFlow<Map<String, List<DiaryEntry>>> = diaryManager.childrenDiaryEntries.hidingTombstonedByPerson(tombstones, KIND_DELETE_DIARY_ENTRY) { it.id to it.updatedAt }
    override val childrenDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>> = diaryManager.childrenDiaryDetails.hidingTombstonedByPerson(tombstones, KIND_DELETE_DIARY_ENTRY) { it.entry.id to it.entry.updatedAt }
    override val childrenSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = diaryManager.childrenSymptomMarks.hidingTombstonedByPerson(tombstones, KIND_DELETE_SYMPTOM_MARK) { it.id to it.updatedAt }
    override val childrenMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = medicationManager.childrenMedicationEntries.hidingTombstonedByPerson(tombstones, KIND_DELETE_MEDICATION_ENTRY) { it.canonicalId to it.updatedAt }
    override val childrenMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = medicationManager.childrenMedicationRecords.hidingTombstonedByPerson(tombstones, KIND_DELETE_MEDICATION_RECORD) { it.id to it.updatedAt }
    override val childrenMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = medicationManager.childrenMedicationTakenLogs.hidingTombstonedByPerson(tombstones, KIND_DELETE_MEDICATION_TAKEN_LOG) { it.id to it.updatedAt }
    override val childrenEvidenceErrors: StateFlow<Map<String, Map<String, String>>> = diaryManager.childrenEvidenceErrors
    override val hasLinkedParents: StateFlow<Boolean> = profileManager.hasLinkedParents
    override val linkedParentsLoaded: StateFlow<Boolean> get() = profileManager.linkedParentsLoaded
    override val linkedParentsList: StateFlow<List<LinkedParent>> = profileManager.linkedParentsList
    override val remoteOwnSymptomMarks: StateFlow<List<SymptomMark>> = diaryManager.remoteOwnSymptomMarks.hidingTombstoned(tombstones, KIND_DELETE_SYMPTOM_MARK) { it.id to it.updatedAt }
    override val remoteOwnMedicationEntries: StateFlow<List<MedicationEntry>> = medicationManager.remoteOwnMedicationEntries.hidingTombstoned(tombstones, KIND_DELETE_MEDICATION_ENTRY) { it.canonicalId to it.updatedAt }
    override val remoteOwnMedicationRecords: StateFlow<List<MedicationRecord>> = medicationManager.remoteOwnMedicationRecords.hidingTombstoned(tombstones, KIND_DELETE_MEDICATION_RECORD) { it.id to it.updatedAt }
    override val remoteOwnMedicationTakenLogs: StateFlow<List<MedicationTakenLog>> = medicationManager.remoteOwnMedicationTakenLogs.hidingTombstoned(tombstones, KIND_DELETE_MEDICATION_TAKEN_LOG) { it.id to it.updatedAt }
    override val remoteOwnQuickMarks: StateFlow<List<QuickMark>> = diaryManager.remoteOwnQuickMarks.hidingTombstoned(tombstones, KIND_DELETE_QUICK_MARK) { it.id to it.updatedAt }
    override val remoteOwnDiaryEntries: StateFlow<List<DiaryEntry>> = diaryManager.remoteOwnDiaryEntries.hidingTombstoned(tombstones, KIND_DELETE_DIARY_ENTRY) { it.id to it.updatedAt }
    override val remoteOwnDiaryDetails: StateFlow<List<DiaryEntryWithDetails>> = diaryManager.remoteOwnDiaryDetails.hidingTombstoned(tombstones, KIND_DELETE_DIARY_ENTRY) { it.entry.id to it.entry.updatedAt }
    override val dependents: StateFlow<List<DependentPerson>> = profileManager.dependents
    override val linkedParentsSettled: StateFlow<Boolean> get() = profileManager.linkedParentsSettled
    override val dependentsSettled: StateFlow<Boolean> get() = profileManager.dependentsSettled
    override val settledListenerKeys: StateFlow<Set<String>> get() = listenerManager.settledKeys
    override val failedListenerKeys: StateFlow<Set<String>> get() = listenerManager.failedKeys
    override val ownRecordsListened: StateFlow<Boolean?> get() = ownRecords.listened
    override val savedRowsChanged: Flow<Unit> get() = merge(ownDeletionSweep.rowsChanged, ownRecordAdoption.rowsChanged, rowsReplaced)
    override val dependentSymptomMarks: StateFlow<Map<String, List<SymptomMark>>> = diaryManager.dependentSymptomMarks.hidingTombstonedByPerson(tombstones, KIND_DELETE_SYMPTOM_MARK) { it.id to it.updatedAt }
    override val dependentQuickMarks: StateFlow<Map<String, List<QuickMark>>> = diaryManager.dependentQuickMarks.hidingTombstonedByPerson(tombstones, KIND_DELETE_QUICK_MARK) { it.id to it.updatedAt }
    override val dependentDiaryDetails: StateFlow<Map<String, List<DiaryEntryWithDetails>>> = diaryManager.dependentDiaryDetails.hidingTombstonedByPerson(tombstones, KIND_DELETE_DIARY_ENTRY) { it.entry.id to it.entry.updatedAt }
    override val dependentMedicationEntries: StateFlow<Map<String, List<MedicationEntry>>> = medicationManager.dependentMedicationEntries.hidingTombstonedByPerson(tombstones, KIND_DELETE_MEDICATION_ENTRY) { it.canonicalId to it.updatedAt }
    override val dependentMedicationRecords: StateFlow<Map<String, List<MedicationRecord>>> = medicationManager.dependentMedicationRecords.hidingTombstonedByPerson(tombstones, KIND_DELETE_MEDICATION_RECORD) { it.id to it.updatedAt }
    override val dependentMedicationTakenLogs: StateFlow<Map<String, List<MedicationTakenLog>>> = medicationManager.dependentMedicationTakenLogs.hidingTombstonedByPerson(tombstones, KIND_DELETE_MEDICATION_TAKEN_LOG) { it.id to it.updatedAt }
    override val roleChangeRequests: StateFlow<List<RoleChangeRequest>> = relationManager.roleChangeRequests
    override val accountDeletionRequests: StateFlow<List<AccountDeletionRequest>> = relationManager.accountDeletionRequests
    override val systemMessages: StateFlow<List<SystemMessage>> = relationManager.systemMessages
    override val roleChangePending: StateFlow<Boolean> = relationManager.roleChangePending
    override val lastError: StateFlow<String?> = authManager.lastError
    override val writeRejected: StateFlow<Boolean> = _writeRejected.asStateFlow()

    private val listenerManager = FirestoreListenerManager()
    private val ownRoomLock = Mutex()
    override val accountDeletionRunning: StateFlow<Boolean> get() = accountDeletionGuard.running
    internal val personCourses = PersonCourseDeletions(scope, localDataWipe, medications, reminders, ownRoomLock, accountDeletionGuard.deletedDocuments)
    private val ownMirror = OwnMirror(diaryManager, medicationManager)
    private val ownRecords = OwnRecordsListeners(
        scope, listenerManager, ::dbOrThrow, ownMirror, OwnInstall(installRecord, clock),
        OwnRecordsListeners.linkedParents(profileManager.linkedParentsSettled, profileManager.hasLinkedParents)
    )

    private val systemNotifier = SystemMessageNotifier(profileStore, systemNotifications)
    private val childRequests = ChildRequestListeners(listenerManager, relationManager, systemNotifier, { dbOrThrow() }) { register ->
        ChildRecordListenersRetry(scope, unlinked, profileManager.linkedChildren, keyPrefix = "child-requests", register = register)
    }

    private val dependentCleanup = DependentLocalCleanup(
        scope, profileManager, localDataWipe,
        DependentLocalCleanup.Hooks(
            removeListeners = { listenerManager.removeDependentListeners(it); personCourses.forget(it) },
            cancelReminders = ::cancelDependentReminders,
            forgetSyncedData = { depId ->
                diaryManager.onDependentRemoved(depId)
                medicationManager.onDependentRemoved(depId)
                profileStore.clearPerson(depId)
            },
            db = ::dbOrThrow,
            setLastError = { authManager.setLastError(it) },
            toListAgain = { it in profileStore.dependentsToAdopt() },
        ),
        RemovedDependentHolds(profileStore, clock, { reminders.rescheduleAllReminders() }) { depId ->
            currentUid.value?.let { listenerManager.removeDependentListeners(depId); listenToDependentMarks(it, depId) }
        },
    )

    private val reminderSyncManager = ReminderSyncManager(
        reminderInstallState, this, this, this, this, ::getOwnerNickname, medications, scope, ioDispatcher,
        reminders = reminders, ownCollections = ownRecords.collections, ownRoomLock = ownRoomLock, personCourses = personCourses.courses,
        onReplan = personCourses::retry, todayProvider = { DateUtils.today(clock) },
        deletedByAccountDeletion = { person, id -> accountDeletionGuard.deletedDocuments.has(person, OWN_COURSE_COLLECTION, id) }
    )
    internal val ownDeletionSweep = OwnDeletionSweep(
        scope, ownRecords, localDataWipe, reminders, ownRoomLock,
        OwnSweepHolds(accountDeletionGuard.deletedDocuments) { profileStore.pendingIdentitySwitches().isNotEmpty() }
    )
    internal val ownRecordAdoption = OwnRecordAdoption(scope, ownRecords, ownMirror, pendingCleanups, localDataWipe, ownRoomLock, accountDeletionGuard)

    private val session =
        SessionStart(profileStore, firebase, authManager, scope, SessionStart.SignIns(::signInAnonymously, ::onSignedIn, ::closeDeletedSession))
    private val interruptedDeletion = InterruptedAccountDeletion(accountDeletionGuard, localDataWipe, medications, reminders, session)

    init {
        if (!accountDeletionGuard.finishInterrupted(scope, ::replanAfterUnfinishedDeletion, interruptedDeletion::finish)) session.startNow()
        reminderSyncManager.start()
        scope.launch { profileManager.linkedChildren.collect { children -> coParents.keepOnly(authManager.db, children.mapTo(HashSet()) { it.uid }) } }
    }

    private fun replanAfterUnfinishedDeletion() {
        reminders.rescheduleAllReminders()
        rescheduleSyncedReminders()
    }

    fun signOutAndRestore() {
        authManager.signOutAndRestore(
            resetListeners = { resetListeners() },
            clearRemoteDataFlows = { clearRemoteDataFlows() },
            onAnonymousSignIn = { signInAnonymously() }
        )
    }

    private suspend fun signInAnonymously() {
        authManager.signInAnonymously { onSignedIn(it) }
    }

    private suspend fun onSignedIn(uid: String) {
        resetListeners()
        clearRemoteDataFlows()
        dependentCleanup.onSignedIn()
        authManager.setCurrentUid(uid)
        profileStore.setFirebaseUid(uid)
        listenToLinkedChildren(uid)
        listenToDependents(uid)
        sweepUnlinkedChildren(uid)
        listenToLinkedParents(uid)
        ownRecords.start(uid, DateUtils.today(clock))
        listenToMessages(uid)
        listenToOwnRoleChangeRequest(uid)
        profileManager.listenToOwnProfile(dbOrThrow(), uid) { }
        profileManager.uploadProfile(dbOrThrow(), uid)
    }

    private fun clearRemoteDataFlows() {
        _writeRejected.value = false
        profileManager.clear()
        diaryManager.clear()
        medicationManager.clear()
        relationManager.clear()
    }

    override suspend fun awaitCurrentUid(timeoutMillis: Long) = authManager.awaitCurrentUid(timeoutMillis)

    internal class DependentBeingDeletedException : IllegalStateException("The dependent is being deleted")

    internal class ChildUnlinkedException : IllegalStateException("The child was unlinked")

    private suspend inline fun <T> awaitedWrite(uid: String, write: (current: String, isDependent: Boolean) -> T): T {
        writeBlock(uid)?.let { throw it }
        val current = currentUid.value ?: error("No user")
        val isDependent = dependentTarget.resolve(uid, current)
        writeBlock(uid)?.let { throw it }
        check(currentUid.value == current) { "The user changed" }
        return write(current, isDependent)
    }

    private fun writeBlock(uid: String): IllegalStateException? = when {
        dependentCleanup.skipDeletingDependent(uid) -> DependentBeingDeletedException()
        uid in unlinked -> ChildUnlinkedException()
        else -> null
    }

    private fun <T> liveWrite(uid: String, record: Tombstone, remoteOnly: Boolean, sent: T, write: (current: String, isDep: Boolean, sent: T) -> Unit) {
        val deletions = accountDeletionGuard.since()
        if (dependentCleanup.skipDeletingDependent(uid) || uid in unlinked) return
        val current = currentUid.value ?: return
        val retry = {
            if (remoteOnly) accountDeletionGuard.retryWhenReleased(scope, { currentUid.value == current }) { liveWrite(uid, record, remoteOnly, sent, write) }
        }
        val generation = unlinked.generation(uid)
        val stillWanted = {
            currentUid.value == current && !dependentCleanup.skipDeletingDependent(uid) && uid !in unlinked && unlinked.generation(uid) == generation
        }
        if (!deletions.queueMaySend()) retry()
        else heldBack.route(HeldBackWrites.Write(uid, current, record, stillWanted) { deletions.issueIfClear { write(current, it, sent) } ?: retry() },
            remoteOnly)
    }

    override fun uploadQuickMark(uid: String, mark: QuickMark, isCorrection: Boolean) =
        liveWrite(uid, Tombstone(KIND_DELETE_QUICK_MARK, uid, mark.id), false, mark.copy(updatedAt = sendTime(mark.updatedAt)))
            { c, d, m -> diaryManager.uploadQuickMark(dbOrThrow(), c, uid, m, d, isCorrection) }
    override suspend fun uploadQuickMarkAwait(uid: String, mark: QuickMark) = awaitedWrite(uid) { current, isDep -> diaryManager.uploadQuickMarkAwait(dbOrThrow(), current, uid, mark, isDep) }
    override suspend fun deleteQuickMarkRemoteAwait(uid: String, markId: Long) =
        awaitedWrite(uid) { current, isDep -> diaryManager.deleteQuickMarkRemoteAwait(dbOrThrow(), current, uid, markId, isDep) }
    override fun uploadSymptomMark(uid: String, mark: SymptomMark, remoteOnly: Boolean) =
        liveWrite(uid, Tombstone(KIND_DELETE_SYMPTOM_MARK, uid, mark.id), remoteOnly, mark.copy(updatedAt = sendTime(mark.updatedAt)))
            { c, d, m -> diaryManager.uploadSymptomMark(dbOrThrow(), c, uid, m, d) }
    override suspend fun fetchSymptomMarks(uid: String): List<SymptomMark> = diaryManager.fetchSymptomMarks(dbOrThrow(), uid)

    override suspend fun uploadDiaryEntryFullAwait(uid: String, entry: DiaryEntry, s: List<DiarySymptom>, a: List<AllergenEntry>, sr: List<SymptomRecord>) =
        awaitedWrite(uid) { current, isDep -> diaryManager.uploadDiaryEntryFullAwait(dbOrThrow(), current, uid, entry, s, a, sr, isDep) }
    override suspend fun deleteDiaryEntryRemoteAwait(uid: String, entryId: Long) =
        awaitedWrite(uid) { current, isDep -> diaryManager.deleteDiaryEntryRemoteAwait(dbOrThrow(), current, uid, entryId, isDep) }
    override suspend fun uploadSymptomMarkAwait(uid: String, mark: SymptomMark) = awaitedWrite(uid) { current, isDep -> diaryManager.uploadSymptomMarkAwait(dbOrThrow(), current, uid, mark, isDep) }
    override suspend fun deleteSymptomMarkRemoteAwait(uid: String, markId: Long) =
        awaitedWrite(uid) { current, isDep -> diaryManager.deleteSymptomMarkRemoteAwait(dbOrThrow(), current, uid, markId, isDep) }
    override fun uploadMedicationRecord(uid: String, record: MedicationRecord) =
        liveWrite(uid, Tombstone(KIND_DELETE_MEDICATION_RECORD, uid, record.id), false, record.copy(updatedAt = sendTime(record.updatedAt)))
            { c, d, r -> medicationManager.uploadMedicationRecord(dbOrThrow(), c, uid, r, d) }
    override suspend fun uploadMedicationRecordAwait(uid: String, record: MedicationRecord) = awaitedWrite(uid) { current, isDep -> medicationManager.uploadMedicationRecordAwait(dbOrThrow(), current, uid, record, isDep) }
    override suspend fun deleteMedicationRecordRemoteAwait(uid: String, recordId: Long) =
        awaitedWrite(uid) { current, isDep -> medicationManager.deleteMedicationRecordRemoteAwait(dbOrThrow(), current, uid, recordId, isDep) }
    override fun uploadMedicationEntry(uid: String, entry: MedicationEntry, record: MedicationRecord?, remoteOnly: Boolean) =
        liveWrite(uid, Tombstone(KIND_DELETE_MEDICATION_ENTRY, uid, entry.canonicalId), remoteOnly, entry.copy(updatedAt = sendTime(entry.updatedAt)))
            { c, d, e -> medicationManager.uploadMedicationEntry(dbOrThrow(), c, uid, e, record, d) }
    override suspend fun uploadMedicationEntryAwait(uid: String, entry: MedicationEntry, record: MedicationRecord?) =
        awaitedWrite(uid) { current, isDep -> medicationManager.uploadMedicationEntryAwait(dbOrThrow(), current, uid, entry, record, isDep) }
    override suspend fun uploadMedicationStatusAwait(uid: String, courseId: Long, status: MedicationStatus, derivedFrom: Long) =
        awaitedWrite(uid) { me, isDep -> medicationManager.updateCourseStatusAwait(dbOrThrow().marksRoot(me, uid, isDep), courseId, status, derivedFrom) }

    override suspend fun deleteMedicationEntryRemoteAwait(uid: String, entryId: Long) =
        awaitedWrite(uid) { current, isDep -> medicationManager.deleteMedicationEntryRemoteAwait(dbOrThrow(), current, uid, entryId, isDep) }
    override fun uploadMedicationTakenLog(uid: String, log: MedicationTakenLog, remoteOnly: Boolean) {
        val fact = Tombstone(KIND_DELETE_MEDICATION_TAKEN_LOG, uid, medicationTakenFactId(log.medicationEntryId, log.date))
        liveWrite(uid, fact, remoteOnly, log.copy(updatedAt = sendTime(0L))) { current, isDep, sent ->
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    medicationManager.uploadMedicationTakenLogAwait(dbOrThrow(), current, uid, sent, isDep)
                    _uploaded.tryEmit(SentRecord.TakenFact(log.medicationEntryId, log.date))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Log upload failed", e)
                    if (e.isPermissionDenied()) _writeRejected.value = true
                }
            }
        }
    }
    override suspend fun uploadMedicationTakenLogAwait(uid: String, log: MedicationTakenLog) =
        awaitedWrite(uid) { current, isDep -> medicationManager.uploadMedicationTakenLogAwait(dbOrThrow(), current, uid, log, isDep) }
    override suspend fun deleteMedicationTakenLogRemoteAwait(uid: String, logId: Long) =
        awaitedWrite(uid) { current, isDep -> medicationManager.deleteMedicationTakenLogRemoteAwait(dbOrThrow(), current, uid, logId, isDep) }
    override suspend fun serverUpdatedAt(uid: String, collection: SyncedCollection, id: Long): Long? =
        awaitedWrite(uid) { current, isDep -> readServerUpdatedAt(dbOrThrow().marksRoot(current, uid, isDep), collection, id) }
    override suspend fun serverCopy(uid: String, collection: SyncedCollection, id: Long): ServerCopy? =
        awaitedWrite(uid) { current, isDep -> readServerCopy(dbOrThrow().marksRoot(current, uid, isDep), collection, id) }
    override fun uploadDiaryEntry(uid: String, entry: DiaryEntry) = uploadDiaryEntryFull(uid, entry, emptyList(), emptyList(), emptyList())

    override fun uploadDiaryEntryFull(uid: String, entry: DiaryEntry, s: List<DiarySymptom>, a: List<AllergenEntry>, sr: List<SymptomRecord>) =
        liveWrite(uid, Tombstone(KIND_DELETE_DIARY_ENTRY, uid, entry.id), false, entry.copy(updatedAt = sendTime(entry.updatedAt)))
            { c, d, e -> diaryManager.uploadDiaryEntryFull(dbOrThrow(), c, uid, e, s, a, sr, d) }

    override suspend fun generatePairingCode() = relationManager.generatePairingCode(dbOrThrow(), currentUid.value ?: "", { authManager.setLastError(it) })
    override fun withdrawPairingCode(code: String) = relationManager.withdrawPairingCode(dbOrThrow(), code)
    override fun listenToPairingCodeDeletion(code: String, onDeleted: () -> Unit) {
        val thisReg = arrayOfNulls<ListenerRegistration>(1)
        val reg = dbOrThrow().collection("pairingCodes").document(code)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    AppLog.w(TAG, "pairingCode listener failed", err)
                    listenerManager.clearPairingCodeListenerIf(thisReg[0])
                    return@addSnapshotListener
                }
                if (snap != null && !snap.exists) { onDeleted(); listenerManager.clearPairingCodeListenerIf(thisReg[0]) }
            }
        thisReg[0] = reg
        listenerManager.setPairingCodeListener(reg)
    }
    override suspend fun previewChildByCode(code: String) = relationManager.previewChildByCode(dbOrThrow(), currentUid.value ?: "", code, linkedChildren.value, { authManager.setLastError(it) })
    override suspend fun linkChildByCode(code: String, allowExistingUpdate: Boolean): LinkedChild? {
        val db = dbOrThrow()
        val parentUid = currentUid.value ?: run { authManager.setLastError("sync.error.link_failed"); return null }
        val preview = previewChildByCode(code) ?: return null
        if (preview.isAlreadyLinked && !allowExistingUpdate) { authManager.setLastError("sync.error.already_linked"); return null }
        return try {
            db.collection("users").document(parentUid).collection("linkedChildren").document(preview.childUid)
                .set(linkedChildToFirestore(preview.nickname, preview.avatar)).await()
            try {
                db.collection("users").document(preview.childUid).collection("linkedParents").document(parentUid)
                    .set(linkedParentToFirestore(profileStore.get().nickname, profileStore.get().avatar, pairingCode = preview.code)).await()
            } catch (e: FirebaseFirestoreException) {
                relationManager.undoHalfLink(db, parentUid, preview, e) { authManager.setLastError(it) }
                return null
            }
            val child = LinkedChild(preview.childUid, preview.nickname, preview.avatar, preview.childUid.hashCode().absoluteValue % CHILD_COLOR_COUNT)
            profileManager.updateLinkedChildren { list -> list.filterNot { it.uid == child.uid } + child }
            listenToChildMarks(preview.childUid)
            profileStore.setPairingCode(null)
            withContext(NonCancellable) {
                try { db.collection("pairingCodes").document(preview.code).delete().await() } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    AppLog.w(TAG, "Consuming the pairing code after linking failed", e)
                }
                try { db.collection("users").document(preview.childUid).collection("profile").document("data").update("pairingCode", null).await() } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    AppLog.w(TAG, "Clearing the child's pairing code after linking failed", e)
                }
            }
            child
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "linkChild failed", e)
            authManager.setLastError("sync.error.link_failed")
            null
        }
    }
    override fun unlinkChild(childUid: String) {
        val db = dbOrThrow()
        val parentUid = currentUid.value ?: return
        profileManager.removeLinkedChild(childUid)
        removeChildRequestListeners(childUid)
        forgetChild(childUid)
        scope.launch {
            val failed = !relationManager.unlinkChild(db, parentUid, childUid)
            if (failed) authManager.setLastError("sync.error.unlink_failed")
            if (profileManager.endUnlink(childUid, failed)) onChildListed(childUid)
        }
    }

    private fun forgetChild(childUid: String) {
        val generation = unlinked.onUnlinked(childUid)
        val syncedEntries = childrenMedicationEntries.value[childUid].orEmpty()
        listenerManager.removeChildListeners(childUid); personCourses.forget(childUid); childRetry.forget(childUid)
        diaryManager.onChildRemoved(childUid)
        medicationManager.onChildRemoved(childUid)
        scope.launch { unlinked.wipeUnlinked(childUid, generation) { cancelPersonReminders(childUid, syncedEntries) } }
    }

    private fun onChildListed(childUid: String) {
        unlinked.onListed(childUid)
        listenToChildMarks(childUid)
        childRequests.listen(childUid)
    }

    private fun sweepUnlinkedChildren(parentUid: String) {
        if (!unlinked.startSweep()) return
        scope.launch {
            combine(profileManager.linkedChildrenConfirmedFor, profileManager.dependentsConfirmedFor, currentUid) { children, deps, uid ->
                uid != parentUid || (children == parentUid && deps == parentUid)
            }.first { it }
            if (currentUid.value != parentUid) return@launch
            val isListed = { uid: String -> linkedChildren.value.any { it.uid == uid } }
            unlinked.sweep(parentUid, isListed, dependents.value.map { it.id }.toSet()) { cancelPersonReminders(it, emptyList()) }
        }
    }

    private fun runCommand(errorKey: String, command: suspend () -> CommandOutcome) =
        runRelationCommand(scope, errorKey, lastError, authManager::setLastError, command)

    override fun requestRoleChange() =
        runCommand(RelationCommandErrors.REQUEST_FAILED) { relationManager.requestRoleChange(dbOrThrow(), currentUid.value ?: "") }
    override fun approveRoleChange(childUid: String) =
        runCommand(RelationCommandErrors.DECISION_FAILED) { relationManager.approveRoleChange(dbOrThrow(), currentUid.value ?: "", childUid) }
    override fun denyRoleChange(childUid: String) {
        val parentUid = currentUid.value ?: return
        runCommand(RelationCommandErrors.DECISION_FAILED) { relationManager.denyRoleChange(dbOrThrow(), parentUid, childUid) }
    }
    override fun requestAccountDeletion() =
        runCommand(RelationCommandErrors.REQUEST_FAILED) { relationManager.requestAccountDeletion(dbOrThrow(), currentUid.value ?: "") }
    override fun approveAccountDeletion(childUid: String) {
        val nickname = linkedChildren.value.find { it.uid == childUid }?.nickname
        runCommand(RelationCommandErrors.DECISION_FAILED) { relationManager.approveAccountDeletion(dbOrThrow(), currentUid.value ?: "", childUid, nickname) }
    }
    override fun denyAccountDeletion(childUid: String) =
        runCommand(RelationCommandErrors.DECISION_FAILED) { relationManager.denyAccountDeletion(dbOrThrow(), currentUid.value ?: "", childUid) }
    override fun deleteMessage(messageId: String) = relationManager.deleteMessage(dbOrThrow(), currentUid.value ?: "", messageId)

    override suspend fun deleteAccount(): Boolean {
        return accountDeletionGuard.runIfFree(false, ::replanAfterUnfinishedDeletion) {
            val uid = currentUid.value ?: return false
            val db = dbOrThrow()
            val resend = FailedDeletionResend(uid, accountDeletionGuard, outbox, profileStore, scope, pendingCleanups, ioDispatcher)
            var remoteDone = false
            try {
                accountDeletionGuard.markers.remoteStarting(uid)
                accountDeletionGuard.awaitWritesBeforeReading { db.waitForPendingWrites() }
                val userDoc = db.collection("users").document(uid)
                val dependentDocs = userDoc.collection("dependents").serverDocs().also(resend::dependentsRead).map { it.reference }
                val data = markDocsToDelete(db, uid, dependentDocs.map { it.id }, resend)
                listOf("messages", OwnRecordsListeners.DEVICES).forEach { userDoc.collection(it).serverDocs().mapTo(data) { doc -> doc.reference } }
                val parentLinks = userDoc.collection("linkedParents").serverDocs()
                parentLinks.forEach { parent ->
                    RelationSyncManager.WITHDRAWN_ON_ACCOUNT_DELETION.forEach { type ->
                        data.add(db.collection("users").document(parent.id).collection("messages")
                            .document(RelationSyncManager.childMessageId(type, uid)))
                    }
                }
                data += listOf("roleChangeRequests", "accountDeletionRequests").map { db.collection(it).document(uid) }

                val links = linkDeletionGroups(db, uid, userDoc.collection("linkedChildren").serverDocs(), parentLinks)
                profileStore.get().pairingCode?.let { code ->
                    val codeDoc = db.collection("pairingCodes").document(code).get(Source.SERVER).await()
                    if (codeDoc.exists && codeDoc.getString("uid") == uid) links.add(BatchGroup(listOf(codeDoc.reference)))
                }

                ownRecords.forgetRegistration()
                deleteInBatches(db, data, resend::beforeMarksCommit)
                deleteInBatches(db, dependentDocs, resend::beforeDependentsCommit)
                deleteGroupsInBatches(db, links)
                deleteInBatches(db, listOf(userDoc.collection("profile").document("data")))
                remoteDone = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "deleteAccount failed", e)
                authManager.setLastError("sync.error.account_delete_failed")
                return false
            } finally {
                if (!remoteDone) resend.restoreUnqueued(db)
            }
            accountDeletionGuard.remoteFinished()
            try {
                cancelAllReminders()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Cancelling reminders before the account wipe failed", e)
            }
            val wiped = localDataWipe.clearAllUserDataRetrying()
            if (wiped) accountDeletionGuard.localWiped(uid) else accountDeletionGuard.localWipeFailed()
            closeDeletedSession(uid)
            if (wiped) accountDeletionGuard.markers.finished()
            if (!wiped) authManager.setLastError(LOCAL_DATA_LEFT_ERROR)
            return true
        }
    }

    override fun createDependent(parentUid: String, nickname: String, avatar: String) = profileManager.createDependent(dbOrThrow(), parentUid, nickname, avatar, { authManager.setLastError(it) })
    override fun updateDependent(parentUid: String, depId: String, nickname: String, avatar: String) = profileManager.updateDependent(dbOrThrow(), parentUid, depId, nickname, avatar, { authManager.setLastError(it) })
    override suspend fun deleteDependent(parentUid: String, depId: String): Boolean =
        profileManager.deleteDependent(dbOrThrow(), parentUid, depId, { authManager.setLastError(it) }) {
            dependentCleanup.cleanUpOrRememberRemoved(parentUid, it)
        }

    override fun rescheduleSyncedReminders() = reminderSyncManager.resyncAll()

    override fun reloadOwnData() {
        if (!isAvailable.value) return
        val uid = currentUid.value ?: return
        listenToLinkedParents(uid)
        ownRecords.retry(givenUpOnly = false)
        ownRecords.reattach(uid)
        profileManager.retryStoppedListeners(); childRetry.retry(givenUpOnly = false); childRequests.retry(givenUpOnly = false)
        coParentRetry.retry(givenUpOnly = false)
    }

    override fun retryGivenUpListeners() {
        if (!isAvailable.value) return
        profileManager.retryGivenUpListeners()
        ownRecords.retry(givenUpOnly = true); childRetry.retry(givenUpOnly = true); childRequests.retry(givenUpOnly = true)
        coParentRetry.retry(givenUpOnly = true)
    }

    private suspend fun cancelDependentReminders(depId: String) =
        cancelPersonReminders(depId, dependentMedicationEntries.value[depId].orEmpty())

    private suspend fun cancelPersonReminders(targetUid: String, synced: List<MedicationEntry>) {
        val ids = (medications.getAllMedicationEntriesTarget(targetUid) + synced).flatMap { listOfNotNull(it.id, it.remoteId) }
        reminders.cancelRemovedPersonReminders(targetUid, ids.toSet())
    }

    private suspend fun markDocsToDelete(db: FirebaseFirestore, uid: String, dependentIds: List<String>, resend: FailedDeletionResend) =
        buildList<DocumentReference> {
            val ownMarks = db.marksRoot(uid, uid, isDependent = false)
            MARK_COLLECTIONS.forEach { coll -> ownMarks.collection(coll).serverDocs().forEach { add(resend.read(it)) } }
            (dependentIds + profileStore.dependentsToAdopt()).distinct().forEach { depId ->
                MARK_COLLECTIONS.forEach { coll ->
                    db.marksRoot(uid, depId, isDependent = true).collection(coll).serverDocs().forEach { add(resend.read(it)) }
                }
            }
        }.toMutableList()

    private suspend fun closeDeletedSession(uid: String) {
        profileStore.clearProfile()
        authManager.deleteUserAndRestore(uid, { resetListeners() }, { clearRemoteDataFlows() }) { onSignedIn(it) }
    }

    private suspend fun cancelAllReminders() {
        (medications.getUncompletedMedicationEntries() + remoteOwnMedicationEntries.value).forEach { reminders.cancelReminder(it) }
        childrenMedicationEntries.value.forEach { (uid, entries) -> cancelPersonReminders(uid, entries) }
        dependentMedicationEntries.value.forEach { (id, entries) -> cancelPersonReminders(id, entries) }
        reminders.forgetAllReminders()
    }
    override fun uploadDependentSymptomMark(pUid: String, dId: String, mark: SymptomMark) {
        if (dependentCleanup.skipDeletingDependent(dId)) return
        accountDeletionGuard.since().issueIfClear {
            diaryManager.uploadDependentSymptomMark(dbOrThrow(), pUid, dId, mark.copy(updatedAt = sendTime(mark.updatedAt)))
        }
    }
    override fun uploadCurrentProfile() { currentUid.value?.let { scope.launch { profileManager.uploadProfile(dbOrThrow(), it) } } }
    override fun getOwnerNickname(): String? = profileStore.get().nickname

    private fun listenToLinkedChildren(parentUid: String) = profileManager.listenToLinkedChildren(dbOrThrow(), parentUid,
        onChildAdded = { unlinked.onListed(it); listenToChildMarks(it) },
        onChildRequestsListen = { childRequests.listen(it) },
        onChildRequestsListenerRemove = { removeChildRequestListeners(it); forgetChild(it) },
        onSnapshot = { reattachOwnListeners(parentUid) }
    )

    private fun removeChildRequestListeners(childUid: String) = childRequests.remove(childUid)

    private fun listenToDependents(parentUid: String) = profileManager.listenToDependents(dbOrThrow(), parentUid,
        onDependentRemoved = { depId -> dependentCleanup.onDependentRemovedRemotely(parentUid, depId) },
        onDependentDeleting = { depId ->
            listenerManager.removeDependentListeners(depId); personCourses.forget(depId)
            dependentCleanup.resumeDependentDeletion(parentUid, depId)
        }
    ) { p, d -> dependentCleanup.onDependentListed(d); listenToDependentMarks(p, d) }

    private fun listenToLinkedParents(ownUid: String) = profileManager.listenToLinkedParents(dbOrThrow(), ownUid,
        onHasParents = { reattachOwnListeners(ownUid) },
        onNoParents = {
            reattachOwnListeners(ownUid)
            relationManager.withdrawOrphanedRoleChangeRequest(dbOrThrow(), ownUid)
            relationManager.withdrawOrphanedAccountDeletionRequest(dbOrThrow(), ownUid)
        }
    )

    private fun reattachOwnListeners(ownUid: String) {
        if (!listenerManager.hasMessagesListener()) listenToMessages(ownUid)
        listenToOwnRoleChangeRequest(ownUid)
        ownRecords.reattach(ownUid)
    }

    private fun listenToChildMarks(childUid: String) {
        val target = SyncTarget.Child(childUid)
        listenToCollection(target, "quickMarks", { it.toQuickMark() }) { diaryManager.setChildrenQuickMarks(childUid, it) }
        listenToCollection(target, "symptomMarks", { it.toSymptomMark() }) { diaryManager.setChildrenSymptomMarks(childUid, it) }
        listenToPersonCourses(target, childUid) { medicationManager.setChildrenMedicationEntries(childUid, it) }
        listenToCollection(target, "medicationRecords", { it.toMedicationRecord() }) { medicationManager.setChildrenMedicationRecords(childUid, it) }
        listenToCollection(target, "medicationTakenLogs", { it.toMedicationTakenLog() }) { medicationManager.setChildrenMedicationTakenLogs(childUid, it) }
        listenToCollection(target, "diaryEntries", { it.toDiaryEntryWithDetails() }) { diaryManager.setChildrenDiaryDetails(childUid, it) }
    }

    private fun listenToDependentMarks(parentUid: String, dependentId: String) {
        val target = SyncTarget.Dependent(dependentId)
        listenToCollection(target, "symptomMarks", { it.toSymptomMark() }) { diaryManager.setDependentSymptomMarks(dependentId, it) }
        listenToPersonCourses(target, dependentId) { medicationManager.setDependentMedicationEntries(dependentId, it) }
        listenToCollection(target, "medicationRecords", { it.toMedicationRecord() }) { medicationManager.setDependentMedicationRecords(dependentId, it) }
        listenToCollection(target, "medicationTakenLogs", { it.toMedicationTakenLog() }) { medicationManager.setDependentMedicationTakenLogs(dependentId, it) }
        listenToCollection(target, "quickMarks", { it.toQuickMark() }) { diaryManager.setDependentQuickMarks(dependentId, it) }
        listenToCollection(target, "diaryEntries", { it.toDiaryEntryWithDetails() }) { diaryManager.setDependentDiaryDetails(dependentId, it) }
    }

    private fun <T> listenToCollection(target: SyncTarget, collection: String, mapper: (DocumentSnapshot) -> T?, onUpdate: (List<T>) -> Unit) {
        listenerManager.listenToCollection(dbOrThrow(), currentUid.value, target, collection, mapper,
            onError = { err -> if (target is SyncTarget.Child) diaryManager.recordChildEvidenceError(target.uid, collection, err); childRetry.failed(target) },
            onUpdate = onUpdate,
            onSnapshot = { _, _ -> if (target is SyncTarget.Child) diaryManager.clearChildEvidenceError(target.uid, collection); childRetry.delivered(target) }
        )
    }

    private fun listenToOwnRoleChangeRequest(uid: String) {
        listenerManager.listenToOwnRoleChangeRequest(dbOrThrow(), uid) { doc, err ->
            if (err != null) {
                AppLog.w(TAG, "own roleChangeRequests listener failed", err) { uid }
                return@listenToOwnRoleChangeRequest
            }
            if (doc == null) return@listenToOwnRoleChangeRequest
            if (!doc.exists && doc.metadata.isFromCache) return@listenToOwnRoleChangeRequest
            relationManager.onOwnRoleChangeRequest(doc.exists)
            if (doc.exists && !profileManager.hasLinkedParents.value) relationManager.withdrawOrphanedRoleChangeRequest(dbOrThrow(), uid)
        }
    }

    private fun listenToMessages(uid: String) {
        val thisReg = arrayOfNulls<ListenerRegistration>(1)
        val reg = dbOrThrow().collection("users").document(uid).collection("messages").addSnapshotListener { snap, err ->
            if (err != null) {
                AppLog.w(TAG, "messages listener failed", err)
                listenerManager.clearMessagesListenerIf(thisReg[0])
                return@addSnapshotListener
            }
            if (snap == null) return@addSnapshotListener
            val messages = snap.documents.map { it.toSystemMessage() }
            systemNotifier.notifyNewMessages(uid, messages, complete = !snap.metadata.isFromCache)
            expiredNotificationMessageIds(messages, clock.nowMillis()).forEach { deleteMessage(it) }
            relationManager.setSystemMessages(messages)
        }
        thisReg[0] = reg
        listenerManager.setMessagesListener(reg)
    }

    private fun resetListeners() {
        unlinked.reset()
        ownRecords.reset(); personCourses.clear(); childRetry.reset(); childRequests.reset()
        profileManager.dispose()
        coParentRetry.reset()
        coParents.clear()
        listenerManager.resetAll()
    }

    fun dispose() {
        resetListeners()
        authManager.setAvailable(false)
    }

    override fun clearLastError() = authManager.setLastError(null)

    override fun dismissWriteRejected() { _writeRejected.value = false }

    override fun reportWriteRejected() { _writeRejected.value = true }

    override fun reportRowsReplaced() { rowsReplaced.tryEmit(Unit) }

    override suspend fun isInactiveLinkedChild(uid: String): Boolean? {
        if (!linkedChildrenLoaded.value && isAvailable.value) {
            withTimeoutOrNull(FIRST_CHILDREN_SNAPSHOT_WAIT_MS) { linkedChildrenLoaded.first { it } }
        }
        if (!linkedChildrenLoaded.value) return null
        return linkedChildren.value.any { it.uid == uid && it.isInactive }
    }
    private fun dbOrThrow() = authManager.db ?: error("Firestore unavailable")

    private fun sendTime(seen: Long): Long = editStampAfter(clock.nowMillis(), seen)

    private fun listenToPersonCourses(target: SyncTarget, uid: String, publish: (List<MedicationEntry>) -> Unit) =
        personCourses.listen(listenerManager, dbOrThrow(), currentUid.value, target,
            PersonCourseSource(uid, diaryManager, medicationManager, onFailed = { childRetry.failed(target) }, publish = publish))

    companion object {
        private const val TAG = "SyncService"
        internal const val FIRST_CHILDREN_SNAPSHOT_WAIT_MS = 2_000L
    }
}

internal fun upsertRoleChangeRequest(current: List<RoleChangeRequest>, childUid: String, request: RoleChangeRequest?): List<RoleChangeRequest> {
    val others = current.filter { it.uid != childUid }
    if (request == null) return others
    val idx = current.indexOfFirst { it.uid == childUid }
    return if (idx < 0) current + request else current.toMutableList().also { it[idx] = request }
}

internal fun upsertAccountDeletionRequest(current: List<AccountDeletionRequest>, childUid: String, request: AccountDeletionRequest?): List<AccountDeletionRequest> {
    if (request == null) return current.filter { it.uid != childUid }
    val idx = current.indexOfFirst { it.uid == childUid }
    return if (idx < 0) current + request else current.toMutableList().also { it[idx] = request }
}

internal val DIALOG_MESSAGE_TYPES = setOf("removal", "delete_approved", "role_denied")

internal const val NOTIFICATION_MESSAGE_RETENTION_MILLIS = 14L * 24 * 60 * 60 * 1000

internal fun expiredNotificationMessageIds(messages: List<SystemMessage>, nowMillis: Long): List<String> =
    messages.filter { msg ->
        msg.type !in DIALOG_MESSAGE_TYPES && msg.timestamp != null && nowMillis - msg.timestamp > NOTIFICATION_MESSAGE_RETENTION_MILLIS
    }.map { it.id }

private fun DocumentSnapshot.toSystemMessage() = SystemMessage(
    id,
    getString(FirestoreFields.TYPE) ?: "unknown",
    buildMap {
        getString(FirestoreFields.CHILD_UID)?.let { put(FirestoreFields.CHILD_UID, it) }
        getString(FirestoreFields.CHILD_NICKNAME)?.let { put(FirestoreFields.CHILD_NICKNAME, it) }
    },
    getTimestampMillis(FirestoreFields.TIMESTAMP)
)

private const val UPLOADED_BUFFER = 64
