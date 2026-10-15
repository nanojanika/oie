package ee.nano.data.repository

import ee.nano.domain.model.*
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.model.Result
import ee.nano.domain.usecase.PersonRecords
import ee.nano.domain.usecase.PersonRecordsReader
import ee.nano.sync.SyncReadinessSource
import ee.nano.sync.SyncTarget
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import ee.nano.util.AppLog

class EffectivenessEvidenceRepositoryImpl(
    private val records:              PersonRecordsReader,
    private val symptomCatalog:       ISymptomCatalogRepository,
    private val medicationRepository: IMedicationRepository,
    private val syncAuth:             SyncAuthState,
    private val linkedChildrenData:   LinkedChildrenData,
    private val readiness:            SyncReadinessSource
) : IEffectivenessEvidenceRepository {

    private val loadedContent = ConcurrentHashMap<String, List<Any?>>()

    override fun observeEvidenceChanges(target: PersonTarget): Flow<Unit> {
        val label = labelOf(target)
        return contentOf(target)
            .filter { now -> loadedContent[label].let { it != null && it != now } }
            .map { }
            .conflate()
    }

    override suspend fun getEvidenceInRange(
        startDate: String,
        endDate:   String,
        target:    PersonTarget
    ): Result<EffectivenessEvidence> {
        return try {
            loadedContent[labelOf(target)] = contentNow(target)
            when (target) {
                is PersonTarget.Self -> localEvidence(target, startDate, endDate) { catalog -> records.self(startDate, endDate, catalog) }
                is PersonTarget.ManagedDependent ->
                    localEvidence(target, startDate, endDate) { catalog -> records.dependent(target.id, startDate, endDate, catalog) }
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

    private suspend fun localEvidence(
        target: PersonTarget,
        start: String,
        end: String,
        read: suspend (catalog: List<SymptomRecord>) -> PersonRecords
    ): Result<EffectivenessEvidence> {
        if (!isSynced(target)) return Result.Success(incompleteEvidence())
        val catalog = symptomCatalog.getAllSymptomsOnce()
        val catalogue = SyncedSymptomCatalogue(catalog, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        return Result.Success(read(catalog).toEffectivenessEvidence(start..end, catalogue))
    }

    private fun labelOf(target: PersonTarget): String = when (target) {
        is PersonTarget.Self -> SyncTarget.Self.logLabel()
        is PersonTarget.ManagedDependent -> SyncTarget.Dependent(target.id).logLabel()
        is PersonTarget.LinkedChild -> SyncTarget.Child(target.uid).logLabel()
    }

    private suspend fun contentNow(target: PersonTarget): List<Any?> = when (target) {
        is PersonTarget.Self -> listOf(isSynced(target), records.mirrorContentNow(null))
        is PersonTarget.ManagedDependent -> listOf(isSynced(target), records.mirrorContentNow(target.id))
        is PersonTarget.LinkedChild -> listOf(
            syncAuth.isAvailable.value,
            syncAuth.currentUid.value,
            linkedChildrenData.childrenDiaryDetails.value[target.uid],
            linkedChildrenData.childrenSymptomMarks.value[target.uid],
            linkedChildrenData.childrenMedicationTakenLogs.value[target.uid],
            linkedChildrenData.childrenMedicationEntries.value[target.uid],
            linkedChildrenData.childrenMedicationRecords.value[target.uid],
            linkedChildrenData.childrenEvidenceErrors.value[target.uid]
        )
    }

    private fun contentOf(target: PersonTarget): Flow<List<Any?>> = when (target) {
        is PersonTarget.Self -> combine(readinessOf(target), records.mirrorContentChanges(null)) { ready, mirror -> listOf(ready, mirror) }
        is PersonTarget.ManagedDependent ->
            combine(readinessOf(target), records.mirrorContentChanges(target.id)) { ready, mirror -> listOf(ready, mirror) }
        is PersonTarget.LinkedChild -> combine(
            listOf(
                syncAuth.isAvailable, syncAuth.currentUid, linkedChildrenData.childrenDiaryDetails, linkedChildrenData.childrenSymptomMarks,
                linkedChildrenData.childrenMedicationTakenLogs, linkedChildrenData.childrenMedicationEntries,
                linkedChildrenData.childrenMedicationRecords, linkedChildrenData.childrenEvidenceErrors
            )
        ) { contentNow(target) }
    }.distinctUntilChanged()

    private suspend fun isSynced(target: PersonTarget): Boolean = readinessOf(target).first()

    private fun readinessOf(target: PersonTarget): Flow<Boolean> {
        val synced = combine(readiness.sources) { readiness.now().isSynced(labelOf(target)) }
        return when (target) {
            is PersonTarget.ManagedDependent -> combine(synced, records.dependentGone(target.id)) { ready, gone -> ready || gone }
            else -> synced
        }.distinctUntilChanged()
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

        val detailsInRange = diaryDetails.filter { it.entry.date in start..end }
        val filteredEntries = detailsInRange.map { it.entry }
        val filteredSymptoms = detailsInRange.flatMap { it.symptoms }

        val embeddedRecords = detailsInRange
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
