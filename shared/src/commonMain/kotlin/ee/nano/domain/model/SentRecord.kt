package ee.nano.domain.model

sealed interface SentRecord {
    data class Quick(val mark: QuickMark) : SentRecord
    data class Symptom(val mark: SymptomMark) : SentRecord
    data class Diary(val entry: DiaryEntry, val symptoms: List<DiarySymptom>, val allergens: List<AllergenEntry>) : SentRecord
    data class Record(val record: MedicationRecord) : SentRecord
    data class Course(val entry: MedicationEntry) : SentRecord

    data class TakenFact(val canonicalEntryId: Long, val date: String) : SentRecord
}
