package ee.nano.ui.analysis

import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord

internal class SyncedSymptomCatalogue(
    localCatalogue: List<SymptomRecord>,
    firstSyntheticId: Long
) {
    private val records = localCatalogue.toMutableList()
    private val predefinedIds = localCatalogue.filterNot { it.isCustom }.mapTo(HashSet()) { it.id }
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
        idByNameAndKind.putIfAbsent(name to record.isCustom, record.id)
        idByName.putIfAbsent(name, record.id)
    }

    fun idOf(record: SymptomRecord?, syncedId: Long): Long {
        val name = record?.nameEt?.trim().orEmpty()
        if (record == null || name.isEmpty()) {
            if (!localLoaded || syncedId in predefinedIds) return syncedId
            return idOf(unknownRecord(syncedId), syncedId)
        }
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

    fun symptomsByDate(details: List<DiaryEntryWithDetails>): Map<String, List<DiarySymptom>> =
        details
            .flatMap { detail -> symptomsOf(detail).map { detail.entry.date to it } }
            .groupBy({ it.first }, { it.second })

    companion object {
        const val ANALYSIS_FIRST_SYNTHETIC_ID = -2L

        const val UNKNOWN_SYMPTOM_NAME_ET = "Tundmatu sümptom"
        private const val UNKNOWN_SYMPTOM_ICON = "❔"

        private fun unknownRecord(syncedId: Long) =
            SymptomRecord(id = syncedId, nameEt = UNKNOWN_SYMPTOM_NAME_ET, icon = UNKNOWN_SYMPTOM_ICON, isCustom = true)
    }
}
