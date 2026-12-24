package ee.nano.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
internal fun ChoiceMenuChip(
    label: String,
    containerColor: Color,
    labelColor: Color,
    everythingShown: Boolean,
    onShowEverything: () -> Unit,
    modifier: Modifier = Modifier,
    spokenLabel: String? = null,
    chipIcon: @Composable () -> Unit = {},
    everythingIcon: @Composable () -> Unit = {},
    items: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    Box(modifier = modifier.padding(vertical = Spacing.xxs)) {
        FilterChip(
            selected = true,
            border = outlinedFilterChipBorder(selected = true),
            onClick = { expanded = true },
            label = {
                val spoken = if (spokenLabel == null) Modifier else Modifier.clearAndSetSemantics { contentDescription = spokenLabel }
                ChoiceRow(modifier = spoken) {
                    chipIcon()
                    Text(label, style = MaterialTheme.typography.labelMedium)
                }
            },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = containerColor, selectedLabelColor = labelColor)
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, border = standardCardBorder()) {
            DropdownMenuItem(
                text = {
                    ChoiceRow {
                        Checkbox(checked = everythingShown, onCheckedChange = null)
                        everythingIcon()
                        Text(AppStrings.get("pollen.all_symptoms", LocalAppLanguage.current), style = MaterialTheme.typography.labelSmall)
                    }
                },
                onClick = {
                    onShowEverything()
                    expanded = false
                },
                modifier = Modifier.selectedMenuItem(everythingShown)
            )
            HorizontalDivider()
            items()
        }
    }
}

@Composable
internal fun ChoiceMenuItem(
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    DropdownMenuItem(
        text = {
            ChoiceRow {
                Checkbox(checked = checked, onCheckedChange = null)
                content()
            }
        },
        onClick = onToggle,
        modifier = modifier.checkableMenuItem(checked)
    )
}

@Composable
private fun ChoiceRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        content = content
    )
}
