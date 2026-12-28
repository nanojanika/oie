package ee.nano.data.repository

import ee.nano.domain.model.*
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.model.Result
import ee.nano.domain.model.SyncState.SYNCED
import ee.nano.domain.usecase.PersonRecords
import ee.nano.domain.usecase.PersonRecordsReader
import ee.nano.sync.SyncReadinessSource
import ee.nano.sync.SyncTarget
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import ee.nano.util.AppLog
import kotlin.time.Duration.Companion.seconds

internal val CLOUD_ANSWER_WAIT = 5.seconds

class EffectivenessEvidenceRepositoryImpl(
    private val records: PersonRecordsReader,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val medicationRepository: IMedicationRepository,
    private val syncAuth: SyncAuthState,
    private val linkedChildrenData: LinkedChildrenData,
    private val readiness: SyncReadinessSource
) : IEffectivenessEvidenceRepository {

    private val loadedContentLock = SynchronizedObject()
    private val loadedContent = mutableMapOf<String, List<Any?>>()
    private val unanswered = mutableSetOf<String>()

    override fun observeEvidenceChanges(target: PersonTarget): Flow<Unit> {
        val label = labelOf(target)
        return contentOf(target)
            .filter { now -> synchronized(loadedContentLock) { loadedContent[label] }.let { it != null && it != now } }
            .map { }
            .conflate()
    }

    override suspend fun getEvidenceInRange(
        startDate: String,
        endDate: String,
        target: PersonTarget
    ): Result<EffectivenessEvidence> {
        return try {
            val loaded = contentNow(target)
            synchronized(loadedContentLock) { loadedContent[labelOf(target)] = loaded }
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
        val synced = awaitSynced(target)
        val catalog = symptomCatalog.getAllSymptomsOnce()
        val catalogue = SyncedSymptomCatalogue(catalog, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        return Result.Success(read(catalog).toEffectivenessEvidence(start..end, catalogue).copy(isComplete = synced))
    }

    private suspend fun awaitSynced(target: PersonTarget): Boolean {
        val label = labelOf(target)
        val alreadyWaited = synchronized(loadedContentLock) { label in unanswered }
        val synced = isSynced(target) ||
            (!alreadyWaited && withTimeoutOrNull(CLOUD_ANSWER_WAIT) { readinessOf(target).first { it } } == true)
        synchronized(loadedContentLock) { if (synced) unanswered -= label else unanswered += label }
        return synced
    }

    private fun labelOf(target: PersonTarget): String = when (target) {
        is PersonTarget.Self -> SyncTarget.Self.logLabel()
        is PersonTarget.ManagedDependent -> SyncTarget.Dependent(target.id).logLabel()
        is PersonTarget.LinkedChild -> SyncTarget.Child(target.uid).logLabel()
    }

    private suspend fun contentNow(target: PersonTarget): List<Any?> = when (target) {
        is PersonTarget.Self -> listOf(isSynced(target), records.mirrorContentNow(null), roomMedicationOf(null).first())
        is PersonTarget.ManagedDependent ->
            listOf(isSynced(target), records.mirrorContentNow(target.id), roomMedicationOf(target.id).first())
        is PersonTarget.LinkedChild -> listOf(
            syncAuth.isAvailable.value,
            syncAuth.currentUid.value,
            linkedChildrenData.childrenDiaryDetails.value[target.uid],
            linkedChildrenData.childrenSymptomMarks.value[target.uid],
            linkedChildrenData.childrenMedicationEntries.value[target.uid],
            linkedChildrenData.childrenMedicationRecords.value[target.uid],
            linkedChildrenData.childrenEvidenceErrors.value[target.uid]
        )
    }

    private fun contentOf(target: PersonTarget): Flow<List<Any?>> = when (target) {
        is PersonTarget.Self ->
            combine(readinessOf(target), records.mirrorContentChanges(null), roomMedicationOf(null)) { ready, mirror, room -> listOf(ready, mirror, room) }
        is PersonTarget.ManagedDependent -> combine(readinessOf(target), records.mirrorContentChanges(target.id), roomMedicationOf(target.id)) {
                ready, mirror, room -> listOf(ready, mirror, room)
            }
        is PersonTarget.LinkedChild -> combine(
            listOf(
                syncAuth.isAvailable,
                syncAuth.currentUid,
                linkedChildrenData.childrenDiaryDetails,
                linkedChildrenData.childrenSymptomMarks,
                linkedChildrenData.childrenMedicationEntries,
                linkedChildrenData.childrenMedicationRecords,
                linkedChildrenData.childrenEvidenceErrors
            )
        ) { contentNow(target) }
    }.distinctUntilChanged()

    private fun roomMedicationOf(targetUid: String?): Flow<List<Any>> = combine(
        medicationRepository.observeMedicationEntries(targetUid),
        medicationRepository.getAllMedications(targetUid)
    ) { courses, medications ->
        listOf(
            courses.map { it.copy(createdAt = 0L, updatedAt = 0L, syncState = SYNCED) },
            medications.map { it.copy(createdAt = 0L, updatedAt = 0L, syncState = SYNCED) }
        )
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
        end: String,
        uid: String
    ): Result<EffectivenessEvidence> {
        if (!syncAuth.isAvailable.value) {
            return Result.Error("Synchronized evidence is unavailable")
        }
        val errors = linkedChildrenData.childrenEvidenceErrors.value[uid] ?: emptyMap()
        val criticalError = CRITICAL_CHILD_COLLECTIONS.firstNotNullOfOrNull { errors[it] }
        if (criticalError != null) {
            return Result.Error("Linked-person evidence sync failed: $criticalError")
        }

        errors.forEach { (collection, error) ->
            if (collection !in CRITICAL_CHILD_COLLECTIONS) {
                AppLog.w(TAG, "Non-critical sync error in $collection") { "uid $uid: $error" }
            }
        }

        withTimeoutOrNull(CLOUD_ANSWER_WAIT) { contentOf(PersonTarget.LinkedChild(uid)).first { hasChildSnapshot(uid) } }
        if (!hasChildSnapshot(uid)) return Result.Error("Linked-person records have not arrived")

        val diaryDetailsByChild = linkedChildrenData.childrenDiaryDetails.value
        val symptomMarksByChild = linkedChildrenData.childrenSymptomMarks.value
        val medicationEntriesByChild = linkedChildrenData.childrenMedicationEntries.value
        val medicationRecordsByChild = linkedChildrenData.childrenMedicationRecords.value

        val diaryDetails = diaryDetailsByChild.getValue(uid)
        val symptomMarks = symptomMarksByChild.getValue(uid)
        val medicationEntries = medicationEntriesByChild.getValue(uid)
        val medicationRecords = medicationRecordsByChild.getValue(uid)

        val localCatalog = symptomCatalog.getAllSymptomsOnce()
        val localSymptoms = localCatalog.associateBy { it.id }
        val localMedications = medicationRepository.getAllMedicationsOnce(uid).associateBy { it.id }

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

        val filteredMarks = symptomMarks.filter { it.marked && it.date in start..end }

        return Result.Success(
            EffectivenessEvidence(
                diaryEntries = filteredEntries,
                symptomMarks = filteredMarks,
                diarySymptoms = filteredSymptoms,
                medicationEntries = medicationEntries,
                symptomRecords = embeddedRecords + fallbackSymptoms,
                medicationRecords = medicationRecords + fallbackMedications,
                isComplete = true,
                localSymptomIds = localIdsOf(filteredSymptoms, embeddedRecords, localCatalog)
            )
        )
    }

    private fun localIdsOf(symptoms: List<DiarySymptom>, records: List<SymptomRecord>, localCatalog: List<SymptomRecord>): Map<Long, Long> {
        val catalogue = SyncedSymptomCatalogue(localCatalog, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        val recordsById = records.associateBy { it.id }
        return symptoms.map { it.symptomId }.distinct().associateWith { catalogue.idOf(recordsById[it], it) }
    }

    private fun hasChildSnapshot(uid: String): Boolean = syncAuth.currentUid.value != null &&
        uid in linkedChildrenData.childrenDiaryDetails.value &&
        uid in linkedChildrenData.childrenSymptomMarks.value &&
        uid in linkedChildrenData.childrenMedicationEntries.value &&
        uid in linkedChildrenData.childrenMedicationRecords.value

    private companion object {
        const val TAG = "EffectivenessEvidence"
        const val UNKNOWN_RECORDED_SYMPTOM_ET = "Märgitud sümptom"
        val CRITICAL_CHILD_COLLECTIONS = listOf("symptomMarks", "diaryEntries", "medicationEntries", "medicationRecords")
    }
}
