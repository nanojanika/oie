package ee.nano.ui.diary

import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SymptomPicker(
    allSymptoms:      List<SymptomRecord>,
    selectedSymptoms: Map<Long, Int>,
    onToggle:         (symptomId: Long, severity: Int?) -> Unit,
    onAddCustom:      (nameEt: String, icon: String) -> Unit
) {
    val lang = LocalAppLanguage.current
    var showAddDialog by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text       = AppStrings.get("symptom.title", lang),
            style      = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            allSymptoms.forEach { symptom ->
                val isSelected = symptom.id in selectedSymptoms
                FilterChip(
                    selected = isSelected,
                    onClick  = {
                        if (isSelected) onToggle(symptom.id, null)
                        else            onToggle(symptom.id, 3)
                    },
                    label = {
                        Text("${symptom.icon} ${AppStrings.translateSymptomName(symptom.nameEt, lang)}",
                            style = MaterialTheme.typography.labelMedium)
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }

            FilterChip(
                selected = false,
                onClick  = { showAddDialog = true },
                label    = { Text(AppStrings.get("symptom.add_new", lang), style = MaterialTheme.typography.labelMedium) },
                leadingIcon = {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                }
            )
        }

        selectedSymptoms.forEach { (sid, sev) ->
            val symptom = allSymptoms.find { it.id == sid } ?: return@forEach
            Row(
                modifier          = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text     = "${symptom.icon} ${AppStrings.translateSymptomName(symptom.nameEt, lang)}",
                    style    = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(0.35f),
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
                )
                Slider(
                    value         = sev.toFloat(),
                    onValueChange = { onToggle(sid, it.toInt().coerceIn(1, 5)) },
                    valueRange    = 1f..5f,
                    steps         = 3,
                    modifier      = Modifier.weight(0.65f),
                    colors        = SliderDefaults.colors(
                        thumbColor       = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
                Text(
                    text  = "$sev/5",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        }
    }

    if (showAddDialog) {
        var newName by remember { mutableStateOf("") }
        var newIcon by remember { mutableStateOf("🌿") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(AppStrings.get("symptom.dialog_title", lang)) },
            text  = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value         = newName,
                        onValueChange = { newName = it },
                        label         = { Text(AppStrings.get("symptom.name_input", lang)) },
                        singleLine    = true,
                        modifier      = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value         = newIcon,
                        onValueChange = { newIcon = it },
                        label         = { Text(AppStrings.get("symptom.icon_input", lang)) },
                        singleLine    = true,
                        modifier      = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(0.dp))
                }
            },
            confirmButton = {
                TextButton(
                    onClick  = {
                        if (newName.isNotBlank()) {
                            onAddCustom(newName.trim(), newIcon.trim().ifEmpty { "🌿" })
                            showAddDialog = false
                        }
                    }
                ) { Text(AppStrings.get("symptom.save", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(AppStrings.get("symptom.cancel", lang)) }
            }
        )
    }
}
