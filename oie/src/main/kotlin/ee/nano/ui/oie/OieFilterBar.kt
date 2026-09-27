package ee.nano.ui.oie

import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.SortMode
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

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
    val lang = LocalAppLanguage.current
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
                            text  = preset.label(lang),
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
                text  = AppStrings.get("stats.sort", lang),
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
                            text  = mode.label(lang),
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
