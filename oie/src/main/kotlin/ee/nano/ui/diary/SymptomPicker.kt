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
    var showAddDialog by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text       = "Sümptomid",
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
                        Text("${symptom.icon} ${symptom.nameEt}",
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
                label    = { Text("+ Lisa sümptom", style = MaterialTheme.typography.labelMedium) },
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
                    text     = "${symptom.icon} ${symptom.nameEt}",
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
            title = { Text("Lisa uus sümptom") },
            text  = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value         = newName,
                        onValueChange = { newName = it },
                        label         = { Text("Nimi (eesti keeles)") },
                        singleLine    = true,
                        modifier      = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value         = newIcon,
                        onValueChange = { newIcon = it },
                        label         = { Text("Ikoon (emoji)") },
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
                ) { Text("Lisa") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Tühista") }
            }
        )
    }
}
