package ee.nano.domain.sync

import kotlinx.coroutines.flow.StateFlow

interface ListenerSettlement {
    val settledListenerKeys: StateFlow<Set<String>>
    val failedListenerKeys: StateFlow<Set<String>>
    val ownRecordsListened: StateFlow<Boolean?>
}
