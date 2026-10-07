package ee.nano.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.sync.ExportSyncReadiness
import ee.nano.sync.SyncViewModel

@Composable
internal fun rememberSyncReadiness(syncViewModel: SyncViewModel?): ExportSyncReadiness {
    if (syncViewModel == null) return ExportSyncReadiness()
    val uid by syncViewModel.currentUid.collectAsStateWithLifecycle()
    val parentsSettled by syncViewModel.linkedParentsSettled.collectAsStateWithLifecycle()
    val hasParents by syncViewModel.hasLinkedParents.collectAsStateWithLifecycle()
    val childrenLoaded by syncViewModel.linkedChildrenLoaded.collectAsStateWithLifecycle()
    val dependentsSettled by syncViewModel.dependentsSettled.collectAsStateWithLifecycle()
    val settled by syncViewModel.settledListenerKeys.collectAsStateWithLifecycle()
    return ExportSyncReadiness(
        signedIn = uid != null,
        linkedParentsSettled = parentsSettled,
        hasLinkedParents = hasParents,
        linkedChildrenLoaded = childrenLoaded,
        dependentsSettled = dependentsSettled,
        settledListenerKeys = settled
    )
}
