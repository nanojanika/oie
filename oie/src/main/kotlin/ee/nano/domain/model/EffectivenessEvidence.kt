package ee.nano.domain.model

data class EffectivenessEvidence(
    val diaryEntries:      List<DiaryEntry>,
    val symptomMarks:      List<SymptomMark>,
    val medicationLogs:    List<MedicationTakenLog>,
    val diarySymptoms:     List<DiarySymptom>,
    val medicationEntries: List<MedicationEntry>,
    val symptomRecords:    List<SymptomRecord>,
    val medicationRecords: List<MedicationRecord>,
    val isComplete:        Boolean = true
)
