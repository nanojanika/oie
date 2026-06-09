package ee.nano

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChildFilterBar(
    syncViewModel: SyncViewModel,
    showOwnChip:   Boolean = false
) {
    val linkedChildren by syncViewModel.linkedChildren.collectAsState()
    val selectedUids   by syncViewModel.selectedChildUids.collectAsState()

    if (linkedChildren.isEmpty()) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showOwnChip) {
            val showOwnData by syncViewModel.showOwnData.collectAsState()
            FilterChip(
                selected = showOwnData,
                onClick  = { syncViewModel.toggleOwnData() },
                label    = { Text("Minu", style = MaterialTheme.typography.labelMedium) },
                colors   = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer,
                    containerColor         = MaterialTheme.colorScheme.surfaceVariant,
                    labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }

        linkedChildren.forEach { child ->
            val selected = child.uid in selectedUids
            ChildChip(
                child    = child,
                selected = selected,
                onClick  = { syncViewModel.toggleChildSelection(child.uid) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChildChip(
    child:    LinkedChild,
    selected: Boolean,
    onClick:  () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick  = onClick,
        label    = {
            Text(
                "${child.avatar} ${child.nickname}",
                style = MaterialTheme.typography.labelMedium
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = child.color.copy(alpha = 0.20f),
            selectedLabelColor     = child.color,
            containerColor         = MaterialTheme.colorScheme.surfaceVariant,
            labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
        )
    )
}
