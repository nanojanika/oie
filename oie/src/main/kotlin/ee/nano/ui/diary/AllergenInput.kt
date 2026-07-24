package ee.nano.ui.diary

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.model.AllergenEntry
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllergenInput(
    allergens: List<AllergenEntry>,
    onChange:  (List<AllergenEntry>) -> Unit
) {
    val lang = LocalAppLanguage.current
    var showInfo by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text       = AppStrings.get("allergen.title", lang),
                style      = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
            )
            IconButton(
                onClick  = { showInfo = !showInfo },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint       = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                    modifier   = Modifier.size(16.dp)
                )
            }
        }

        androidx.compose.animation.AnimatedVisibility(visible = showInfo) {
            Text(
                text     = AppStrings.get("allergen.level_info", lang),
                style    = MaterialTheme.typography.labelSmall,
                color    = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        allergens.forEachIndexed { index, allergen ->
            AllergenRow(
                allergen = allergen,
                onUpdate = { updated ->
                    onChange(allergens.toMutableList().also { it[index] = updated })
                },
                onDelete = {
                    onChange(allergens.toMutableList().also { it.removeAt(index) })
                }
            )
        }

        TextButton(
            onClick = {
                onChange(
                    allergens + AllergenEntry(
                        diaryEntryId = 0,
                        name         = "",
                        category     = AllergenCategory.OTHER,
                        severity     = 3
                    )
                )
            }
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Lisa allergeen")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllergenRow(
    allergen: AllergenEntry,
    onUpdate: (AllergenEntry) -> Unit,
    onDelete: () -> Unit
) {
    val lang = LocalAppLanguage.current
    var expanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier          = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value         = allergen.name,
                onValueChange = { onUpdate(allergen.copy(name = it)) },
                label         = { Text(AppStrings.get("allergen.name_label", lang)) },
                singleLine    = true,
                modifier      = Modifier.weight(1f)
            )

            ExposedDropdownMenuBox(
                expanded         = expanded,
                onExpandedChange = { expanded = !expanded },
                modifier         = Modifier.weight(1f)
            ) {
                OutlinedTextField(
                    value         = allergen.category.label(lang),
                    onValueChange = {},
                    readOnly      = true,
                    label         = { Text(AppStrings.get("allergen.category_label", lang)) },
                    trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    modifier      = Modifier.menuAnchor()
                )
                ExposedDropdownMenu(
                    expanded         = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    AllergenCategory.values().forEach { cat ->
                        DropdownMenuItem(
                            text    = { Text(cat.label(lang)) },
                            onClick = {
                                onUpdate(allergen.copy(category = cat))
                                expanded = false
                            }
                        )
                    }
                }
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector    = Icons.Default.Close,
                    contentDescription = AppStrings.get("action.delete", lang),
                    tint           = MaterialTheme.colorScheme.error
                )
            }
        }

        Row(
            modifier          = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text  = "Tugevus:",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
            )
            Slider(
                value         = allergen.severity.toFloat(),
                onValueChange = { onUpdate(allergen.copy(severity = it.toInt().coerceIn(1, 5))) },
                valueRange    = 1f..5f,
                steps         = 3,
                modifier      = Modifier.weight(1f),
                colors        = SliderDefaults.colors(
                    thumbColor       = MaterialTheme.colorScheme.secondary,
                    activeTrackColor = MaterialTheme.colorScheme.secondary
                )
            )
            Text(
                text  = "${allergen.severity}/5",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
            )
        }
    }
}
