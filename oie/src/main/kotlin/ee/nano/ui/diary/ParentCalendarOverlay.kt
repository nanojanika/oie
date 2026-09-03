package ee.nano.ui.diary

import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.SharedContextSummary
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun ParentCalendarOverlay(syncViewModel: SyncViewModel) {
    val linkedChildren by syncViewModel.linkedChildren.collectAsState()
    val dependents     by syncViewModel.dependents.collectAsState()

    if (linkedChildren.isEmpty() && dependents.isEmpty()) return

    val selectedContext by syncViewModel.selectedContext.collectAsState()
    val profile by syncViewModel.activeProfile.collectAsState()
    val showOwnData by syncViewModel.showOwnData.collectAsState()
    val selectedChildUids by syncViewModel.selectedChildUids.collectAsState()
    val selectedDepIds by syncViewModel.selectedDependentIds.collectAsState()

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SharedContextSummary(
            selectedContext = selectedContext,
            profile = profile,
            linkedChildren = linkedChildren,
            dependents = dependents,
            showPlace = false
        )
        ChildFilterBar(
            linkedChildren = linkedChildren,
            selectedUids = selectedChildUids,
            dependents = dependents,
            selectedDepIds = selectedDepIds,
            showOwnData = showOwnData,
            profile = profile,
            onSelectPerson = { syncViewModel.selectExclusivePerson(it) },
            showOwnChip = true
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiaryPersonSelector(syncViewModel: SyncViewModel) {
    val linkedChildren     by syncViewModel.linkedChildren.collectAsState()
    val dependents         by syncViewModel.dependents.collectAsState()

    if (linkedChildren.isEmpty() && dependents.isEmpty()) return

    val lang               = LocalAppLanguage.current
    val selectedChildUids  by syncViewModel.selectedChildUids.collectAsState()
    val selectedDependents by syncViewModel.selectedDependentIds.collectAsState()
    val profile            by syncViewModel.activeProfile.collectAsState()

    val selectedId: String? = when {
        selectedChildUids.isNotEmpty()  -> selectedChildUids.first()
        selectedDependents.isNotEmpty() -> selectedDependents.first()
        else                            -> null
    }

    Column(
        modifier            = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier              = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment     = Alignment.CenterVertically
        ) {
            Text(
                text  = AppStrings.get("diary.entry_for", lang),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
            )

            val ownLabel = "${profile.avatar} ${profile.nickname.ifBlank { AppStrings.get("child_filter.own", lang) }}"
            FilterChip(
                selected    = selectedId == null,
                onClick     = { syncViewModel.selectExclusivePerson(null) },
                label       = { Text(ownLabel, style = MaterialTheme.typography.labelMedium) },
                leadingIcon = if (selectedId == null) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                } else null,
                colors      = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer,
                    containerColor         = MaterialTheme.colorScheme.surfaceVariant,
                    labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )

            linkedChildren.forEach { child ->
                val isSelected = child.uid == selectedId
                FilterChip(
                    selected    = isSelected,
                    onClick     = { syncViewModel.selectExclusivePerson(child.uid) },
                    label       = {
                        Text(
                            "${child.avatar} ${child.nickname}",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    leadingIcon = if (isSelected) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                    } else null,
                    colors      = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = child.color.copy(alpha = 0.20f),
                        selectedLabelColor     = child.color,
                        containerColor         = MaterialTheme.colorScheme.surfaceVariant,
                        labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }

            dependents.forEach { dep ->
                val isSelected = dep.id == selectedId
                FilterChip(
                    selected    = isSelected,
                    onClick     = { syncViewModel.selectExclusivePerson(dep.id) },
                    label       = {
                        Text(
                            "${dep.avatar} ${dep.nickname}",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    leadingIcon = if (isSelected) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                    } else null,
                    colors      = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = dep.color.copy(alpha = 0.20f),
                        selectedLabelColor     = dep.color,
                        containerColor         = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.40f),
                        labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }

        Text(
            text  = AppStrings.get("diary.data_for_person", lang),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f)
        )
    }
}
