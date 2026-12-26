package ee.nano.ui.diary

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationCategory.ANTIHISTAMINE
import ee.nano.domain.model.MedicationRecord
import ee.nano.ui.common.TextInputKind
import ee.nano.ui.common.rememberDoneClearsFocus
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.enumOrNull
import ee.nano.ui.common.outlinedFilterChipBorder

@Composable
fun AddCustomMedicationDialog(
    onSave:    (MedicationRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val lang = LocalAppLanguage.current
    var name     by rememberSaveable { mutableStateOf("") }
    var dosage   by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable(
        saver = Saver(
            save = { state: MutableState<MedicationCategory> -> state.value.name },
            restore = { name: String ->
                mutableStateOf(
                    enumOrNull<MedicationCategory>(name) ?: ANTIHISTAMINE
                )
            }
        )
    ) { mutableStateOf(ANTIHISTAMINE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title  = { Text(AppStrings.get("med.custom.title", lang)) },
        text   = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value         = name,
                    onValueChange = { name = it },
                    keyboardOptions = TextInputKind.ITEM_NAME.keyboardOptions,
                    label         = { Text(AppStrings.get("med.custom.name_label", lang)) },
                    modifier      = Modifier.fillMaxWidth().testTag("custom-medication-name"),
                    singleLine    = true
                )
                OutlinedTextField(
                    value         = dosage,
                    onValueChange = { dosage = it },
                    keyboardOptions = TextInputKind.DOSAGE.keyboardOptions,
                    keyboardActions = rememberDoneClearsFocus(),
                    label         = { Text(AppStrings.get("med.custom.dosage_label", lang)) },
                    modifier      = Modifier.fillMaxWidth().testTag("custom-medication-dosage"),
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
                            border = outlinedFilterChipBorder(selected = cat == category),
                            onClick  = { category = cat },
                            modifier = Modifier.testTag("custom-medication-category-${cat.name}"),
                            label    = {
                                Text(
                                    "${cat.icon} ${cat.label(lang)}",
                                    style    = MaterialTheme.typography.labelSmall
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
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("custom-medication-save"),
                shape = MaterialTheme.shapes.small
            ) { Text(AppStrings.get("action.add", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}
