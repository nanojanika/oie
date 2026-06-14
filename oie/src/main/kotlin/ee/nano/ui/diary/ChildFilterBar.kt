package ee.nano.ui.diary

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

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
    val dependents     by syncViewModel.dependents.collectAsState()
    val selectedDepIds by syncViewModel.selectedDependentIds.collectAsState()

    if (linkedChildren.isEmpty() && dependents.isEmpty()) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showOwnChip) {
            val showOwnData by syncViewModel.showOwnData.collectAsState()
            val profile     by syncViewModel.profile.collectAsState()
            val ownLabel = "${profile.avatar} ${profile.nickname.ifBlank { "Minu" }}"
            FilterChip(
                selected = showOwnData,
                onClick  = { syncViewModel.toggleOwnData() },
                label    = { Text(ownLabel, style = MaterialTheme.typography.labelMedium) },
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

        dependents.forEach { dep ->
            val selected = dep.id in selectedDepIds
            DependentChip(
                dependent = dep,
                selected  = selected,
                onClick   = { syncViewModel.toggleDependentSelection(dep.id) }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DependentChip(
    dependent: DependentPerson,
    selected:  Boolean,
    onClick:   () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick  = onClick,
        label    = {
            Text(
                "${dependent.avatar} ${dependent.nickname}",
                style = MaterialTheme.typography.labelMedium
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = dependent.color.copy(alpha = 0.20f),
            selectedLabelColor     = dependent.color,
            containerColor         = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.40f),
            labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
        )
    )
}
