package ee.nano.sync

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
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.SyncAuthState

internal class RemoteWriteRouter(
    private val syncAuth: SyncAuthState,
    private val diaryWrites: DiaryRemoteWrites,
    private val medicationWrites: MedicationRemoteWrites,
    private val profileStore: IUserProfileRepository,
    private val personCache: IPersonCacheRepository,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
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

    fun onSymptomMarkToggled(uid: String, insertedMark: SymptomMark?, deletedMarkId: Long?) {
        if (!canWriteFor(uid.ifBlank { null })) return
        val currentUid = syncAuth.currentUid.value ?: return
        val targetUid  = uid.ifBlank { currentUid }
        if (insertedMark != null) {
            diaryWrites.uploadSymptomMark(targetUid, insertedMark)
        } else if (deletedMarkId != null) {
            diaryWrites.deleteSymptomMarkRemote(targetUid, deletedMarkId)
        }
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

    fun deleteSymptomMarkRemoteUngated(uid: String, markId: Long) = diaryWrites.deleteSymptomMarkRemote(uid, markId)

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
