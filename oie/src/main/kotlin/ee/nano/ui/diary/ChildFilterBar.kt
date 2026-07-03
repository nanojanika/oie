package ee.nano.ui.diary

import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.sync.SyncViewModel
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    val lang = LocalAppLanguage.current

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
            val profile     by syncViewModel.activeProfile.collectAsState()
            val ownName = profile.nickname.ifBlank { AppStrings.get("child_filter.own", lang) }
            val ownLabel = "${profile.avatar} $ownName"
            FilterChip(
                selected = showOwnData,
                onClick  = { syncViewModel.selectExclusivePerson(null) },
                label    = { Text(ownLabel, style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.semantics {
                    contentDescription = personChipContentDescription(ownLabel, showOwnData, "self")
                },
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
                onClick  = { syncViewModel.selectExclusivePerson(child.uid) }
            )
        }

        dependents.forEach { dep ->
            val selected = dep.id in selectedDepIds
            DependentChip(
                dependent = dep,
                selected  = selected,
                onClick   = { syncViewModel.selectExclusivePerson(dep.id) }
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
        modifier = Modifier.semantics {
            contentDescription = personChipContentDescription("${child.avatar} ${child.nickname}", selected, "linked child")
        },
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
        modifier = Modifier.semantics {
            contentDescription = personChipContentDescription("${dependent.avatar} ${dependent.nickname}", selected, "managed dependent")
        },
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

private fun personChipContentDescription(label: String, selected: Boolean, type: String): String {
    val state = if (selected) "selected" else "not selected"
    return "$label, $type, $state"
}
