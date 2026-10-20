package ee.nano.sync

enum class OwnDataState { LOADING, FAILED, READY }

data class AccountDeletionReadiness(
    val signedIn: Boolean = false,
    val linkedParentsSettled: Boolean = false,
    val linkedParentsLoaded: Boolean = false,
    val hasLinkedParents: Boolean = false,
    val settledListenerKeys: Set<String> = emptySet(),
    val failedListenerKeys: Set<String> = emptySet()
) {
    val state: OwnDataState
        get() {
            if (!signedIn) return OwnDataState.READY
            if (!linkedParentsSettled) return OwnDataState.LOADING
            if (!linkedParentsLoaded) return OwnDataState.FAILED
            if (!hasLinkedParents) return OwnDataState.READY
            val ownKeys = MARK_COLLECTIONS.map { "${SyncTarget.Self.logLabel()}:$it" }
            return when {
                ownKeys.any { it in failedListenerKeys } -> OwnDataState.FAILED
                ownKeys.all { it in settledListenerKeys } -> OwnDataState.READY
                else -> OwnDataState.LOADING
            }
        }
}
