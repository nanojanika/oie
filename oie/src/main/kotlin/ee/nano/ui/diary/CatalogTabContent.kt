package ee.nano.ui.diary

import ee.nano.ui.common.ClearWhenTurnedReadOnly
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.common.enumStateSaver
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.labelExtraSmall
import ee.nano.ui.theme.labelTiny
import ee.nano.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MedicationCatalogSection(
    medications: List<MedicationRecord>,
    onAdd: (MedicationRecord) -> Unit,
    onUpdate: (MedicationRecord) -> Unit,
    onDelete: (MedicationRecord) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false
) {
    val lang        = LocalAppLanguage.current

    var showAddMedDialog  by rememberSaveable { mutableStateOf(false) }
    var editingMedId  by rememberSaveable { mutableStateOf<Long?>(null) }
    var deletingMedId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editingMedRecord  = editingMedId?.let { id -> medications.firstOrNull { it.id == id } }
    val deletingMedRecord = deletingMedId?.let { id -> medications.firstOrNull { it.id == id } }
    ClearWhenTurnedReadOnly(readOnly) {
        showAddMedDialog = false
        editingMedId = null
        deletingMedId = null
    }

    Column(
        modifier            = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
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
                        onEdit   = { editingMedId = med.id },
                        onDelete = { deletingMedId = med.id },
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

    if (showAddMedDialog && !readOnly) {
        MedicationCatalogEditDialog(
            initial   = null,
            onSave    = { record ->
                onAdd(record)
                showAddMedDialog = false
            },
            onDismiss = { showAddMedDialog = false }
        )
    }

    editingMedRecord?.takeIf { !readOnly }?.let { record ->
        key(record.id) {
            MedicationCatalogEditDialog(
                initial   = record,
                onSave    = { updated ->
                    onUpdate(updated)
                    editingMedId = null
                },
                onDismiss = { editingMedId = null }
            )
        }
    }

    deletingMedRecord?.takeIf { !readOnly }?.let { record ->
        AlertDialog(
            onDismissRequest = { deletingMedId = null },
            title            = { Text(AppStrings.get("catalog.delete_med_title", lang)) },
            text             = { Text(AppStrings.get("catalog.delete_med_body", lang)) },
            confirmButton    = {
                Button(
                    onClick = {
                        onDelete(record)
                        deletingMedId = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                TextButton(onClick = { deletingMedId = null }) {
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
    modifier: Modifier = Modifier,
    readOnly: Boolean = false
) {
    val lang     = LocalAppLanguage.current
    val suggestedSymptomIcon = remember(symptoms) {
        val usedIcons = symptoms.map { it.icon }.toSet()
        AllergySymptomIconOptions.firstOrNull { it !in usedIcons }
            ?: AllergySymptomIconOptions[symptoms.count { it.isCustom } % AllergySymptomIconOptions.size]
    }

    var showAddSymDialog  by rememberSaveable { mutableStateOf(false) }
    var editingSymId  by rememberSaveable { mutableStateOf<Long?>(null) }
    var deletingSymId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editingSymRecord  = editingSymId?.let { id -> symptoms.firstOrNull { it.id == id } }
    val deletingSymRecord = deletingSymId?.let { id -> symptoms.firstOrNull { it.id == id } }
    ClearWhenTurnedReadOnly(readOnly) {
        showAddSymDialog = false
        editingSymId = null
        deletingSymId = null
    }

    Column(
        modifier            = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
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
                        onEdit   = { editingSymId = sym.id },
                        onDelete = { deletingSymId = sym.id },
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

    if (showAddSymDialog && !readOnly) {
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

    editingSymRecord?.takeIf { !readOnly }?.let { record ->
        key(record.id) {
            SymptomCatalogEditDialog(
                initial   = record,
                onSave    = { nameEt, icon ->
                    onUpdate(record.copy(nameEt = nameEt, icon = icon))
                    editingSymId = null
                },
                onDismiss = { editingSymId = null }
            )
        }
    }

    deletingSymRecord?.takeIf { !readOnly }?.let { record ->
        AlertDialog(
            onDismissRequest = { deletingSymId = null },
            title            = { Text(AppStrings.get("catalog.delete_sym_title", lang)) },
            text             = { Text(AppStrings.get("catalog.delete_sym_body", lang)) },
            confirmButton    = {
                Button(
                    onClick = {
                        onDelete(record)
                        deletingSymId = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                TextButton(onClick = { deletingSymId = null }) {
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
    modifier: Modifier = Modifier,
    readOnly: Boolean = false
) {
    val lang  = LocalAppLanguage.current
    val color = medicationCategoryColor(record.category, record.name)
    val displayName = AppStrings.translateMedicationName(record.name, lang, record.isCustom)

    Card(
        modifier = modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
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
                    style = MaterialTheme.typography.labelExtraSmall,
                    color = color.copy(alpha = 0.80f)
                )
            }

            if (!record.isCustom) {
                Text(
                    text     = AppStrings.get("catalog.predefined", lang),
                    style    = MaterialTheme.typography.labelTiny,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                )
            }

            if (!readOnly) IconButton(onClick = onEdit) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = "${AppStrings.get("catalog.edit_medication", lang)}: $displayName",
                    modifier = Modifier.size(16.dp),
                    tint     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }

            if (record.isCustom && !readOnly) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "${AppStrings.get("action.delete", lang)}: $displayName",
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
    modifier: Modifier = Modifier,
    readOnly: Boolean = false
) {
    val lang = LocalAppLanguage.current
    val symptomName = AppStrings.translateSymptomName(record.nameEt, lang)

    Card(
        modifier = modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text  = record.icon,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text     = symptomName,
                style    = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )

            if (!record.isCustom) {
                Text(
                    text     = AppStrings.get("catalog.predefined", lang),
                    style    = MaterialTheme.typography.labelTiny,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                )
            }

            if (record.isCustom && !readOnly) {
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "${AppStrings.get("catalog.edit_symptom", lang)}: $symptomName",
                        modifier = Modifier.size(16.dp),
                        tint     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                }
            }

            if (record.isCustom && !readOnly) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "${AppStrings.get("action.delete", lang)}: $symptomName",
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
    var name     by rememberSaveable { mutableStateOf(initial?.name ?: "") }
    var dosage   by rememberSaveable { mutableStateOf(initial?.dosage ?: "") }
    var category by rememberSaveable(saver = enumStateSaver<MedicationCategory>()) {
        mutableStateOf(initial?.category ?: MedicationCategory.ANTIHISTAMINE)
    }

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
    var name   by rememberSaveable(initial) { mutableStateOf(initial?.nameEt ?: "") }
    var pickedIcon by rememberSaveable(initial) { mutableStateOf<String?>(null) }
    val icon   = pickedIcon ?: initial?.icon ?: suggestedIcon

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isEdit) AppStrings.get("catalog.edit_symptom", lang)
                else        AppStrings.get("symptom.dialog_title", lang)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                OutlinedTextField(
                    value         = name,
                    onValueChange = { name = it },
                    label         = { Text(AppStrings.get("symptom.name_label", lang)) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value         = icon,
                    onValueChange = { pickedIcon = it },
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
                            onClick  = { pickedIcon = option },
                            label    = { Text(option, fontSize = EmojiSize.Row) }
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
