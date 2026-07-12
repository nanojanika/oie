package ee.nano.domain.model

data class AllergenEvent(
    val name: String,
    val severity: Int
)

data class HealthEvent(
    val date: String,
    val hasQuickMark: Boolean = false,
    val symptomSeverity: Int? = null,
    val symptoms: List<String> = emptyList(),
    val allergens: List<AllergenEvent> = emptyList()
) {
    val hasSymptomEvent: Boolean get() = hasQuickMark || symptomSeverity != null || symptoms.isNotEmpty()
    val hasAllergenEvent: Boolean get() = allergens.isNotEmpty()
}

object HealthEventAggregator {
    fun build(
        quickMarkDates: Set<String>,
        symptomSeverityByDate: Map<String, Int>,
        allergensByDate: Map<String, List<AllergenEvent>>,
        symptomsByDate: Map<String, List<String>> = emptyMap()
    ): Map<String, HealthEvent> {
        val dates = quickMarkDates + symptomSeverityByDate.keys + allergensByDate.keys + symptomsByDate.keys
        return dates.associateWith { date ->
            HealthEvent(
                date = date,
                hasQuickMark = date in quickMarkDates,
                symptomSeverity = symptomSeverityByDate[date],
                symptoms = symptomsByDate[date].orEmpty(),
                allergens = allergensByDate[date].orEmpty()
            )
        }
    }
}
