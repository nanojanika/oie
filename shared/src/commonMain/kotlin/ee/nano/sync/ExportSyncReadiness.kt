package ee.nano.sync

import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.SyncAuthState
import kotlinx.coroutines.flow.StateFlow

data class ExportSyncReadiness(
    val signedIn: Boolean = false,
    val ownRecordsListened: Boolean? = null,
    val linkedChildrenLoaded: Boolean = false,
    val dependentsSettled: Boolean = false,
    val settledListenerKeys: Set<String> = emptySet()
) {
    fun isSynced(exportKey: String): Boolean {
        if (!signedIn) return true
        return when {
            exportKey == SyncTarget.Self.logLabel() -> when (ownRecordsListened) {
                null -> false
                false -> true
                true -> collectionsSettled(exportKey)
            }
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

class SyncReadinessSource(
    private val syncAuth: SyncAuthState,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val listenerSettlement: ListenerSettlement
) {
    val sources: List<StateFlow<*>> = listOf(
        syncAuth.currentUid,
        listenerSettlement.ownRecordsListened,
        linkedChildrenData.linkedChildrenLoaded,
        dependentsData.dependentsSettled,
        listenerSettlement.settledListenerKeys
    )

    fun now(): ExportSyncReadiness = ExportSyncReadiness(
        signedIn = syncAuth.currentUid.value != null,
        ownRecordsListened = listenerSettlement.ownRecordsListened.value,
        linkedChildrenLoaded = linkedChildrenData.linkedChildrenLoaded.value,
        dependentsSettled = dependentsData.dependentsSettled.value,
        settledListenerKeys = listenerSettlement.settledListenerKeys.value
    )
}
