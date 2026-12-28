package ee.nano.ui.diary

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.reopenedAfterUndo

internal const val NO_KNOWN_LOG = 0L

internal class DoseMarks(private val viewModel: CalendarViewModel, private val state: CalendarSectionState) {

    fun mark(entryId: Long, date: String) {
        if (state.isInactive) return
        val person = state.activeTargetUid
        when {
            entryId in state.localEntryIds -> viewModel.markMedicationTaken(entryId, date)
            person != null -> viewModel.markPersonEntryTaken(courseOf(entryId)?.remoteId ?: entryId, person, date)
            else -> viewModel.markRemoteEntryTakenToday(entryId, viewModel.currentUid(), date)
        }
    }

    fun unmark(entryId: Long, logId: Long, date: String) {
        if (state.isInactive) return
        val course = courseOf(entryId)
        val syncedIds = courseTakenFacts(state.activeRemoteMedicationTakenLogs, entryId, course?.remoteId, date).map { it.id }
        if (entryId in state.localEntryIds) {
            viewModel.unmarkMedicationTaken(entryId, date, syncedDose = syncedIds.isNotEmpty())
            syncedIds.forEach { deleteSyncedDose(entryId, it, date) }
        } else {
            val doseIds = (syncedIds + logId).filter { it != NO_KNOWN_LOG }.distinct()
            if (doseIds.isNotEmpty()) course?.let { reopenSyncedCourse(it, date) }
            doseIds.forEach { deleteSyncedDose(entryId, it, date) }
        }
    }

    private fun courseOf(entryId: Long): MedicationEntry? = state.mergedEntries.find { it.id == entryId }

    private fun reopenSyncedCourse(course: MedicationEntry, date: String) {
        val reopened = course.reopenedAfterUndo(date, state.currentDay) ?: return
        viewModel.uploadMedicationEntry(reopened, state.activeTargetUid, state.mergedMedications.find { it.id == course.medicationId })
    }

    private fun deleteSyncedDose(entryId: Long, factId: Long, date: String) {
        val person = state.activeTargetUid
        if (person != null) viewModel.deleteMedicationTakenLogRemote(factId, person)
        else viewModel.unmarkRemoteEntryTakenToday(entryId, factId, date)
    }
}
