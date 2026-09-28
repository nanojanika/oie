package ee.nano.ui.diary

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MedicationCatalogSection(
    medications: List<MedicationRecord>,
    onAdd: (MedicationRecord) -> Unit,
    onUpdate: (MedicationRecord) -> Unit,
    onDelete: (MedicationRecord) -> Unit,
    readOnly: Boolean = false
) {
    val lang        = LocalAppLanguage.current

    var showAddMedDialog  by rememberSaveable { mutableStateOf(false) }
    var editingMedRecord  by remember { mutableStateOf<MedicationRecord?>(null) }
    var deletingMedRecord by remember { mutableStateOf<MedicationRecord?>(null) }
    LaunchedEffect(readOnly) {
        if (readOnly) {
            showAddMedDialog = false
            editingMedRecord = null
            deletingMedRecord = null
        }
    }

    Column(
        modifier            = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider()

        Text(
            text       = AppStrings.get("catalog.medications_section", lang),
            style      = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f)
        )

        if (medications.isEmpty()) {
            Text(
                text  = AppStrings.get("catalog.no_medications", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                medications.forEach { med ->
                    MedicationCatalogItem(
                        record   = med,
                        onEdit   = { editingMedRecord = med },
                        onDelete = { deletingMedRecord = med },
                        readOnly = readOnly
                    )
                }
            }
        }

        if (!readOnly) {
            OutlinedButton(
                onClick  = { showAddMedDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(AppStrings.get("catalog.add_medication", lang))
            }
        }
    }

    if (showAddMedDialog) {
        MedicationCatalogEditDialog(
            initial   = null,
            onSave    = { record ->
                onAdd(record)
                showAddMedDialog = false
            },
            onDismiss = { showAddMedDialog = false }
        )
    }

    editingMedRecord?.let { record ->
        MedicationCatalogEditDialog(
            initial   = record,
            onSave    = { updated ->
                onUpdate(updated)
                editingMedRecord = null
            },
            onDismiss = { editingMedRecord = null }
        )
    }

    deletingMedRecord?.let { record ->
        AlertDialog(
            onDismissRequest = { deletingMedRecord = null },
            title            = { Text(AppStrings.get("catalog.delete_med_title", lang)) },
            text             = { Text(AppStrings.get("catalog.delete_med_body", lang)) },
            confirmButton    = {
                Button(
                    onClick = {
                        onDelete(record)
                        deletingMedRecord = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                TextButton(onClick = { deletingMedRecord = null }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }
}

private val AllergySymptomIconOptions = listOf(
    "🤧", "👃", "😢", "👁", "🗣", "😮", "😤", "🤕",
    "😴", "🔴", "🔥", "🩸", "🌡️", "🌿", "💨", "⭐"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SymptomCatalogSection(
    symptoms: List<SymptomRecord>,
    onAdd: (String, String) -> Unit,
    onUpdate: (SymptomRecord) -> Unit,
    onDelete: (SymptomRecord) -> Unit,
    readOnly: Boolean = false
) {
    val lang     = LocalAppLanguage.current
    val suggestedSymptomIcon = remember(symptoms) {
        val usedIcons = symptoms.map { it.icon }.toSet()
        AllergySymptomIconOptions.firstOrNull { it !in usedIcons }
            ?: AllergySymptomIconOptions[symptoms.count { it.isCustom } % AllergySymptomIconOptions.size]
    }

    var showAddSymDialog  by rememberSaveable { mutableStateOf(false) }
    var editingSymRecord  by remember { mutableStateOf<SymptomRecord?>(null) }
    var deletingSymRecord by remember { mutableStateOf<SymptomRecord?>(null) }
    LaunchedEffect(readOnly) {
        if (readOnly) {
            showAddSymDialog = false
            editingSymRecord = null
            deletingSymRecord = null
        }
    }

    Column(
        modifier            = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider()

        Text(
            text       = AppStrings.get("catalog.symptoms_section", lang),
            style      = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f)
        )

        if (symptoms.isEmpty()) {
            Text(
                text  = AppStrings.get("catalog.no_symptoms", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                symptoms.forEach { sym ->
                    SymptomCatalogItem(
                        record   = sym,
                        onEdit   = { editingSymRecord = sym },
                        onDelete = { deletingSymRecord = sym },
                        readOnly = readOnly
                    )
                }
            }
        }

        if (!readOnly) {
            OutlinedButton(
                onClick  = { showAddSymDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(AppStrings.get("catalog.add_symptom", lang))
            }
        }
    }

    if (showAddSymDialog) {
        SymptomCatalogEditDialog(
            initial       = null,
            suggestedIcon = suggestedSymptomIcon,
            onSave        = { nameEt, icon ->
                onAdd(nameEt, icon)
                showAddSymDialog = false
            },
            onDismiss     = { showAddSymDialog = false }
        )
    }

    editingSymRecord?.let { record ->
        SymptomCatalogEditDialog(
            initial   = record,
            onSave    = { nameEt, icon ->
                onUpdate(record.copy(nameEt = nameEt, icon = icon))
                editingSymRecord = null
            },
            onDismiss = { editingSymRecord = null }
        )
    }

    deletingSymRecord?.let { record ->
        AlertDialog(
            onDismissRequest = { deletingSymRecord = null },
            title            = { Text(AppStrings.get("catalog.delete_sym_title", lang)) },
            text             = { Text(AppStrings.get("catalog.delete_sym_body", lang)) },
            confirmButton    = {
                Button(
                    onClick = {
                        onDelete(record)
                        deletingSymRecord = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                TextButton(onClick = { deletingSymRecord = null }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }
}

@Composable
internal fun MedicationCatalogItem(
    record:   MedicationRecord,
    onEdit:   () -> Unit,
    onDelete: () -> Unit,
    readOnly: Boolean = false
) {
    val lang  = LocalAppLanguage.current
    val color = medicationCategoryColor(record.category, record.name)
    val displayName = AppStrings.translateMedicationName(record.name, lang, record.isCustom)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(color)
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text      = "${record.icon.ifEmpty { record.category.icon }} $displayName",
                    style     = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                if (record.dosage.isNotBlank()) {
                    Text(
                        text  = record.dosage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                }
                Text(
                    text  = record.category.label(lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = color.copy(alpha = 0.80f),
                    fontSize = 10.sp
                )
            }

            if (!record.isCustom) {
                Text(
                    text     = AppStrings.get("catalog.predefined", lang),
                    style    = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                )
            }

            if (!readOnly) IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = AppStrings.get("catalog.edit_medication", lang),
                    modifier = Modifier.size(16.dp),
                    tint     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }

            if (record.isCustom && !readOnly) {
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = AppStrings.get("action.delete", lang),
                        modifier = Modifier.size(16.dp),
                        tint     = MaterialTheme.colorScheme.error.copy(alpha = 0.75f)
                    )
                }
            }
        }
    }
}

@Composable
internal fun SymptomCatalogItem(
    record:   SymptomRecord,
    onEdit:   () -> Unit,
    onDelete: () -> Unit,
    readOnly: Boolean = false
) {
    val lang = LocalAppLanguage.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text  = record.icon,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text     = AppStrings.translateSymptomName(record.nameEt, lang),
                style    = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )

            if (!record.isCustom) {
                Text(
                    text     = AppStrings.get("catalog.predefined", lang),
                    style    = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                )
            }

            if (record.isCustom && !readOnly) {
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = AppStrings.get("catalog.edit_symptom", lang),
                        modifier = Modifier.size(16.dp),
                        tint     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                }
            }

            if (record.isCustom && !readOnly) {
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = AppStrings.get("action.delete", lang),
                        modifier = Modifier.size(16.dp),
                        tint     = MaterialTheme.colorScheme.error.copy(alpha = 0.75f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MedicationCatalogEditDialog(
    initial:   MedicationRecord?,
    onSave:    (MedicationRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val lang     = LocalAppLanguage.current
    val isEdit   = initial != null
    var name     by remember { mutableStateOf(initial?.name ?: "") }
    var dosage   by remember { mutableStateOf(initial?.dosage ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: MedicationCategory.ANTIHISTAMINE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isEdit) AppStrings.get("catalog.edit_medication", lang)
                else        AppStrings.get("med.custom.title", lang)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value         = name,
                    onValueChange = { name = it },
                    label         = { Text(AppStrings.get("med.custom.name_label", lang)) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value         = dosage,
                    onValueChange = { dosage = it },
                    label         = { Text(AppStrings.get("med.custom.dosage_label", lang)) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
                Text(
                    text  = AppStrings.get("med.custom.category", lang),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MedicationCategory.values().forEach { cat ->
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
                onClick  = {
                    if (name.isNotBlank()) {
                        val record = if (initial != null) {
                            initial.copy(
                                name     = name.trim(),
                                dosage   = dosage.trim(),
                                category = category,
                                icon     = category.icon
                            )
                        } else {
                            MedicationRecord(
                                name     = name.trim(),
                                dosage   = dosage.trim(),
                                category = category,
                                icon     = category.icon,
                                isCustom = true
                            )
                        }
                        onSave(record)
                    }
                },
                enabled = name.isNotBlank()
            ) { Text(AppStrings.get("action.save", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SymptomCatalogEditDialog(
    initial:       SymptomRecord?,
    suggestedIcon: String = "🌿",
    onSave:        (nameEt: String, icon: String) -> Unit,
    onDismiss:     () -> Unit
) {
    val lang   = LocalAppLanguage.current
    val isEdit = initial != null
    var name   by remember { mutableStateOf(initial?.nameEt ?: "") }
    var icon   by remember(initial, suggestedIcon) { mutableStateOf(initial?.icon ?: suggestedIcon) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isEdit) AppStrings.get("catalog.edit_symptom", lang)
                else        AppStrings.get("symptom.dialog_title", lang)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value         = name,
                    onValueChange = { name = it },
                    label         = { Text(AppStrings.get("symptom.name_label", lang)) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value         = icon,
                    onValueChange = { icon = it },
                    label         = { Text(AppStrings.get("symptom.icon_input", lang)) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
                Text(
                    text  = AppStrings.get("symptom.choose_emoji", lang),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement   = Arrangement.spacedBy(6.dp)
                ) {
                    AllergySymptomIconOptions.forEach { option ->
                        FilterChip(
                            selected = icon == option,
                            onClick  = { icon = option },
                            label    = { Text(option, fontSize = 18.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick  = {
                    if (name.isNotBlank()) {
                        onSave(name.trim(), icon.trim().ifEmpty { suggestedIcon })
                    }
                },
                enabled = name.isNotBlank()
            ) { Text(AppStrings.get("action.save", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}
