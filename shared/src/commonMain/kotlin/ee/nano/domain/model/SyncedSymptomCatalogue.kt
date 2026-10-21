package ee.nano.domain.model


internal data class PlacedSymptoms(val symptoms: List<DiarySymptom>, val records: List<SymptomRecord>)

internal class SyncedSymptomCatalogue(
    localCatalogue: List<SymptomRecord>,
    firstSyntheticId: Long
) {
    private val records = localCatalogue.toMutableList()
    private val predefinedIds = localCatalogue.filterNot { it.isCustom }.mapTo(HashSet()) { it.id }
    private val localById = localCatalogue.associateBy { it.id }
    private val localLoaded = localCatalogue.isNotEmpty()
    private val idByNameAndKind = mutableMapOf<Pair<String, Boolean>, Long>()
    private val idByName = mutableMapOf<String, Long>()
    private var nextSyntheticId = firstSyntheticId

    private val added = mutableListOf<SymptomRecord>()

    val addedRecords: List<SymptomRecord> get() = added.toList()

    val all: List<SymptomRecord> get() = records.toList()

    init {
        localCatalogue.forEach { remember(it) }
    }

    private fun remember(record: SymptomRecord) {
        val name = record.nameEt.trim()
        if (name.isEmpty()) return
        val nameAndKind = name to record.isCustom
        if (nameAndKind !in idByNameAndKind) idByNameAndKind[nameAndKind] = record.id
        if (name !in idByName) idByName[name] = record.id
    }

    fun idOf(record: SymptomRecord?, syncedId: Long): Long {
        val name = record?.nameEt?.trim().orEmpty()
        if (record == null || name.isEmpty()) {
            if (!localLoaded || syncedId in predefinedIds) return syncedId
            return idOf(unknownRecord(syncedId), syncedId)
        }
        localById[syncedId]?.takeIf { it.nameEt.trim() == name && it.isCustom == record.isCustom }?.let { return it.id }
        idByNameAndKind[name to record.isCustom]?.let { return it }
        idByName[name]?.let { return it }
        while (records.any { it.id == nextSyntheticId }) nextSyntheticId--
        val added = record.copy(id = nextSyntheticId--)
        records += added
        this.added += added
        remember(added)
        return added.id
    }

    fun symptomsOf(detail: DiaryEntryWithDetails): List<DiarySymptom> {
        val recordsById = detail.symptomRecords.associateBy { it.id }
        return detail.symptoms.map { it.copy(symptomId = idOf(recordsById[it.symptomId], it.symptomId)) }
    }

    fun place(details: List<DiaryEntryWithDetails>): PlacedSymptoms {
        val symptoms = details.flatMap(::symptomsOf)
        return PlacedSymptoms(symptoms, all)
    }

    fun symptomsByDate(details: List<DiaryEntryWithDetails>): Map<String, List<DiarySymptom>> =
        details
            .flatMap { detail -> symptomsOf(detail).map { detail.entry.date to it } }
            .groupBy({ it.first }, { it.second })

    companion object {
        const val ANALYSIS_FIRST_SYNTHETIC_ID = MARKED_DAY_SYMPTOM_ID - 1

        const val UNKNOWN_SYMPTOM_NAME_ET = "Tundmatu sümptom"
        private const val UNKNOWN_SYMPTOM_ICON = "❔"

        private fun unknownRecord(syncedId: Long) =
            SymptomRecord(id = syncedId, nameEt = UNKNOWN_SYMPTOM_NAME_ET, icon = UNKNOWN_SYMPTOM_ICON, isCustom = true)
    }
}
