package ee.nano.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

@Composable
fun outlinedFilterChipBorder(selected: Boolean, enabled: Boolean = true, selectedFrame: Boolean = false): BorderStroke =
    if (selectedFrame) {
        FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outline,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
            selectedBorderWidth = 2.dp
        )
    } else {
        FilterChipDefaults.filterChipBorder(enabled = enabled, selected = selected, borderColor = MaterialTheme.colorScheme.outline)
    }

@Composable
fun outlinedInputChipBorder(selected: Boolean, enabled: Boolean = true): BorderStroke =
    InputChipDefaults.inputChipBorder(enabled = enabled, selected = selected, borderColor = MaterialTheme.colorScheme.outline)

@Composable
fun outlinedAssistChipBorder(enabled: Boolean = true): BorderStroke =
    AssistChipDefaults.assistChipBorder(enabled = enabled, borderColor = MaterialTheme.colorScheme.outline)
