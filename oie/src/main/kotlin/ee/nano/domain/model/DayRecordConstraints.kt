package ee.nano.domain.model

object DayRecordConstraints {
    const val ONE_SELF_ENTRY_PER_DATE = "one self diary entry per date"

    const val ONE_SELF_MARK_PER_DATE = "one self symptom mark per date"

    fun isOneEntryPerDateViolation(e: Throwable): Boolean {
        val message = e.message.orEmpty()
        return ONE_SELF_ENTRY_PER_DATE in message || "UNIQUE constraint failed: diary_entries" in message
    }

    fun isOneMarkPerDateViolation(e: Throwable): Boolean = e.message?.contains(ONE_SELF_MARK_PER_DATE) == true

    fun requireOwnRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>) {
        require(symptoms.all { it.diaryEntryId == entry.id } && allergens.all { it.diaryEntryId == entry.id }) {
            "every row must belong to entry ${entry.id}"
        }
    }
}
