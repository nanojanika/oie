package ee.nano.domain.sync

import ee.nano.domain.model.newRecordId
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_CHILD
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class RemoteWriteRouter(
    private val syncAuth: SyncAuthState,
    private val diaryWrites: DiaryRemoteWrites,
    private val medicationWrites: MedicationRemoteWrites,
    private val profileStore: IUserProfileRepository,
    private val personCache: IPersonCacheRepository,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val remoteDeletes: RemoteDeleteQueue,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val currentStationId: () -> Int
) {

    fun toggleDependentSymptomMark(dependentId: String, dateStr: String) {
        if (!canWriteFor(dependentId)) return
        val parentUid = syncAuth.currentUid.value ?: return
        toggleRemoteDateItem(
            items = dependentsData.dependentSymptomMarks.value[dependentId].orEmpty(),
            dateStr = dateStr,
            itemDate = SymptomMark::date,
            itemId = SymptomMark::id,
            create = { newRemoteSymptomMark(dateStr) },
            delete = { markId -> deleteRemote(KIND_SYMPTOM, markId, dependentId) },
            insert = { mark -> upload(KIND_SYMPTOM, mark.id, dependentId) { diaryWrites.uploadDependentSymptomMark(parentUid, dependentId, mark) } }
        )
    }

    fun uploadDependentSymptomMark(dependentId: String, mark: SymptomMark): Boolean {
        val parentUid = syncAuth.currentUid.value
        return upload(KIND_SYMPTOM, mark.id, dependentId, needsSignIn = true) { parentUid?.let { diaryWrites.uploadDependentSymptomMark(it, dependentId, mark) } }
    }

    fun deleteDependentSymptomMark(dependentId: String, markId: Long) {
        deleteRemote(KIND_SYMPTOM, markId, dependentId)
    }

    fun onSymptomMarkToggled(uid: String, insertedMark: SymptomMark?, deletedMarkId: Long?): Boolean {
        val target = uid.ifBlank { null }
        if (insertedMark == null) return deletedMarkId != null && deleteRemote(KIND_SYMPTOM, deletedMarkId, target)
        return upload(KIND_SYMPTOM, insertedMark.id, target, needsSignIn = true) { diaryWrites.uploadSymptomMark(it, insertedMark) }
    }

    fun uploadQuickMark(mark: QuickMark, targetUid: String?) {
        upload(KIND_QUICK, mark.id, targetUid) { diaryWrites.uploadQuickMark(it, mark) }
    }

    fun uploadQuickMarkCorrection(mark: QuickMark, targetUid: String?) {
        upload(KIND_QUICK, mark.id, targetUid) { diaryWrites.uploadQuickMark(it, mark, isCorrection = true) }
    }

    fun deleteQuickMarkRemote(markId: Long, targetUid: String?) {
        deleteRemote(KIND_QUICK, markId, targetUid)
    }

    fun uploadDiaryEntryFull(
        entry: DiaryEntry,
        symptoms: List<DiarySymptom>,
        allergens: List<AllergenEntry>,
        symptomRecords: List<SymptomRecord>,
        targetUid: String?
    ) {
        upload(KIND_DIARY, entry.id, targetUid) { diaryWrites.uploadDiaryEntryFull(it, entry, symptoms, allergens, symptomRecords) }
    }

    suspend fun uploadSavedDiaryEntry(
        entry: DiaryEntry,
        symptoms: List<DiarySymptom>,
        allergens: List<AllergenEntry>,
        targetUid: String?
    ) {
        val symptomIds = symptoms.map { it.symptomId }.toSet()
        val symptomRecords = if (symptomIds.isEmpty()) emptyList() else {
            withContext(NonCancellable) { symptomCatalog.getAllSymptomsOnce() }.filter { it.id in symptomIds }
        }
        uploadDiaryEntryFull(entry, symptoms, allergens, symptomRecords, targetUid)
    }

    fun deleteDiaryEntryRemote(entryId: Long, targetUid: String?) {
        deleteRemote(KIND_DIARY, entryId, targetUid)
    }

    fun uploadMedicationEntry(entry: MedicationEntry, targetUid: String?, record: MedicationRecord?) {
        if (record != null) remoteDeletes.forgetRemoteDelete(KIND_RECORD, record.id, person(targetUid))
        upload(KIND_COURSE, entry.remoteId ?: entry.id, targetUid) { medicationWrites.uploadMedicationEntry(it, entry, record) }
    }

    fun deleteMedicationEntryRemote(entryId: Long, targetUid: String?) {
        deleteRemote(KIND_COURSE, entryId, targetUid)
    }

    fun uploadMedicationRecord(record: MedicationRecord, targetUid: String?) {
        upload(KIND_RECORD, record.id, targetUid) { medicationWrites.uploadMedicationRecord(it, record) }
    }

    fun deleteMedicationRecordRemote(recordId: Long, targetUid: String?) {
        deleteRemote(KIND_RECORD, recordId, targetUid)
    }

    fun uploadMedicationTakenLog(log: MedicationTakenLog, targetUid: String?) {
        upload(KIND_TAKEN, medicationTakenFactId(log.medicationEntryId, log.date), targetUid) { medicationWrites.uploadMedicationTakenLog(it, log) }
    }

    fun uploadOwnTakenFact(log: MedicationTakenLog, targetUid: String?): Unit =
        uploadMedicationTakenLog(log.copy(takenByUid = syncAuth.currentUid.value), targetUid)

    fun deleteMedicationTakenLogRemote(logId: Long, targetUid: String?) {
        deleteRemote(KIND_TAKEN, logId, targetUid)
    }

    fun deleteOwnRemoteSymptomMarkByDate(dateStr: String) {
        val mark = ownRemoteData.remoteOwnSymptomMarks.value.find { it.date == dateStr } ?: return
        deleteRemote(KIND_SYMPTOM, mark.id, null)
    }

    fun updateChildSymptomMark(childUid: String, mark: SymptomMark): Boolean =
        upload(KIND_SYMPTOM, mark.id, childUid) { diaryWrites.uploadSymptomMark(it, mark) }

    fun toggleChildSymptomMark(childUid: String, dateStr: String) {
        if (!canWriteFor(childUid)) return
        toggleRemoteDateItem(
            items = linkedChildrenData.childrenSymptomMarks.value[childUid].orEmpty(),
            dateStr = dateStr,
            itemDate = SymptomMark::date,
            itemId = SymptomMark::id,
            create = { newRemoteSymptomMark(dateStr) },
            delete = { markId -> deleteRemote(KIND_SYMPTOM, markId, childUid) },
            insert = { mark -> upload(KIND_SYMPTOM, mark.id, childUid) { diaryWrites.uploadSymptomMark(it, mark) } }
        )
    }

    private fun newRemoteSymptomMark(dateStr: String) = SymptomMark(
        id = newRecordId(),
        date = dateStr,
        createdAt = System.currentTimeMillis(),
        stationId = currentStationId()
    )

    private fun deleteRemote(kind: String, remoteId: Long, targetUid: String?): Boolean {
        val person = person(targetUid)
        val ownUid = syncAuth.currentUid.value
        val sendTo = if (ownUid != null && canWriteFor(person) && isListed(person)) person ?: ownUid else null
        remoteDeletes.queueRemoteDelete(kind, remoteId, person, sendTo)
        return sendTo != null
    }

    private fun upload(kind: String, remoteId: Long, targetUid: String?, needsSignIn: Boolean = false, send: (String) -> Unit): Boolean {
        val ownUid = syncAuth.currentUid.value
        val uid = when {
            !canWriteFor(targetUid) -> null
            needsSignIn && ownUid == null -> null
            else -> targetUid ?: ownUid
        }
        remoteDeletes.forgetRemoteDelete(kind, remoteId, person(targetUid)) { uid?.let(send) }
        return uid != null
    }

    private fun person(targetUid: String?): String? = targetUid?.takeUnless { it.isBlank() || it == syncAuth.currentUid.value }

    private fun isListed(person: String?): Boolean = person == null ||
        dependentsData.dependents.value.any { it.id == person } ||
        linkedChildrenData.linkedChildren.value.any { it.uid == person && !it.isInactive }

    private inline fun <Item> toggleRemoteDateItem(
        items: List<Item>,
        dateStr: String,
        itemDate: (Item) -> String,
        itemId: (Item) -> Long,
        create: () -> Item,
        delete: (Long) -> Unit,
        insert: (Item) -> Unit
    ) {
        val existingItem = items.find { itemDate(it) == dateStr }
        if (existingItem != null) {
            delete(itemId(existingItem))
        } else {
            insert(create())
        }
    }

    private fun canWriteFor(targetUid: String?): Boolean {
        if (profileStore.profileFlow.value.isInactive) return false
        if (targetUid == null || dependentsData.dependents.value.any { it.id == targetUid }) return true
        val child = linkedChildrenData.linkedChildren.value.find { it.uid == targetUid }
        val blocked = when {
            child != null -> child.isInactive
            personCache.getPersonType(targetUid) != TYPE_CHILD -> false
            else -> true
        }
        if (blocked) diaryWrites.reportWriteRejected()
        return !blocked
    }

    private companion object {
        const val KIND_QUICK = PendingRemoteCleanup.KIND_DELETE_QUICK_MARK
        const val KIND_SYMPTOM = PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK
        const val KIND_DIARY = PendingRemoteCleanup.KIND_DELETE_DIARY_ENTRY
        const val KIND_COURSE = PendingRemoteCleanup.KIND_DELETE_MEDICATION_ENTRY
        const val KIND_RECORD = PendingRemoteCleanup.KIND_DELETE_MEDICATION_RECORD
        const val KIND_TAKEN = PendingRemoteCleanup.KIND_DELETE_MEDICATION_TAKEN_LOG
    }
}
