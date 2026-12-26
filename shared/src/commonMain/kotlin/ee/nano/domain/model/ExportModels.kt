package ee.nano.domain.model

data class PersonExportBlock(
    val displayName: String,
    val symptomDates: Set<String> = emptySet(),
    val symptomSeverityByDate: Map<String, Int> = emptyMap(),
    val markedDayDates: Set<String> = emptySet(),
    val symptomsByDate: Map<String, List<String>> = emptyMap(),
    val allergensByDate: Map<String, List<AllergenEvent>> = emptyMap(),
    val quickMarksByDate: Map<String, List<String>> = emptyMap(),
    val medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    val medicationTakenLogs: List<MedicationTakenFact> = emptyList(),
    val stationIdsByDate: Map<String, Set<Int>> = emptyMap(),
    val dayMarkNotesByDate: Map<String, String> = emptyMap()
) {
    val dates: Set<String> = symptomDates +
        symptomSeverityByDate.keys +
        markedDayDates +
        dayMarkNotesByDate.keys +
        symptomsByDate.keys +
        allergensByDate.keys +
        quickMarksByDate.keys +
        medicationPeriods.flatMap { listOfNotNull(it.startDate, it.endDate) } +
        medicationTakenLogs.map { it.date } +
        stationIdsByDate.keys

    val medicationTakenByDate: Map<String, List<MedicationTakenFact>> = medicationTakenLogs.groupBy { it.date }

    fun hasAllergensOn(dates: Collection<String>): Boolean = dates.any { !allergensByDate[it].isNullOrEmpty() }
}

data class MedicationTakenFact(
    val date: String,
    val medicationName: String,
    val takenByUid: String? = null,
    val isCustom: Boolean
)
