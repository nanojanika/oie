package ee.nano

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp

@Composable
fun ParentCalendarOverlay(syncViewModel: SyncViewModel) {
    val linkedChildren by syncViewModel.linkedChildren.collectAsState()
    val dependents     by syncViewModel.dependents.collectAsState()

    if (linkedChildren.isEmpty() && dependents.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ChildFilterBar(
            syncViewModel = syncViewModel,
            showOwnChip   = true
        )
    }
}
