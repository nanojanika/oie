package ee.nano.sync

data class ExportSyncReadiness(
    val signedIn: Boolean = false,
    val linkedParentsSettled: Boolean = false,
    val hasLinkedParents: Boolean = false,
    val linkedChildrenLoaded: Boolean = false,
    val dependentsSettled: Boolean = false,
    val settledListenerKeys: Set<String> = emptySet()
) {
    fun isSynced(exportKey: String): Boolean {
        if (!signedIn) return true
        return when {
            exportKey == SyncTarget.Self.logLabel() ->
                linkedParentsSettled && (!hasLinkedParents || collectionsSettled(exportKey))
            exportKey.startsWith(CHILD_PREFIX) -> linkedChildrenLoaded && collectionsSettled(exportKey)
            exportKey.startsWith(DEPENDENT_PREFIX) -> dependentsSettled && collectionsSettled(exportKey)
            else -> true
        }
    }

    fun allSynced(exportKeys: Collection<String>): Boolean = exportKeys.all(::isSynced)

    private fun collectionsSettled(label: String): Boolean =
        MARK_COLLECTIONS.all { "$label:$it" in settledListenerKeys }

    private companion object {
        const val CHILD_PREFIX = "child:"
        const val DEPENDENT_PREFIX = "dependent:"
    }
}
