package ee.nano.ui.analysis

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
