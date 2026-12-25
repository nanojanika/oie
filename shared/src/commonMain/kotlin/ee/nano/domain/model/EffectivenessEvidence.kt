package ee.nano.domain.model

data class EffectivenessEvidence(
    val diaryEntries:      List<DiaryEntry>,
    val symptomMarks:      List<SymptomMark>,
    val diarySymptoms:     List<DiarySymptom>,
    val medicationEntries: List<MedicationEntry>,
    val symptomRecords:    List<SymptomRecord>,
    val medicationRecords: List<MedicationRecord>,
    val isComplete:        Boolean = true,
    val localSymptomIds:   Map<Long, Long> = emptyMap()
)
