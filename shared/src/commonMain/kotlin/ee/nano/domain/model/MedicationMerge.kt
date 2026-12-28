package ee.nano.domain.model

data class MedicationLayer(
    val entries: List<MedicationEntry> = emptyList(),
    val records: List<MedicationRecord> = emptyList()
)

fun mergeMedicationLayers(local: MedicationLayer, vararg synced: MedicationLayer): MedicationLayer {
    val records = local.records.toMutableList()
    val entries = local.entries.toMutableList()
    val recordIds = records.mapTo(HashSet()) { it.id }
    val recordIdByName = HashMap<String, Long>()
    records.forEach { if (it.name !in recordIdByName) recordIdByName[it.name] = it.id }
    val entryKeys = HashSet<Long>()
    entries.forEach {
        entryKeys += it.id
        it.remoteId?.let(entryKeys::add)
    }

    synced.forEach { layer ->
        val idMap = HashMap<Long, Long>()
        layer.records.forEach { record ->
            when {
                record.id in recordIds -> Unit
                recordIdByName[record.name] != null -> idMap[record.id] = recordIdByName.getValue(record.name)
                else -> {
                    records += record
                    recordIds += record.id
                    recordIdByName[record.name] = record.id
                }
            }
        }
        layer.entries.forEach { entry ->
            if (entry.id in entryKeys || entry.remoteId?.let { it in entryKeys } == true) return@forEach
            entries += idMap[entry.medicationId]?.let { entry.copy(medicationId = it) } ?: entry
            entryKeys += entry.id
            entry.remoteId?.let(entryKeys::add)
        }
    }
    return MedicationLayer(entries, records)
}
