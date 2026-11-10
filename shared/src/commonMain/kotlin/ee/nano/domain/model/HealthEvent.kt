package ee.nano.domain.model

import ee.nano.domain.enum.AllergenCategory

data class AllergenEvent(
    val name: String,
    val severity: Int,
    val category: AllergenCategory = AllergenCategory.OTHER
)

data class HealthEvent(
    val date: String,
    val hasMarkedDay: Boolean = false,
    val symptomSeverity: Int? = null,
    val symptomIds: List<Long> = emptyList(),
    val allergens: List<AllergenEvent> = emptyList()
) {
    val hasSymptomEvent: Boolean get() = hasMarkedDay || symptomSeverity != null || symptomIds.isNotEmpty()
    val hasAllergenEvent: Boolean get() = allergens.isNotEmpty()
}

object HealthEventAggregator {
    fun build(
        markedDayDates: Set<String>,
        symptomSeverityByDate: Map<String, Int>,
        allergensByDate: Map<String, List<AllergenEvent>>,
        symptomIdsByDate: Map<String, List<Long>> = emptyMap()
    ): Map<String, HealthEvent> {
        val dates = markedDayDates + symptomSeverityByDate.keys + allergensByDate.keys + symptomIdsByDate.keys
        return dates.associateWith { date ->
            HealthEvent(
                date = date,
                hasMarkedDay = date in markedDayDates,
                symptomSeverity = symptomSeverityByDate[date],
                symptomIds = symptomIdsByDate[date].orEmpty(),
                allergens = allergensByDate[date].orEmpty()
            )
        }
    }
}
