package ee.nano.domain.sync

import ee.nano.domain.enum.MedicationStatus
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
import ee.nano.domain.model.uploadsStatusChange
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_CHILD
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.IClock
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
    private val listenerSettlement: ListenerSettlement,
    private val remoteDeletes: RemoteDeleteQueue,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val currentStationId: () -> Int,
    private val clock: IClock
) {

    fun toggleDependentSymptomMark(dependentId: String, dateStr: String): SymptomMark? {
        val parentUid = syncAuth.currentUid.value.takeIf { canWriteFor(dependentId) } ?: return null
        val kept = dependentsData.dependentSymptomMarks.value[dependentId].orEmpty().keptRecordOn(dateStr)
        return if (kept != null) null.also { uploadDependentSymptomMark(dependentId, kept.copy(marked = !kept.marked)) } else toggleRemoteDateItem(
            items = dependentsData.dependentSymptomMarks.value[dependentId].orEmpty(),
            dateStr = dateStr,
            itemDate = SymptomMark::date,
            itemId = SymptomMark::id,
            create = { newRemoteSymptomMark(dateStr) },
            delete = { markId -> deleteRemote(KIND_SYMPTOM, markId, dependentId) },
            insert = { mark ->
                val sent = upload(KIND_SYMPTOM, mark.id, dependentId) { diaryWrites.uploadDependentSymptomMark(parentUid, dependentId, mark) }
                if (sent) recentWrites.noteWritten(syncAuth.currentUid.value, dependentId, mark)
            }
        )?.also { removed -> recentWrites.forgetDay(syncAuth.currentUid.value, dependentId, removed.date) }
    }

    fun uploadDependentSymptomMark(dependentId: String, mark: SymptomMark): Boolean {
        val parentUid = syncAuth.currentUid.value
        val sent = upload(KIND_SYMPTOM, mark.id, dependentId, needsSignIn = true) {
            parentUid?.let { diaryWrites.uploadDependentSymptomMark(it, dependentId, mark) }
        }
        if (sent) recentWrites.noteWritten(parentUid, dependentId, mark)
        return sent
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

    suspend fun deleteSymptomMark(markId: Long, targetUid: String?, deleteRow: suspend () -> Unit): Unit =
        deleteRowAndQueue(KIND_SYMPTOM, markId, targetUid?.ifBlank { null }, deleteRow)

    suspend fun deleteQuickMark(markId: Long, targetUid: String?, deleteRow: suspend () -> Unit): Unit =
        deleteRowAndQueue(KIND_QUICK, markId, targetUid, deleteRow)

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

    suspend fun deleteDiaryEntry(entryId: Long, targetUid: String?, deleteRow: suspend () -> Unit): Unit =
        deleteRowAndQueue(KIND_DIARY, entryId, targetUid, deleteRow)

    fun deleteDiaryEntryRemote(entryId: Long, targetUid: String?) {
        deleteRemote(KIND_DIARY, entryId, targetUid)
    }

    fun uploadMedicationEntry(entry: MedicationEntry, targetUid: String?, record: MedicationRecord?, remoteOnly: Boolean = false) {
        if (record != null) remoteDeletes.forgetRemoteDelete(KIND_RECORD, record.id, person(targetUid))
        upload(KIND_COURSE, entry.remoteId ?: entry.id, targetUid) { medicationWrites.uploadMedicationEntry(it, entry, record, remoteOnly) }
    }

    suspend fun queueMedicationStatus(course: MedicationEntry, status: MedicationStatus) {
        if (!uploadsStatusChange(course, status)) return
        remoteDeletes.queueStatusChange(course.remoteId ?: course.id, status, course.updatedAt, person(course.targetUid))
    }

    suspend fun deleteMedicationEntry(entryId: Long, targetUid: String?, deleteRow: suspend () -> Unit): Unit =
        deleteRowAndQueue(KIND_COURSE, entryId, targetUid, deleteRow)

    fun deleteMedicationEntryRemote(entryId: Long, targetUid: String?) {
        deleteRemote(KIND_COURSE, entryId, targetUid)
    }

    suspend fun dropMedicationEntryDelete(entryId: Long, targetUid: String?): Unit =
        remoteDeletes.dropRemoteDelete(KIND_COURSE, entryId, person(targetUid))

    fun uploadMedicationRecord(record: MedicationRecord, targetUid: String?) {
        upload(KIND_RECORD, record.id, targetUid) { medicationWrites.uploadMedicationRecord(it, record) }
    }

    suspend fun deleteMedicationRecord(recordId: Long, targetUid: String?, deleteRow: suspend () -> Unit): Unit =
        deleteRowAndQueue(KIND_RECORD, recordId, targetUid, deleteRow)

    fun deleteMedicationRecordRemote(recordId: Long, targetUid: String?) {
        deleteRemote(KIND_RECORD, recordId, targetUid)
    }

    fun uploadMedicationTakenLog(log: MedicationTakenLog, targetUid: String?) {
        upload(KIND_TAKEN, medicationTakenFactId(log.medicationEntryId, log.date), targetUid) { medicationWrites.uploadMedicationTakenLog(it, log) }
    }

    fun uploadOwnTakenFact(log: MedicationTakenLog, targetUid: String?): Unit =
        uploadMedicationTakenLog(log.copy(takenByUid = syncAuth.currentUid.value), targetUid)

    fun uploadTakenFactOnce(log: MedicationTakenLog, targetUid: String?) {
        val fact = log.copy(takenByUid = syncAuth.currentUid.value)
        val factId = medicationTakenFactId(fact.medicationEntryId, fact.date)
        val older = olderTakenFactIds(fact, person(targetUid))
        upload(KIND_TAKEN, factId, targetUid, keptBeside = older) { medicationWrites.uploadMedicationTakenLog(it, fact, remoteOnly = true) }
    }

    private fun olderTakenFactIds(log: MedicationTakenLog, person: String?): List<Long> {
        val isDependent = person != null && dependentsData.dependents.value.any { it.id == person }
        if (takenLogsListenerKey(person, isDependent) !in listenerSettlement.settledListenerKeys.value) return emptyList()
        val shown = when {
            person == null -> ownRemoteData.remoteOwnMedicationTakenLogs.value
            isDependent -> dependentsData.dependentMedicationTakenLogs.value[person].orEmpty()
            else -> linkedChildrenData.childrenMedicationTakenLogs.value[person].orEmpty()
        }
        val factId = medicationTakenFactId(log.medicationEntryId, log.date)
        return shown.filter { it.medicationEntryId == log.medicationEntryId && it.date == log.date && it.id != factId }.map { it.id }
    }

    suspend fun deleteMedicationTakenLogs(targetUid: String?, deleteRows: suspend () -> List<Long>): Unit =
        person(targetUid).let { person -> remoteDeletes.deleteRowsAndQueue(KIND_TAKEN, person, { sendTo(person) }, deleteRows) }

    fun deleteMedicationTakenLogRemote(logId: Long, targetUid: String?) {
        deleteRemote(KIND_TAKEN, logId, targetUid)
    }

    fun deleteOwnRemoteSymptomMarkByDate(dateStr: String): SymptomMark? {
        val mark = ownRemoteData.remoteOwnSymptomMarks.value.find { it.date == dateStr && it.marked }
        return when {
            mark == null -> null
            mark.notes.isNotBlank() -> null.also { onSymptomMarkToggled("", mark.copy(marked = false), null) }
            else -> mark.also { deleteRemote(KIND_SYMPTOM, it.id, null) }
        }
    }

    fun deleteOtherOwnRemoteSymptomMarks(dateStr: String, keepId: Long?): List<SymptomMark> =
        ownRemoteData.remoteOwnSymptomMarks.value
            .filter { it.date == dateStr && it.id != keepId }
            .distinctBy { it.id }
            .onEach { deleteRemote(KIND_SYMPTOM, it.id, null) }

    fun updateChildSymptomMark(childUid: String, mark: SymptomMark): Boolean =
        upload(KIND_SYMPTOM, mark.id, childUid) { diaryWrites.uploadSymptomMark(it, mark, remoteOnly = true) }
            .also { sent -> if (sent) recentWrites.noteWritten(syncAuth.currentUid.value, childUid, mark) }

    fun toggleChildSymptomMark(childUid: String, dateStr: String): SymptomMark? {
        if (!canWriteFor(childUid)) return null
        val kept = linkedChildrenData.childrenSymptomMarks.value[childUid].orEmpty().keptRecordOn(dateStr)
        return if (kept != null) null.also { updateChildSymptomMark(childUid, kept.copy(marked = !kept.marked)) } else toggleRemoteDateItem(
            items = linkedChildrenData.childrenSymptomMarks.value[childUid].orEmpty(),
            dateStr = dateStr,
            itemDate = SymptomMark::date,
            itemId = SymptomMark::id,
            create = { newRemoteSymptomMark(dateStr) },
            delete = { markId -> deleteRemote(KIND_SYMPTOM, markId, childUid) },
            insert = { mark ->
                val sent = upload(KIND_SYMPTOM, mark.id, childUid) { diaryWrites.uploadSymptomMark(it, mark, remoteOnly = true) }
                if (sent) recentWrites.noteWritten(syncAuth.currentUid.value, childUid, mark)
            }
        )?.also { removed -> recentWrites.forgetDay(syncAuth.currentUid.value, childUid, removed.date) }
    }

    enum class MarkHome { OWN, CHILD, DEPENDENT }

    fun deleteConfirmedSymptomMark(home: MarkHome, targetUid: String?, dateStr: String, markId: Long, seenIds: Set<Long>): List<SymptomMark> {
        val person = if (home == MarkHome.OWN) null else requireNotNull(targetUid)
        val dayMarks = if (canWriteFor(person)) {
            shownSymptomMarks(home, person).filter { it.date == dateStr && (it.id == markId || it.id in seenIds) }.distinctBy { it.id }
        } else {
            emptyList()
        }
        if (dayMarks.none { it.id == markId }) return emptyList()
        val removed = dayMarks.sortedBy { it.id != markId }
        removed.forEach { deleteRemote(KIND_SYMPTOM, it.id, person) }
        person?.let { recentWrites.forgetDay(syncAuth.currentUid.value, it, dateStr) }
        return removed
    }

    private fun shownSymptomMarks(home: MarkHome, person: String?): List<SymptomMark> = when (home) {
        MarkHome.OWN -> ownRemoteData.remoteOwnSymptomMarks.value
        MarkHome.CHILD -> linkedChildrenData.childrenSymptomMarks.value[person].orEmpty()
        MarkHome.DEPENDENT -> dependentsData.dependentSymptomMarks.value[person].orEmpty()
    }

    private val recentWrites = RecentDayMarkWrites(clock::nowMillis)

    fun restoreRemoteSymptomMark(home: MarkHome, targetUid: String?, mark: SymptomMark, stampedAt: Long, alongWith: Set<Long> = emptySet()): Boolean {
        val person = if (home == MarkHome.OWN) null else requireNotNull(targetUid)
        val restored = mark.copy(updatedAt = stampedAt)
        return canWriteQuietly(person) && syncAuth.currentUid.value != null &&
            !dayMarkedMeanwhile(home, person, mark, alongWith) &&
            when (home) {
                MarkHome.OWN -> onSymptomMarkToggled("", restored, null)
                MarkHome.CHILD -> updateChildSymptomMark(requireNotNull(person), restored)
                MarkHome.DEPENDENT -> uploadDependentSymptomMark(requireNotNull(person), restored)
            }
    }

    private fun dayMarkedMeanwhile(home: MarkHome, person: String?, mark: SymptomMark, alongWith: Set<Long>): Boolean {
        val shown = shownSymptomMarks(home, person)
        val unseen = person?.let { recentWrites.unseen(syncAuth.currentUid.value, it, mark.date, shown) }
        return shown.any { it.date == mark.date && it.id != mark.id && it.id !in alongWith } ||
            (unseen != null && unseen != mark.id && unseen !in alongWith)
    }

    suspend fun dropSymptomMarkDelete(markId: Long, targetUid: String?): Unit =
        remoteDeletes.dropRemoteDelete(KIND_SYMPTOM, markId, person(targetUid))

    fun authorUid(): String? = syncAuth.currentUid.value ?: profileStore.profileFlow.value.firebaseUid

    private fun newRemoteSymptomMark(dateStr: String) = SymptomMark(
        id = newRecordId(),
        date = dateStr,
        createdAt = clock.nowMillis(),
        stationId = currentStationId(),
        authorUid = authorUid()
    )

    private fun deleteRemote(kind: String, remoteId: Long, targetUid: String?): Boolean {
        val person = person(targetUid)
        val sendTo = sendTo(person)
        remoteDeletes.queueRemoteDelete(kind, remoteId, person, sendTo)
        return sendTo != null
    }

    private suspend fun deleteRowAndQueue(kind: String, remoteId: Long, targetUid: String?, deleteRow: suspend () -> Unit) {
        val person = person(targetUid)
        remoteDeletes.deleteRowsAndQueue(kind, person, { sendTo(person) }) {
            deleteRow()
            listOf(remoteId)
        }
    }

    private fun sendTo(person: String?): String? {
        val ownUid = syncAuth.currentUid.value
        return if (ownUid != null && canWriteFor(person) && isListed(person)) person ?: ownUid else null
    }

    private fun upload(
        kind: String,
        remoteId: Long,
        targetUid: String?,
        needsSignIn: Boolean = false,
        keptBeside: List<Long> = emptyList(),
        send: (String) -> Unit
    ): Boolean {
        val ownUid = syncAuth.currentUid.value
        val uid = when {
            !canWriteFor(targetUid) -> null
            needsSignIn && ownUid == null -> null
            else -> targetUid ?: ownUid
        }
        if (keptBeside.isEmpty()) {
            remoteDeletes.forgetRemoteDelete(kind, remoteId, person(targetUid)) { uid?.let(send) }
        } else {
            remoteDeletes.forgetRemoteDeleteUnlessKept(kind, remoteId, person(targetUid), keptBeside) { uid?.let(send) }
        }
        return uid != null
    }

    private fun person(targetUid: String?): String? = targetUid?.takeUnless { it.isBlank() || it == syncAuth.currentUid.value }

    private fun isListed(person: String?): Boolean = person == null ||
        dependentsData.dependents.value.any { it.id == person } ||
        linkedChildrenData.linkedChildren.value.any { it.uid == person && !it.isInactive }

    private fun List<SymptomMark>.keptRecordOn(dateStr: String): SymptomMark? {
        val day = filter { it.date == dateStr }
        if (day.isEmpty()) return null
        return if (day.none { it.marked }) day.first() else day.firstOrNull { it.marked && it.notes.isNotBlank() }
    }

    private inline fun <Item> toggleRemoteDateItem(
        items: List<Item>,
        dateStr: String,
        itemDate: (Item) -> String,
        itemId: (Item) -> Long,
        create: () -> Item,
        delete: (Long) -> Unit,
        insert: (Item) -> Unit
    ): Item? {
        val existingItem = items.find { itemDate(it) == dateStr }
        if (existingItem != null) {
            delete(itemId(existingItem))
        } else {
            insert(create())
        }
        return existingItem
    }

    private fun canWriteFor(targetUid: String?): Boolean {
        if (profileStore.profileFlow.value.isInactive) return false
        val blocked = isBlockedChild(targetUid)
        if (blocked) diaryWrites.reportWriteRejected()
        return !blocked
    }

    private fun canWriteQuietly(targetUid: String?): Boolean =
        !profileStore.profileFlow.value.isInactive && !isBlockedChild(targetUid)

    private fun isBlockedChild(targetUid: String?): Boolean {
        if (targetUid == null || dependentsData.dependents.value.any { it.id == targetUid }) return false
        val child = linkedChildrenData.linkedChildren.value.find { it.uid == targetUid }
        return when {
            child != null -> child.isInactive
            personCache.getPersonType(targetUid) != TYPE_CHILD -> false
            else -> true
        }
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

internal fun takenLogsListenerKey(person: String?, isDependent: Boolean): String = when {
    person == null -> "self:medicationTakenLogs"
    isDependent -> "dependent:$person:medicationTakenLogs"
    else -> "child:$person:medicationTakenLogs"
}
