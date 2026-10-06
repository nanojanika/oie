package ee.nano.domain.sync

import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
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
            delete = { markId -> diaryWrites.deleteDependentSymptomMark(parentUid, dependentId, markId) },
            insert = { mark -> diaryWrites.uploadDependentSymptomMark(parentUid, dependentId, mark) }
        )
    }

    fun uploadDependentSymptomMark(dependentId: String, mark: SymptomMark) {
        if (!canWriteFor(dependentId)) return
        val parentUid = syncAuth.currentUid.value ?: return
        diaryWrites.uploadDependentSymptomMark(parentUid, dependentId, mark)
    }

    fun deleteDependentSymptomMark(dependentId: String, markId: Long) {
        if (!canWriteFor(dependentId)) return
        val parentUid = syncAuth.currentUid.value ?: return
        diaryWrites.deleteDependentSymptomMark(parentUid, dependentId, markId)
    }

    fun onSymptomMarkToggled(uid: String, insertedMark: SymptomMark?, deletedMarkId: Long?): Boolean {
        if (!canWriteFor(uid.ifBlank { null })) return false
        val currentUid = syncAuth.currentUid.value ?: return false
        val targetUid  = uid.ifBlank { currentUid }
        when {
            insertedMark != null -> diaryWrites.uploadSymptomMark(targetUid, insertedMark)
            deletedMarkId != null -> diaryWrites.deleteSymptomMarkRemote(targetUid, deletedMarkId)
            else -> return false
        }
        return true
    }

    fun uploadQuickMark(mark: QuickMark, targetUid: String?) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        diaryWrites.uploadQuickMark(uid, mark)
    }

    fun uploadQuickMarkCorrection(mark: QuickMark, targetUid: String?) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        diaryWrites.uploadQuickMark(uid, mark, isCorrection = true)
    }

    fun deleteQuickMarkRemote(markId: Long, targetUid: String?) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        diaryWrites.deleteQuickMarkRemote(uid, markId)
    }

    fun uploadDiaryEntryFull(
        entry: DiaryEntry,
        symptoms: List<DiarySymptom>,
        allergens: List<AllergenEntry>,
        symptomRecords: List<SymptomRecord>,
        targetUid: String?
    ) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        diaryWrites.uploadDiaryEntryFull(uid, entry, symptoms, allergens, symptomRecords)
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
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        diaryWrites.deleteDiaryEntryRemote(uid, entryId)
    }

    fun uploadMedicationEntry(entry: MedicationEntry, targetUid: String?, record: MedicationRecord?) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        medicationWrites.uploadMedicationEntry(uid, entry, record)
    }

    fun deleteMedicationEntryRemote(entryId: Long, targetUid: String?) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        medicationWrites.deleteMedicationEntryRemote(uid, entryId)
    }

    fun uploadMedicationRecord(record: MedicationRecord, targetUid: String?) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        medicationWrites.uploadMedicationRecord(uid, record)
    }

    fun deleteMedicationRecordRemote(recordId: Long, targetUid: String?) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        medicationWrites.deleteMedicationRecordRemote(uid, recordId)
    }

    fun uploadMedicationTakenLog(log: MedicationTakenLog, targetUid: String?) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        medicationWrites.uploadMedicationTakenLog(uid, log)
    }

    fun uploadOwnTakenFact(log: MedicationTakenLog, targetUid: String?): Unit =
        uploadMedicationTakenLog(log.copy(takenByUid = syncAuth.currentUid.value), targetUid)

    fun deleteMedicationTakenLogRemote(logId: Long, targetUid: String?) {
        if (!canWriteFor(targetUid)) return
        val uid = targetUid ?: syncAuth.currentUid.value ?: return
        medicationWrites.deleteMedicationTakenLogRemote(uid, logId)
    }

    fun deleteOwnRemoteSymptomMarkByDate(dateStr: String) {
        if (!canWriteFor(null)) return
        val mark = ownRemoteData.remoteOwnSymptomMarks.value.find { it.date == dateStr } ?: return
        val uid  = syncAuth.currentUid.value ?: return
        diaryWrites.deleteSymptomMarkRemote(uid, mark.id)
    }

    fun updateChildSymptomMark(childUid: String, mark: SymptomMark) {
        if (!canWriteFor(childUid)) return
        diaryWrites.uploadSymptomMark(childUid, mark)
    }

    fun toggleChildSymptomMark(childUid: String, dateStr: String) {
        if (!canWriteFor(childUid)) return
        toggleRemoteDateItem(
            items = linkedChildrenData.childrenSymptomMarks.value[childUid].orEmpty(),
            dateStr = dateStr,
            itemDate = SymptomMark::date,
            itemId = SymptomMark::id,
            create = { newRemoteSymptomMark(dateStr) },
            delete = { markId -> diaryWrites.deleteSymptomMarkRemote(childUid, markId) },
            insert = { mark -> diaryWrites.uploadSymptomMark(childUid, mark) }
        )
    }

    private fun newRemoteSymptomMark(dateStr: String) = SymptomMark(
        id = System.currentTimeMillis(),
        date = dateStr,
        createdAt = System.currentTimeMillis(),
        stationId = currentStationId()
    )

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
}
