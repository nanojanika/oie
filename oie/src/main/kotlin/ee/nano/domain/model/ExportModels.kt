package ee.nano.domain.model

data class PersonExportBlock(
    val displayName: String,
    val symptomMarkedDates: Set<String> = emptySet(),
    val symptomSeverityByDate: Map<String, Int> = emptyMap(),
    val enesetunneMarkedDates: Set<String> = emptySet(),
    val symptomsByDate: Map<String, List<String>> = emptyMap(),
    val allergensByDate: Map<String, List<AllergenEvent>> = emptyMap(),
    val quickMarksByDate: Map<String, List<String>> = emptyMap(),
    val medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    val medicationTakenLogs: List<MedicationTakenFact> = emptyList(),
    val stationIdsByDate: Map<String, Set<Int>> = emptyMap()
) {
    val dates: Set<String> = symptomMarkedDates +
        symptomSeverityByDate.keys +
        enesetunneMarkedDates +
        symptomsByDate.keys +
        allergensByDate.keys +
        quickMarksByDate.keys +
        medicationPeriods.flatMap { listOfNotNull(it.startDate, it.endDate) } +
        medicationTakenLogs.map { it.date } +
        stationIdsByDate.keys
}

data class MedicationTakenFact(
    val date: String,
    val medicationName: String,
    val takenByUid: String? = null
)
