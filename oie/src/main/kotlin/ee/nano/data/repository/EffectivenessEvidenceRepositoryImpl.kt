package ee.nano.data.repository

import ee.nano.domain.model.*
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.model.Result
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import ee.nano.util.AppLog

class EffectivenessEvidenceRepositoryImpl(
    private val diaryEntries:         IDiaryEntryRepository,
    private val dayMarks:             IDayMarkRepository,
    private val symptomCatalog:       ISymptomCatalogRepository,
    private val medicationRepository: IMedicationRepository,
    private val syncAuth:             SyncAuthState,
    private val linkedChildrenData:   LinkedChildrenData
) : IEffectivenessEvidenceRepository {

    override fun observeEvidenceChanges(target: PersonTarget): Flow<Unit> = when (target) {
        is PersonTarget.LinkedChild -> merge(
            syncAuth.isAvailable.drop(1).map { Unit },
            syncAuth.currentUid.drop(1).map { Unit },
            linkedChildrenData.childrenDiaryDetails.map { it[target.uid] }.distinctUntilChanged().drop(1).map { Unit },
            linkedChildrenData.childrenSymptomMarks.map { it[target.uid] }.distinctUntilChanged().drop(1).map { Unit },
            linkedChildrenData.childrenMedicationTakenLogs.map { it[target.uid] }.distinctUntilChanged().drop(1).map { Unit },
            linkedChildrenData.childrenMedicationEntries.map { it[target.uid] }.distinctUntilChanged().drop(1).map { Unit },
            linkedChildrenData.childrenMedicationRecords.map { it[target.uid] }.distinctUntilChanged().drop(1).map { Unit },
            linkedChildrenData.childrenEvidenceErrors.map { it[target.uid] }.distinctUntilChanged().drop(1).map { Unit }
        )
        else -> emptyFlow()
    }

    override suspend fun getEvidenceInRange(
        startDate: String,
        endDate:   String,
        target:    PersonTarget
    ): Result<EffectivenessEvidence> {
        return try {
            when (target) {
                is PersonTarget.Self -> {
                    fetchLocalEvidence(startDate, endDate, null)
                }
                is PersonTarget.ManagedDependent -> {
                    fetchLocalEvidence(startDate, endDate, target.id)
                }
                is PersonTarget.LinkedChild -> {
                    fetchRemoteEvidence(startDate, endDate, target.uid)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error("Failed to fetch evidence: ${e.message}", e)
        }
    }

    private suspend fun fetchLocalEvidence(
        start: String,
        end:   String,
        uid:   String?
    ): Result<EffectivenessEvidence> {
        val entries = diaryEntries.getEntriesInRange(start, end, uid)
        val marks = dayMarks.getSymptomMarksInRange(start, end, uid)
        val logs = medicationRepository.getMedicationTakenLogsInRange(start, end, uid)
        
        val diarySymptoms = diaryEntries.getDiarySymptomsInRange(start, end, uid)
        val medicationEntries = medicationRepository.getMedicationEntriesInRange(start, end, uid)
        
        val allSymptoms = symptomCatalog.getAllSymptomsOnce()
        val allMedications = medicationRepository.getAllMedicationsUnfilteredOnce()
        
        return Result.Success(
            EffectivenessEvidence(
                diaryEntries = entries,
                symptomMarks = marks,
                medicationLogs = logs,
                diarySymptoms = diarySymptoms,
                medicationEntries = medicationEntries,
                symptomRecords = allSymptoms,
                medicationRecords = allMedications,
                isComplete = true
            )
        )
    }

    private suspend fun fetchRemoteEvidence(
        start: String,
        end:   String,
        uid:   String
    ): Result<EffectivenessEvidence> {
        if (!syncAuth.isAvailable.value) {
            return Result.Error("Synchronized evidence is unavailable")
        }
        val errors = linkedChildrenData.childrenEvidenceErrors.value[uid] ?: emptyMap()
        val criticalError = errors["symptomMarks"] ?: errors["diaryEntries"]
        if (criticalError != null) {
            return Result.Error("Linked-person evidence sync failed: $criticalError")
        }
        
        errors.forEach { (collection, error) ->
            if (collection != "symptomMarks" && collection != "diaryEntries") {
                AppLog.w(TAG, "Non-critical sync error in $collection") { "uid $uid: $error" }
            }
        }

        val diaryDetailsByChild = linkedChildrenData.childrenDiaryDetails.value
        val symptomMarksByChild = linkedChildrenData.childrenSymptomMarks.value
        val medicationLogsByChild = linkedChildrenData.childrenMedicationTakenLogs.value
        val medicationEntriesByChild = linkedChildrenData.childrenMedicationEntries.value
        val medicationRecordsByChild = linkedChildrenData.childrenMedicationRecords.value
        
        val hasCompleteSnapshot = (syncAuth.currentUid.value != null) &&
            diaryDetailsByChild.containsKey(uid) &&
            symptomMarksByChild.containsKey(uid)
            
        if (!hasCompleteSnapshot) return Result.Success(incompleteEvidence())

        val diaryDetails = diaryDetailsByChild.getValue(uid)
        val symptomMarks = symptomMarksByChild.getValue(uid)
        val medicationLogs = medicationLogsByChild[uid] ?: emptyList()
        val medicationEntries = medicationEntriesByChild[uid] ?: emptyList()
        val medicationRecords = medicationRecordsByChild[uid] ?: emptyList()

        val localSymptoms = symptomCatalog.getAllSymptomsOnce().associateBy { it.id }
        val localMedications = medicationRepository.getAllMedicationsUnfilteredOnce().associateBy { it.id }

        val filteredEntries = diaryDetails
            .filter { it.entry.date in start..end }
            .map { it.entry }
            
        val filteredSymptoms = diaryDetails
            .filter { it.entry.date in start..end }
            .flatMap { it.symptoms }

        val embeddedRecords = diaryDetails
            .filter { it.entry.date in start..end }
            .flatMap { it.symptomRecords }
            .distinctBy { it.id }
        val knownSymptomIds = embeddedRecords.mapTo(mutableSetOf()) { it.id }
        val fallbackSymptoms = filteredSymptoms
            .asSequence()
            .map { it.symptomId }
            .filter { it !in knownSymptomIds }
            .distinct()
            .map { symptomId ->
                localSymptoms[symptomId] ?: SymptomRecord(
                    id = symptomId,
                    nameEt = UNKNOWN_RECORDED_SYMPTOM_ET,
                    icon = "🤧"
                )
            }
            .toList()

        val knownMedicationIds = medicationRecords.mapTo(mutableSetOf()) { it.id }
        val fallbackMedications = medicationEntries
            .asSequence()
            .map { it.medicationId }
            .filter { it !in knownMedicationIds }
            .distinct()
            .mapNotNull { medicationId ->
                localMedications[medicationId]
            }
            .toList()

        val filteredMarks = symptomMarks.filter { it.date in start..end }
        val filteredLogs = medicationLogs.filter { it.date in start..end }
        
        return Result.Success(
            EffectivenessEvidence(
                diaryEntries = filteredEntries,
                symptomMarks = filteredMarks,
                medicationLogs = filteredLogs,
                diarySymptoms = filteredSymptoms,
                medicationEntries = medicationEntries,
                symptomRecords = embeddedRecords + fallbackSymptoms,
                medicationRecords = medicationRecords + fallbackMedications,
                isComplete = true
            )
        )
    }

    private fun incompleteEvidence() = EffectivenessEvidence(
        diaryEntries = emptyList(),
        symptomMarks = emptyList(),
        medicationLogs = emptyList(),
        diarySymptoms = emptyList(),
        medicationEntries = emptyList(),
        symptomRecords = emptyList(),
        medicationRecords = emptyList(),
        isComplete = false
    )

    private companion object {
        const val TAG = "EffectivenessEvidence"
        const val UNKNOWN_RECORDED_SYMPTOM_ET = "Märgitud sümptom"
    }
}
