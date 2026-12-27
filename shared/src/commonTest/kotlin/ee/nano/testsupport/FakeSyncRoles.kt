package ee.nano.testsupport

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SystemMessage
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.GeneratedPairingCode
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RelationCommands
import ee.nano.domain.sync.RelationsState
import ee.nano.domain.sync.RemoteStamps
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.sync.SyncedCollection
import ee.nano.sync.SyncService
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal class FakeSyncRoles :
    SyncAuthState, OwnRemoteData, LinkedChildrenData, DependentsData, LinkedParentsData, ListenerSettlement,
    RelationsState, RelationCommands, DiaryRemoteWrites, MedicationRemoteWrites, AccountCommands, RemoteStamps {

    data class Call(val name: String, val args: List<Any?> = emptyList())

    val calls = mutableListOf<Call>()

    fun callNames(): List<String> = calls.map { it.name }

    var awaitFailure: Exception? = null
    var pairingCode: String? = null
    var pairingCodeAgeMs: Long = 0L
    var childLinkPreview: ChildLinkPreview? = null
    var linkedChildResult: LinkedChild? = null
    var fetchedSymptomMarks: Map<String, List<SymptomMark>> = emptyMap()
    var fetchFailure: Exception? = null
    var deleteAccountResult: Boolean = true
    var deleteDependentResult: Boolean = true
    var deleteAccountAnswer: suspend () -> Boolean = { deleteAccountResult }
    var deleteDependentAnswer: suspend (parentUid: String, depId: String) -> Boolean = { _, _ -> deleteDependentResult }
    var ownerNicknameValue: String? = null

    override val isAvailable = MutableStateFlow(false)
    override val currentUid = MutableStateFlow<String?>(null)
    override val lastError = MutableStateFlow<String?>(null)

    override suspend fun awaitCurrentUid(timeoutMillis: Long): String? {
        calls += Call("awaitCurrentUid", listOf(timeoutMillis))
        return currentUid.value
    }

    override fun clearLastError() {
        calls += Call("clearLastError")
        lastError.value = null
    }

    override val remoteOwnSymptomMarks = MutableStateFlow<List<SymptomMark>>(emptyList())
    override val remoteOwnMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    override val remoteOwnMedicationRecords = MutableStateFlow<List<MedicationRecord>>(emptyList())
    override val remoteOwnMedicationTakenLogs = MutableStateFlow<List<MedicationTakenLog>>(emptyList())
    override val remoteOwnQuickMarks = MutableStateFlow<List<QuickMark>>(emptyList())
    override val remoteOwnDiaryEntries = MutableStateFlow<List<DiaryEntry>>(emptyList())
    override val remoteOwnDiaryDetails = MutableStateFlow<List<DiaryEntryWithDetails>>(emptyList())
    override val savedRowsChanged = MutableSharedFlow<Unit>()

    override val linkedChildren = MutableStateFlow<List<LinkedChild>>(emptyList())
    override val linkedChildrenLoaded = MutableStateFlow(false)
    override val childrenLinkedParents = MutableStateFlow<Map<String, List<LinkedParent>>>(emptyMap())
    override val childrenQuickMarks = MutableStateFlow<Map<String, List<QuickMark>>>(emptyMap())
    override val childrenDiaryEntries = MutableStateFlow<Map<String, List<DiaryEntry>>>(emptyMap())
    override val childrenDiaryDetails = MutableStateFlow<Map<String, List<DiaryEntryWithDetails>>>(emptyMap())
    override val childrenSymptomMarks = MutableStateFlow<Map<String, List<SymptomMark>>>(emptyMap())
    override val childrenMedicationEntries = MutableStateFlow<Map<String, List<MedicationEntry>>>(emptyMap())
    override val childrenMedicationRecords = MutableStateFlow<Map<String, List<MedicationRecord>>>(emptyMap())
    override val childrenMedicationTakenLogs = MutableStateFlow<Map<String, List<MedicationTakenLog>>>(emptyMap())
    override val childrenEvidenceErrors = MutableStateFlow<Map<String, Map<String, String>>>(emptyMap())

    override suspend fun isInactiveLinkedChild(uid: String): Boolean? {
        calls += Call("isInactiveLinkedChild", listOf(uid))
        if (!linkedChildrenLoaded.value && isAvailable.value) {
            withTimeoutOrNull(SyncService.FIRST_CHILDREN_SNAPSHOT_WAIT_MS) { linkedChildrenLoaded.first { it } }
        }
        if (!linkedChildrenLoaded.value) return null
        return linkedChildren.value.any { it.uid == uid && it.isInactive }
    }

    override val dependents = MutableStateFlow<List<DependentPerson>>(emptyList())
    override val dependentsSettled = MutableStateFlow(false)
    override val dependentSymptomMarks = MutableStateFlow<Map<String, List<SymptomMark>>>(emptyMap())
    override val dependentQuickMarks = MutableStateFlow<Map<String, List<QuickMark>>>(emptyMap())
    override val dependentDiaryDetails = MutableStateFlow<Map<String, List<DiaryEntryWithDetails>>>(emptyMap())
    override val dependentMedicationEntries = MutableStateFlow<Map<String, List<MedicationEntry>>>(emptyMap())
    override val dependentMedicationRecords = MutableStateFlow<Map<String, List<MedicationRecord>>>(emptyMap())
    override val dependentMedicationTakenLogs = MutableStateFlow<Map<String, List<MedicationTakenLog>>>(emptyMap())

    override val hasLinkedParents = MutableStateFlow(false)
    override val linkedParentsLoaded = MutableStateFlow(false)
    override val linkedParentsList = MutableStateFlow<List<LinkedParent>>(emptyList())
    override val linkedParentsSettled = MutableStateFlow(false)
    override val settledListenerKeys = MutableStateFlow<Set<String>>(emptySet())
    override val failedListenerKeys = MutableStateFlow<Set<String>>(emptySet())
    override val ownRecordsListened = MutableStateFlow<Boolean?>(true)

    fun settleFailedListener(key: String) {
        settledListenerKeys.value = settledListenerKeys.value + key
        failedListenerKeys.value = failedListenerKeys.value + key
    }

    override val roleChangeRequests = MutableStateFlow<List<RoleChangeRequest>>(emptyList())
    override val accountDeletionRequests = MutableStateFlow<List<AccountDeletionRequest>>(emptyList())
    override val systemMessages = MutableStateFlow<List<SystemMessage>>(emptyList())
    override val roleChangePending = MutableStateFlow(false)

    override suspend fun generatePairingCode(): GeneratedPairingCode? =
        pairingCode?.let { GeneratedPairingCode(it, pairingCodeAgeMs) }.also { calls += Call("generatePairingCode") }
    override fun withdrawPairingCode(code: String) { calls += Call("withdrawPairingCode", listOf(code)) }
    override fun listenToPairingCodeDeletion(code: String, onDeleted: () -> Unit) { calls += Call("listenToPairingCodeDeletion", listOf(code)) }
    override suspend fun previewChildByCode(code: String): ChildLinkPreview? = childLinkPreview.also { calls += Call("previewChildByCode", listOf(code)) }
    override suspend fun linkChildByCode(code: String, allowExistingUpdate: Boolean): LinkedChild? =
        linkedChildResult.also { calls += Call("linkChildByCode", listOf(code, allowExistingUpdate)) }
    override fun unlinkChild(childUid: String) { calls += Call("unlinkChild", listOf(childUid)) }
    override fun requestRoleChange() { calls += Call("requestRoleChange") }
    override fun approveRoleChange(childUid: String) { calls += Call("approveRoleChange", listOf(childUid)) }
    override fun denyRoleChange(childUid: String) { calls += Call("denyRoleChange", listOf(childUid)) }
    override fun requestAccountDeletion() { calls += Call("requestAccountDeletion") }
    override fun approveAccountDeletion(childUid: String) { calls += Call("approveAccountDeletion", listOf(childUid)) }
    override fun denyAccountDeletion(childUid: String) { calls += Call("denyAccountDeletion", listOf(childUid)) }
    override fun deleteMessage(messageId: String) { calls += Call("deleteMessage", listOf(messageId)) }

    override val writeRejected = MutableStateFlow(false)
    override fun reportWriteRejected() { calls += Call("reportWriteRejected"); writeRejected.value = true }
    override fun dismissWriteRejected() { calls += Call("dismissWriteRejected"); writeRejected.value = false }

    override val uploaded = MutableSharedFlow<SentRecord>(extraBufferCapacity = 16)
    override val superseded = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    var rowsReplacedReports = 0
    override fun reportRowsReplaced() { rowsReplacedReports++ }

    var duringAwait: suspend (Call) -> Unit = {}

    private suspend fun awaited(name: String, args: List<Any?>) {
        val call = Call(name, args)
        calls += call
        duringAwait(call)
        awaitFailure?.let { throw it }
    }

    override fun uploadQuickMark(uid: String, mark: QuickMark, isCorrection: Boolean) { calls += Call("uploadQuickMark", listOf(uid, mark, isCorrection)) }
    override suspend fun uploadQuickMarkAwait(uid: String, mark: QuickMark) = awaited("uploadQuickMarkAwait", listOf(uid, mark))
    override suspend fun deleteQuickMarkRemoteAwait(uid: String, markId: Long) = awaited("deleteQuickMarkRemoteAwait", listOf(uid, markId))
    override fun uploadSymptomMark(uid: String, mark: SymptomMark, remoteOnly: Boolean) { calls += Call("uploadSymptomMark", listOf(uid, mark)) }
    var serverStamps: Map<Triple<String, SyncedCollection, Long>, Long> = emptyMap()
    var serverStampFailure: Exception? = null

    override suspend fun serverUpdatedAt(uid: String, collection: SyncedCollection, id: Long): Long? {
        calls += Call("serverUpdatedAt", listOf(uid, collection, id))
        serverStampFailure?.let { throw it }
        return serverStamps[Triple(uid, collection, id)]
    }

    var serverCopies: Map<Triple<String, SyncedCollection, Long>, ServerCopy> = emptyMap()

    override suspend fun serverCopy(uid: String, collection: SyncedCollection, id: Long): ServerCopy? {
        calls += Call("serverCopy", listOf(uid, collection, id))
        serverStampFailure?.let { throw it }
        val key = Triple(uid, collection, id)
        return serverCopies[key] ?: serverStamps[key]?.let { ServerCopy.Unreadable(it) }
    }

    override suspend fun fetchSymptomMarks(uid: String): List<SymptomMark> {
        calls += Call("fetchSymptomMarks", listOf(uid))
        fetchFailure?.let { throw it }
        return fetchedSymptomMarks[uid].orEmpty()
    }
    override fun uploadDiaryEntry(uid: String, entry: DiaryEntry) { calls += Call("uploadDiaryEntry", listOf(uid, entry)) }
    override fun uploadDiaryEntryFull(uid: String, entry: DiaryEntry, s: List<DiarySymptom>, a: List<AllergenEntry>, sr: List<SymptomRecord>) {
        calls += Call("uploadDiaryEntryFull", listOf(uid, entry, s, a, sr))
    }
    override suspend fun uploadDiaryEntryFullAwait(uid: String, entry: DiaryEntry, s: List<DiarySymptom>, a: List<AllergenEntry>, sr: List<SymptomRecord>) =
        awaited("uploadDiaryEntryFullAwait", listOf(uid, entry, s, a, sr))
    override suspend fun deleteDiaryEntryRemoteAwait(uid: String, entryId: Long) = awaited("deleteDiaryEntryRemoteAwait", listOf(uid, entryId))
    override suspend fun uploadSymptomMarkAwait(uid: String, mark: SymptomMark) = awaited("uploadSymptomMarkAwait", listOf(uid, mark))
    override suspend fun deleteSymptomMarkRemoteAwait(uid: String, markId: Long) = awaited("deleteSymptomMarkRemoteAwait", listOf(uid, markId))
    override fun uploadDependentSymptomMark(pUid: String, dId: String, mark: SymptomMark) { calls += Call("uploadDependentSymptomMark", listOf(pUid, dId, mark)) }

    override fun uploadMedicationRecord(uid: String, record: MedicationRecord) { calls += Call("uploadMedicationRecord", listOf(uid, record)) }
    override suspend fun uploadMedicationRecordAwait(uid: String, record: MedicationRecord) = awaited("uploadMedicationRecordAwait", listOf(uid, record))
    override suspend fun deleteMedicationRecordRemoteAwait(uid: String, recordId: Long) = awaited("deleteMedicationRecordRemoteAwait", listOf(uid, recordId))
    override fun uploadMedicationEntry(uid: String, entry: MedicationEntry, record: MedicationRecord?, remoteOnly: Boolean) { calls += Call("uploadMedicationEntry", listOf(uid, entry, record)) }
    override suspend fun uploadMedicationStatusAwait(uid: String, courseId: Long, status: MedicationStatus, derivedFrom: Long) =
        awaited("uploadMedicationStatusAwait", listOf(uid, courseId, status, derivedFrom))
    override suspend fun uploadMedicationEntryAwait(uid: String, entry: MedicationEntry, record: MedicationRecord?) =
        awaited("uploadMedicationEntryAwait", listOf(uid, entry, record))
    override suspend fun deleteMedicationEntryRemoteAwait(uid: String, entryId: Long) = awaited("deleteMedicationEntryRemoteAwait", listOf(uid, entryId))
    override fun uploadMedicationTakenLog(uid: String, log: MedicationTakenLog, remoteOnly: Boolean) { calls += Call("uploadMedicationTakenLog", listOf(uid, log)) }
    override suspend fun uploadMedicationTakenLogAwait(uid: String, log: MedicationTakenLog) = awaited("uploadMedicationTakenLogAwait", listOf(uid, log))
    override suspend fun deleteMedicationTakenLogRemoteAwait(uid: String, logId: Long) = awaited("deleteMedicationTakenLogRemoteAwait", listOf(uid, logId))

    override val accountDeletionRunning = MutableStateFlow(false)
    override suspend fun deleteAccount(): Boolean {
        if (accountDeletionRunning.value) return false
        calls += Call("deleteAccount")
        accountDeletionRunning.value = true
        try {
            return deleteAccountAnswer()
        } finally {
            accountDeletionRunning.value = false
        }
    }
    override fun createDependent(parentUid: String, nickname: String, avatar: String) { calls += Call("createDependent", listOf(parentUid, nickname, avatar)) }
    override fun updateDependent(parentUid: String, depId: String, nickname: String, avatar: String) {
        calls += Call("updateDependent", listOf(parentUid, depId, nickname, avatar))
    }
    override suspend fun deleteDependent(parentUid: String, depId: String): Boolean {
        calls += Call("deleteDependent", listOf(parentUid, depId))
        return deleteDependentAnswer(parentUid, depId)
    }
    override fun uploadCurrentProfile() { calls += Call("uploadCurrentProfile") }
    override fun getOwnerNickname(): String? = ownerNicknameValue
    override fun rescheduleSyncedReminders() { calls += Call("rescheduleSyncedReminders") }
    override fun reloadOwnData() { calls += Call("reloadOwnData") }
    override fun retryGivenUpListeners() { calls += Call("retryGivenUpListeners") }
}
