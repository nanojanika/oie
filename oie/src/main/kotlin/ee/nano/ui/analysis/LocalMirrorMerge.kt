package ee.nano.ui.analysis

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.mergeMedicationLayers

internal fun <T, K> mergeLocalAndMirror(
    local: List<T>,
    mirror: List<T>,
    id: (T) -> K,
    updatedAt: (T) -> Long? = { null }
): List<T> {
    val mirrorById = LinkedHashMap<K, T>()
    mirror.forEach { mirrorById.putIfAbsent(id(it), it) }
    val localIds = HashSet<K>()
    val merged = ArrayList<T>(local.size + mirrorById.size)
    for (row in local) {
        val key = id(row)
        if (!localIds.add(key)) continue
        val remote = mirrorById[key]
        merged += if (remote == null) row else newerOf(row, remote, updatedAt)
    }
    mirrorById.forEach { (key, row) -> if (key !in localIds) merged += row }
    return merged
}

private fun <T> newerOf(local: T, mirror: T, updatedAt: (T) -> Long?): T {
    val localStamp = updatedAt(local) ?: return mirror
    val mirrorStamp = updatedAt(mirror) ?: return mirror
    return if (localStamp > mirrorStamp) local else mirror
}

internal fun mergeLocalAndMirrorMedication(
    local: MedicationLayer,
    localLogs: List<MedicationTakenLog>,
    mirror: MedicationLayer,
    mirrorLogs: List<MedicationTakenLog>
): Pair<MedicationLayer, List<MedicationTakenLog>> {
    val records = mergeLocalAndMirror(local.records, mirror.records, id = { it.id })
    val entries = mergeLocalAndMirror(local.entries, mirror.entries, id = { it.canonicalId })
    val localRecordIds = local.records.mapTo(HashSet()) { it.id }
    val (known, mirrorOnly) = records.partition { it.id in localRecordIds }
    val resolved = mergeMedicationLayers(
        MedicationLayer(records = known),
        MedicationLayer(entries = entries, records = mirrorOnly)
    ).let { layer ->
        val recordIds = layer.records.mapTo(HashSet()) { it.id }
        val localByCanonical = local.entries.associateBy { it.canonicalId }
        layer.copy(entries = layer.entries.map { entry ->
            val fallback = localByCanonical[entry.canonicalId]?.medicationId
            if (entry.medicationId !in recordIds && fallback != null && fallback in recordIds) entry.copy(medicationId = fallback) else entry
        })
    }

    val localCanonicalById = local.entries.associate { it.id to it.canonicalId }
    val logs = mergeLocalAndMirror(
        localLogs.map { log -> log.copy(medicationEntryId = localCanonicalById[log.medicationEntryId] ?: log.medicationEntryId) },
        mirrorLogs,
        id = { it.medicationEntryId to it.date }
    )
    return resolved to logs
}

private val MedicationEntry.canonicalId: Long get() = remoteId ?: id
