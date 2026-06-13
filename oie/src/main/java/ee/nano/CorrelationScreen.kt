package ee.nano

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorrelationSectionContent(
    syncViewModel:    SyncViewModel? = null,
    dataViewModel:    AnalysisDataViewModel? = null
) {
    if (syncViewModel != null) {
        val selectedChildUids      by syncViewModel.selectedChildUids.collectAsState()
        val childrenSymptomMarks   by syncViewModel.childrenSymptomMarks.collectAsState()
        val childrenDiaryEntries   by syncViewModel.childrenDiaryEntries.collectAsState()
        val showOwnData            by syncViewModel.showOwnData.collectAsState()
        val selectedDependentIds   by syncViewModel.selectedDependentIds.collectAsState()
        val dependentSymptomMarks  by syncViewModel.dependentSymptomMarks.collectAsState()
        val hasLinkedParents       by syncViewModel.hasLinkedParents.collectAsState()
        val isGuestSession         by syncViewModel.isGuestSession.collectAsState()
        val remoteOwnSymptomMarks  by syncViewModel.remoteOwnSymptomMarks.collectAsState()
        val remoteOwnMedEntries    by syncViewModel.remoteOwnMedicationEntries.collectAsState()
        val remoteOwnMedRecords    by syncViewModel.remoteOwnMedicationRecords.collectAsState()
        val childrenMedEntries     by syncViewModel.childrenMedicationEntries.collectAsState()
        val childrenMedRecords     by syncViewModel.childrenMedicationRecords.collectAsState()
        val remoteOwnDiaryEntries  by syncViewModel.remoteOwnDiaryEntries.collectAsState()

        val childMarks       = selectedChildUids.flatMap { uid -> childrenSymptomMarks[uid] ?: emptyList() }
        val childDataEntries = selectedChildUids.flatMap { uid -> childrenDiaryEntries[uid] ?: emptyList() }
        val depMarks         = selectedDependentIds.flatMap { id -> dependentSymptomMarks[id] ?: emptyList() }
        val allExternalMarks = childMarks + depMarks

        val effectiveChildDataEntries = if (hasLinkedParents || isGuestSession)
            childDataEntries + remoteOwnDiaryEntries
        else
            childDataEntries

        dataViewModel?.setExternalSymptomData(allExternalMarks, effectiveChildDataEntries)
        dataViewModel?.setShowOwnData(showOwnData)

        if (hasLinkedParents || isGuestSession) {
            dataViewModel?.setOwnRemoteData(remoteOwnSymptomMarks, remoteOwnMedEntries, remoteOwnMedRecords)
        }

        if (selectedChildUids.isNotEmpty()) {
            val extMedEntries = selectedChildUids.flatMap { uid -> childrenMedEntries[uid] ?: emptyList() }
            val extMedRecords = selectedChildUids.flatMap { uid -> childrenMedRecords[uid] ?: emptyList() }
            dataViewModel?.setExternalMedicationData(extMedEntries, extMedRecords)
        } else {
            dataViewModel?.setExternalMedicationData(emptyList(), emptyList())
        }
    }

    val isLandscape    = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isActualTablet = rememberIsActualTablet()

    Column(modifier = Modifier.fillMaxSize()) {

        if (!isLandscape || isActualTablet) {
            TopAppBar(
                title = {
                    Text(
                        text       = "Analüüs",
                        style      = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.smallTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }

        if (syncViewModel != null) {
            ChildFilterBar(syncViewModel = syncViewModel, showOwnChip = true)
        }

        Box(modifier = Modifier.weight(1f)) {
            if (dataViewModel != null) {
                AnalysisDataContent(viewModel = dataViewModel)
            } else {
                Box(
                    modifier         = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text  = "Andmete vaade pole saadaval",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                }
            }
        }
    }
}
