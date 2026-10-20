package ee.nano.domain.model

data class DiaryEntryWithDetails(
    val entry: DiaryEntry,
    val symptoms: List<DiarySymptom>,
    val allergens: List<AllergenEntry>,
    val symptomRecords: List<SymptomRecord> = emptyList()
)
