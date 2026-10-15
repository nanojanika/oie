package ee.nano.domain.usecase

import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SyncState
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

private const val TAG = "PersonRecordsReader"

class PersonRecordsReader(
    private val diaryEntries: IDiaryEntryRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val pendingCleanups: IPendingCleanupRepository,
    private val ownRemoteData: OwnRemoteData,
    private val dependentsData: DependentsData,
) {

    internal suspend fun self(startDate: String, endDate: String, catalog: List<SymptomRecord>): PersonRecords =
        localWithMirror(null, ownMirror(), startDate, endDate, catalog)

    internal suspend fun dependent(id: String, startDate: String, endDate: String, catalog: List<SymptomRecord>): PersonRecords =
        localWithMirror(id, dependentMirror(id), startDate, endDate, catalog)

    fun mirrorContentNow(dependentId: String?): List<Any> =
        mirrorContent(if (dependentId == null) ownMirror() else dependentMirror(dependentId))

    fun mirrorContentChanges(dependentId: String?): Flow<List<Any>> = if (dependentId == null) {
        combine(
            ownRemoteData.remoteOwnDiaryDetails, ownRemoteData.remoteOwnSymptomMarks, ownRemoteData.remoteOwnMedicationTakenLogs,
            ownRemoteData.remoteOwnMedicationEntries, ownRemoteData.remoteOwnMedicationRecords
        ) { _, _, _, _, _ -> mirrorContentNow(null) }
    } else {
        combine(
            dependentsData.dependentDiaryDetails, dependentsData.dependentSymptomMarks, dependentsData.dependentMedicationTakenLogs,
            dependentsData.dependentMedicationEntries, dependentsData.dependentMedicationRecords
        ) { _, _, _, _, _ -> mirrorContentNow(dependentId) }
    }.distinctUntilChanged()

    fun dependentGone(id: String): Flow<Boolean> =
        combine(dependentsData.dependentsSettled, dependentsData.dependents) { settled, listed -> settled && listed.none { it.id == id } }
            .distinctUntilChanged()

    private suspend fun localWithMirror(
        targetUid: String?,
        mirror: PersonRecords,
        startDate: String,
        endDate: String,
        catalog: List<SymptomRecord>
    ): PersonRecords {
        val courses = if (targetUid == null) medications.getAllMedicationEntriesOwn() else medications.getAllMedicationEntriesTarget(targetUid)
        val local = PersonRecords(
            symptomMarks = dayMarks.getSymptomMarksInRange(startDate, endDate, targetUid),
            diaryDetails = localDiaryDetails(startDate, endDate, targetUid, catalog),
            quickMarks = dayMarks.getQuickMarksInRange(startDate, endDate, targetUid),
            medication = MedicationLayer(courses, medications.getAllMedicationsOnce(targetUid)),
            takenLogs = medications.getMedicationTakenLogsInRange(startDate, endDate, targetUid)
        )
        return local.mergedWith(mirror.copy(diaryDetails = withoutPendingCleanups(mirror.diaryDetails, targetUid)))
    }

    private fun ownMirror() = PersonRecords(
        symptomMarks = ownRemoteData.remoteOwnSymptomMarks.value,
        diaryDetails = ownRemoteData.remoteOwnDiaryDetails.value,
        quickMarks = ownRemoteData.remoteOwnQuickMarks.value,
        medication = MedicationLayer(ownRemoteData.remoteOwnMedicationEntries.value, ownRemoteData.remoteOwnMedicationRecords.value),
        takenLogs = ownRemoteData.remoteOwnMedicationTakenLogs.value
    )

    private fun dependentMirror(id: String) = PersonRecords(
        symptomMarks = dependentsData.dependentSymptomMarks.value[id].orEmpty(),
        diaryDetails = dependentsData.dependentDiaryDetails.value[id].orEmpty(),
        quickMarks = dependentsData.dependentQuickMarks.value[id].orEmpty(),
        medication = MedicationLayer(
            dependentsData.dependentMedicationEntries.value[id].orEmpty(),
            dependentsData.dependentMedicationRecords.value[id].orEmpty()
        ),
        takenLogs = dependentsData.dependentMedicationTakenLogs.value[id].orEmpty()
    )

    private suspend fun localDiaryDetails(
        startDate: String,
        endDate: String,
        targetUid: String?,
        catalog: List<SymptomRecord>
    ): List<DiaryEntryWithDetails> {
        val symptoms = diaryEntries.getDiarySymptomsInRange(startDate, endDate, targetUid).groupBy { it.diaryEntryId }
        val allergens = diaryEntries.getAllergensInRange(startDate, endDate, targetUid).groupBy { it.diaryEntryId }
        val entries = diaryEntries.getEntriesInRange(startDate, endDate, targetUid)
        val recordsById = catalog.associateBy { it.id }
        return entries.map { entry ->
            val entrySymptoms = symptoms[entry.id].orEmpty()
            val records = entrySymptoms.mapNotNull { recordsById[it.symptomId] }.distinctBy { it.id }
            DiaryEntryWithDetails(entry, entrySymptoms, allergens[entry.id].orEmpty(), records)
        }
    }

    private suspend fun withoutPendingCleanups(mirror: List<DiaryEntryWithDetails>, targetUid: String?): List<DiaryEntryWithDetails> {
        if (mirror.isEmpty()) return mirror
        val pendingIds = try {
            pendingCleanups.getPendingRemoteCleanups()
                .filter { it.kind == PendingRemoteCleanup.KIND_DIARY_ENTRY && it.targetUid == targetUid }
                .flatMap { listOf(it.loserId, it.survivorId) }
                .toSet()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "pending remote cleanups unreadable", e)
            emptySet()
        }
        return if (pendingIds.isEmpty()) mirror else mirror.filterNot { it.entry.id in pendingIds }
    }
}

private fun mirrorContent(mirror: PersonRecords): List<Any> = listOf(
    mirror.diaryDetails.map { it.copy(entry = it.entry.copy(createdAt = 0L, updatedAt = 0L, syncState = SyncState.SYNCED)) },
    mirror.symptomMarks.map(SymptomMark::unstamped),
    mirror.takenLogs.map(MedicationTakenLog::unstamped),
    mirror.medication.entries.map(MedicationEntry::unstamped),
    mirror.medication.records.map(MedicationRecord::unstamped)
)

private fun SymptomMark.unstamped() = copy(createdAt = 0L, updatedAt = 0L, syncState = SyncState.SYNCED)
private fun MedicationTakenLog.unstamped() = copy(takenAt = 0L, updatedAt = 0L, syncState = SyncState.SYNCED)
private fun MedicationEntry.unstamped() = copy(createdAt = 0L, updatedAt = 0L, syncState = SyncState.SYNCED)
private fun MedicationRecord.unstamped() = copy(createdAt = 0L, updatedAt = 0L, syncState = SyncState.SYNCED)
