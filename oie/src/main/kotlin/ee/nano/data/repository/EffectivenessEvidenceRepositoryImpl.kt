package ee.nano.data.repository

import ee.nano.domain.model.*
import ee.nano.domain.repository.IDiaryRepository
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.sync.SyncService
import ee.nano.domain.model.Result

class EffectivenessEvidenceRepositoryImpl(
    private val diaryRepository:      IDiaryRepository,
    private val medicationRepository: IMedicationRepository,
    private val syncService:          SyncService
) : IEffectivenessEvidenceRepository {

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
        } catch (e: Exception) {
            Result.Error("Failed to fetch evidence: ${e.message}", e)
        }
    }

    private suspend fun fetchLocalEvidence(
        start: String,
        end:   String,
        uid:   String?
    ): Result<EffectivenessEvidence> {
        val entries = diaryRepository.getEntriesInRange(start, end, uid)
        val marks = diaryRepository.getSymptomMarksInRange(start, end, uid)
        val logs = medicationRepository.getMedicationTakenLogsInRange(start, end, uid)
        
        val diarySymptoms = diaryRepository.getDiarySymptomsInRange(start, end, uid)
        val medicationEntries = medicationRepository.getMedicationEntriesInRange(start, end, uid)
        
        val allSymptoms = diaryRepository.getAllSymptomsOnce()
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
        val diaryDetails = syncService.childrenDiaryDetails.value[uid] ?: emptyList()
        val symptomMarks = syncService.childrenSymptomMarks.value[uid] ?: emptyList()
        val medicationLogs = syncService.childrenMedicationTakenLogs.value[uid] ?: emptyList()
        
        val medicationEntries = syncService.childrenMedicationEntries.value[uid] ?: emptyList()
        val medicationRecords = syncService.childrenMedicationRecords.value[uid] ?: emptyList()
        
        val allSymptoms = diaryRepository.getAllSymptomsOnce()

        val filteredEntries = diaryDetails
            .filter { it.entry.date in start..end }
            .map { it.entry }
            
        val filteredSymptoms = diaryDetails
            .filter { it.entry.date in start..end }
            .flatMap { it.symptoms }

        val filteredMarks = symptomMarks.filter { it.date in start..end }
        val filteredLogs = medicationLogs.filter { it.date in start..end }
        
        val isAvailable = syncService.isAvailable.value
        val isReady = syncService.currentUid.value != null

        return Result.Success(
            EffectivenessEvidence(
                diaryEntries = filteredEntries,
                symptomMarks = filteredMarks,
                medicationLogs = filteredLogs,
                diarySymptoms = filteredSymptoms,
                medicationEntries = medicationEntries,
                symptomRecords = allSymptoms,
                medicationRecords = medicationRecords,
                isComplete = isAvailable && isReady
            )
        )
    }
}
