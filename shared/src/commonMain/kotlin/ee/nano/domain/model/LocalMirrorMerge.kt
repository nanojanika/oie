package ee.nano.domain.model

internal fun <T, K> mergeLocalAndMirror(
    local: List<T>,
    mirror: List<T>,
    id: (T) -> K,
    updatedAt: (T) -> Long? = { null }
): List<T> {
    val mirrorById = LinkedHashMap<K, T>()
    mirror.forEach {
        val key = id(it)
        if (key !in mirrorById) mirrorById[key] = it
    }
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

internal fun Long.knownStamp(): Long? = takeIf { it > 0 }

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
    val records = mergeLocalAndMirror(local.records, mirror.records, id = { it.id }, updatedAt = { it.updatedAt.knownStamp() })
    val entries = mergeLocalAndMirror(local.entries, mirror.entries, id = { it.canonicalId }, updatedAt = { it.updatedAt.knownStamp() })
    val localRecordIds = local.records.mapTo(HashSet()) { it.id }
    val (known, mirrorOnly) = records.partition { it.id in localRecordIds }
    val resolved = mergeMedicationLayers(
        MedicationLayer(records = known),
        MedicationLayer(entries = entries, records = mirrorOnly)
    ).let { layer ->
        val recordIds = layer.records.mapTo(HashSet()) { it.id }
        val localByCanonical = local.entries.associateBy { it.canonicalId }
        layer.copy(
            entries = layer.entries.map { entry ->
                val fallback = localByCanonical[entry.canonicalId]?.medicationId
                if (entry.medicationId !in recordIds && fallback != null && fallback in recordIds) entry.copy(medicationId = fallback) else entry
            }
        )
    }

    val localCanonicalById = local.entries.associate { it.id to it.canonicalId }
    val logs = mergeLocalAndMirror(
        localLogs.map { log -> log.copy(medicationEntryId = localCanonicalById[log.medicationEntryId] ?: log.medicationEntryId) },
        mirrorLogs,
        id = { it.medicationEntryId to it.date },
        updatedAt = { it.updatedAt.knownStamp() }
    )
    return resolved to logs
}

private val MedicationEntry.canonicalId: Long get() = remoteId ?: id
