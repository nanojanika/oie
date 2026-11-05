package ee.nano.sync

import ee.nano.domain.model.LinkedChild
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

internal class ChildRecordListenersRetry(
    scope: CoroutineScope,
    private val unlinked: UnlinkedChildren,
    private val linkedChildren: StateFlow<List<LinkedChild>>,
    private val keyPrefix: String = "child-records",
    private val register: (String) -> Unit
) {
    private val retry = ListenerRetry(scope)

    fun failed(target: SyncTarget) {
        val childUid = (target as? SyncTarget.Child)?.uid ?: return
        val key = key(childUid)
        if (retry.isStopped(key)) return
        retry.failed(key) { if (isListed(childUid)) register(childUid) }
    }

    fun delivered(target: SyncTarget) {
        if (target is SyncTarget.Child) retry.delivered(key(target.uid))
    }

    private fun isListed(childUid: String) = childUid !in unlinked && linkedChildren.value.any { it.uid == childUid }

    fun forget(childUid: String) = retry.cancel(key(childUid))

    fun reset() = retry.cancelAll()

    fun retry(givenUpOnly: Boolean) = if (givenUpOnly) retry.restartGivenUp() else retry.retryNow()

    private fun key(childUid: String) = "$keyPrefix:$childUid"
}
