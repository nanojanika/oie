package ee.nano.ui.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import ee.nano.sync.SyncViewModel

@Composable
fun CalendarSyncBridge(
    viewModel: CalendarViewModel,
    syncViewModel: SyncViewModel?
) {
    LaunchedEffect(syncViewModel) {
        if (syncViewModel == null) return@LaunchedEffect

        viewModel.onMedicationTakenToggled = { log, deletedId ->
            if (log != null) syncViewModel.uploadMedicationTakenLog(log)
            else if (deletedId != null) syncViewModel.deleteMedicationTakenLogRemote(deletedId)
        }
        viewModel.onMedicationEntryInserted = { entry ->
            syncViewModel.uploadMedicationEntry(entry)
        }
        viewModel.onMedicationEntryUpdated = { entry ->
            syncViewModel.uploadMedicationEntry(entry)
        }
        viewModel.onMedicationEntryDeleted = { id, targetUid ->
            syncViewModel.deleteMedicationEntryRemote(id, targetUid)
        }
        viewModel.onMedicationRecordInserted = { record ->
            syncViewModel.uploadMedicationRecord(record)
        }
        viewModel.onMedicationRecordUpdated = { record ->
            syncViewModel.uploadMedicationRecord(record)
        }
        viewModel.onMedicationRecordDeleted = { id ->
            syncViewModel.deleteMedicationRecordRemote(id)
        }
        viewModel.onDiaryEntrySaved = { entry, symptoms, allergens ->
            syncViewModel.uploadDiaryEntryFull(entry, symptoms, allergens, viewModel.allSymptoms.value)
        }
        viewModel.onDiaryEntryDeleted = { id ->
            syncViewModel.deleteDiaryEntryRemote(id)
        }
        viewModel.onQuickMarkInserted = { mark ->
            syncViewModel.uploadQuickMark(mark)
        }
        viewModel.onQuickMarkDeleted = { id ->
            syncViewModel.deleteQuickMarkRemote(id)
        }
        viewModel.onSymptomMarkToggled = { mark, deletedId ->
            syncViewModel.onSymptomMarkToggled("", mark, deletedId)
        }
        viewModel.onRemoteSymptomMarkDelete = { id ->
            syncViewModel.onSymptomMarkToggled("", null, id)
        }
    }
}
