package ee.nano.ui.diary

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.ui.theme.Spacing

private val sampleSymptoms = listOf(
    SymptomRecord(id = 1, nameEt = "Nohu", icon = "🤧"),
    SymptomRecord(id = 2, nameEt = "Silmade sügelus", icon = "👁️"),
    SymptomRecord(id = 3, nameEt = "Köha", icon = "😮‍💨"),
    SymptomRecord(id = 4, nameEt = "Peavalu pärast õues käimist", icon = "🤕", isCustom = true)
)

private val sampleMedications = listOf(
    MedicationRecord(id = 1, name = "Tsetirisiin", dosage = "10 mg", createdAt = 0L),
    MedicationRecord(
        id = 2, name = "Ninasprei", dosage = "2 pihustust hommikul", category = MedicationCategory.CORTICOSTEROID, isCustom = true, createdAt = 0L
    )
)

@PreviewLightDark
@Composable
private fun AddCustomMedicationDialogPreview() {
    PollenPreviewTheme {
        AddCustomMedicationDialog(onSave = {}, onDismiss = {})
    }
}

@PreviewLightDark
@Composable
private fun SymptomMarkNoteDialogPreview() {
    PollenPreviewTheme {
        SymptomMarkNoteDialog(
            date = "2026-05-04",
            text = "Õhtul hullem",
            existingLocalMark = SymptomMark(id = 1, date = "2026-05-04", notes = "Õhtul hullem", createdAt = 0L),
            existingRemoteMark = null,
            isChildContext = false,
            stationId = PollenStation.DEFAULT.id,
            onStationChange = {},
            onTextChange = {},
            onSave = {},
            onDelete = {},
            onDismiss = {}
        )
    }
}

@PreviewLightDark
@Composable
private fun QuickMarkPickerPreview() {
    PollenPreviewTheme {
        QuickMarkPicker(
            customIcons = listOf(CustomIcon(id = 1, icon = "🌿"), CustomIcon(id = 2, icon = "🐈")),
            onAddCustomIcon = {},
            onPick = { _, _, _ -> },
            onDismiss = {},
            startHour = { SAMPLE_HOUR }
        )
    }
}

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@Composable
private fun SymptomPickerPreview() {
    PollenPreviewTheme {
        SymptomPicker(
            allSymptoms = sampleSymptoms,
            selectedSymptoms = mapOf(1L to SAMPLE_SEVERITY, 4L to null),
            onToggle = { _, _ -> },
            onAddCustom = { _, _ -> },
            onEditCustom = {},
            onDeleteCustom = {},
            modifier = Modifier.padding(Spacing.lg)
        )
    }
}

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@Composable
private fun MedicationCatalogSectionPreview() {
    PollenPreviewTheme {
        MedicationCatalogSection(
            medications = sampleMedications,
            onAdd = {},
            onUpdate = {},
            onDelete = {},
            modifier = Modifier.padding(Spacing.lg)
        )
    }
}

@PreviewLightDark
@Composable
private fun SymptomCatalogSectionPreview() {
    PollenPreviewTheme {
        SymptomCatalogSection(
            symptoms = sampleSymptoms,
            onAdd = { _, _ -> },
            onUpdate = {},
            onDelete = {},
            modifier = Modifier.padding(Spacing.lg)
        )
    }
}

private const val SAMPLE_HOUR = 9
private const val SAMPLE_SEVERITY = 3
