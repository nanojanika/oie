package ee.nano.ui.diary

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.model.MedicationRecord
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddCustomMedicationDialog(
    onSave:    (MedicationRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val lang = LocalAppLanguage.current
    var name     by remember { mutableStateOf("") }
    var dosage   by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(MedicationCategory.ANTIHISTAMINE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title  = { Text(AppStrings.get("med.custom.title", lang)) },
        text   = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value         = name,
                    onValueChange = { name = it },
                    label         = { Text(AppStrings.get("med.custom.name_label", lang)) },
                    modifier      = Modifier.fillMaxWidth(),
                    singleLine    = true
                )
                OutlinedTextField(
                    value         = dosage,
                    onValueChange = { dosage = it },
                    label         = { Text(AppStrings.get("med.custom.dosage_label", lang)) },
                    modifier      = Modifier.fillMaxWidth(),
                    singleLine    = true
                )
                Text(
                    text  = AppStrings.get("med.custom.category", lang),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MedicationCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = cat == category,
                            onClick  = { category = cat },
                            label    = {
                                Text(
                                    "${cat.icon} ${cat.label(lang)}",
                                    style    = MaterialTheme.typography.labelSmall,
                                    fontSize = 11.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = medicationCategoryColor(cat).copy(alpha = 0.18f),
                                selectedLabelColor     = medicationCategoryColor(cat)
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        MedicationRecord(
                            name     = name.trim(),
                            dosage   = dosage.trim(),
                            category = category,
                            icon     = category.icon,
                            isCustom = true
                        )
                    )
                },
                enabled = name.isNotBlank()
            ) { Text(AppStrings.get("action.add", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}
