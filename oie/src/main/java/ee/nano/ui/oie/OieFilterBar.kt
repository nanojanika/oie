package ee.nano.ui.oie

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
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OieFilterBar(
    selectedPreset : DateRangePreset,
    onPresetSelect : (DateRangePreset) -> Unit,
    selectedSort   : SortMode,
    onSortSelect   : (SortMode) -> Unit,
    modifier       : Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DateRangePreset.values().forEach { preset ->
                FilterChip(
                    selected = preset == selectedPreset,
                    onClick  = { onPresetSelect(preset) },
                    label    = {
                        Text(
                            text  = preset.labelEt,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (preset == selectedPreset) FontWeight.Bold
                                         else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor    = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor        = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text  = "Järjesta:",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier.padding(end = 2.dp)
            )
            SortMode.values().forEach { mode ->
                FilterChip(
                    selected = mode == selectedSort,
                    onClick  = { onSortSelect(mode) },
                    label    = {
                        Text(
                            text  = mode.labelEt,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (mode == selectedSort) FontWeight.Bold
                                         else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        selectedLabelColor     = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                )
            }
        }
    }
}
