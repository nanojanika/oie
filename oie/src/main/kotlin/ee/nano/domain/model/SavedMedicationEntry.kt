package ee.nano.domain.model

data class SavedMedicationEntry(val entry: MedicationEntry, val replaced: MedicationEntry?)
