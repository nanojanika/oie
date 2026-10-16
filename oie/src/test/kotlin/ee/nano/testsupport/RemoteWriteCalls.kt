package ee.nano.testsupport

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark

private fun FakeSyncRoles.named(name: String) = calls.filter { it.name == name }

internal fun FakeSyncRoles.targetsOf(name: String): List<String> = named(name).map { it.args[0] as String }

@Suppress("UNCHECKED_CAST")
internal val FakeSyncRoles.diaryEntriesUploaded: List<Triple<DiaryEntry, List<DiarySymptom>, List<AllergenEntry>>>
    get() = named("uploadDiaryEntryFull").map { Triple(it.args[1] as DiaryEntry, it.args[2] as List<DiarySymptom>, it.args[3] as List<AllergenEntry>) }

internal val FakeSyncRoles.diaryEntriesDeleted: List<Long> get() = named("deleteDiaryEntryRemoteAwait").map { it.args[1] as Long }

internal val FakeSyncRoles.symptomMarksToggled: List<Pair<SymptomMark?, Long?>>
    get() = calls.mapNotNull {
        when (it.name) {
            "uploadSymptomMark" -> (it.args[1] as SymptomMark) to null
            "deleteSymptomMarkRemoteAwait" -> null to (it.args[1] as Long)
            else -> null
        }
    }

internal val FakeSyncRoles.quickMarksUploaded: List<QuickMark>
    get() = named("uploadQuickMark").filter { it.args[2] == false }.map { it.args[1] as QuickMark }

internal val FakeSyncRoles.quickMarksCorrected: List<QuickMark>
    get() = named("uploadQuickMark").filter { it.args[2] == true }.map { it.args[1] as QuickMark }

internal val FakeSyncRoles.quickMarksDeleted: List<Long> get() = named("deleteQuickMarkRemoteAwait").map { it.args[1] as Long }

internal val FakeSyncRoles.medicationEntriesUploaded: List<MedicationEntry>
    get() = named("uploadMedicationEntry").map { it.args[1] as MedicationEntry }

internal data class StatusChange(val person: String?, val courseId: Long, val status: MedicationStatus, val derivedFrom: Long)

internal val FakeSyncRoles.medicationStatusesSent: List<StatusChange>
    get() = named("uploadMedicationStatusAwait").map {
        StatusChange(it.args[0] as String, it.args[1] as Long, it.args[2] as MedicationStatus, it.args[3] as Long)
    }

internal val FakePendingCleanupRepository.statusChangesQueued: List<StatusChange>
    get() = calls.filter { it.name == "insertPendingRemoteCleanup" }.map { it.args[0] as PendingRemoteCleanup }
        .filter { it.kind in PendingRemoteCleanup.STATUS_KINDS }
        .map { StatusChange(it.targetUid, it.loserId, PendingRemoteCleanup.STATUS_KINDS.getValue(it.kind), it.survivorId) }

internal val FakeSyncRoles.medicationEntriesDeleted: List<Long> get() = named("deleteMedicationEntryRemoteAwait").map { it.args[1] as Long }

internal val FakeSyncRoles.medicationRecordsUploaded: List<MedicationRecord>
    get() = named("uploadMedicationRecord").map { it.args[1] as MedicationRecord }

internal val FakeSyncRoles.medicationRecordsDeleted: List<Long> get() = named("deleteMedicationRecordRemoteAwait").map { it.args[1] as Long }

internal val FakeSyncRoles.takenLogsUploaded: List<MedicationTakenLog>
    get() = named("uploadMedicationTakenLog").map { it.args[1] as MedicationTakenLog }

internal val FakeSyncRoles.takenLogsDeleted: List<Long> get() = named("deleteMedicationTakenLogRemoteAwait").map { it.args[1] as Long }
